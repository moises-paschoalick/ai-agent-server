import React, { useRef, useCallback, useEffect, useMemo, useState } from 'react';
import {
  AlertTriangle, ArrowDown, ArrowUp, ChevronDown, ChevronRight, Copy, Database, Eye, Filter, KeyRound, Layers,
  Loader2, Pencil, Play, Plus, RefreshCw, Table2, Trash2, X,
} from 'lucide-react';
import { apiService } from '../services/api';
import { FILTER_OPS, cellText, copyAsQuery, filtersBody, sqlParameterNames, takesValue } from '../services/databases';
import { SqlParamsDialog } from './flows/SqlRun';
import type { DbCell, DbFilter, DbFilterOp, DbRows, DbStructure, DbTable, DbTableKind, FlowConnection } from '../types';
import { ConnectionForm } from './flows/ConnectionField';
import Grid from './DbGrid';
import { button, inputBase, mono, primary, textOf } from './flows/ui';

interface DatabasesViewProps {
  /**
   * The connection to show open (View tables in a Postgres node); `focus.at` changes at each request, so the same
   * connection can be asked again after being closed.
   */
  focus?: { connectionId: string; at: number; table?: { schema: string; table: string } | null } | null;
  onError: (message: string) => void;
}

interface Selection {
  connectionId: string;
  schema: string;
  table: string;
}

type Tab = 'structure' | 'data' | 'sql';
const PAGE = 50;

const KIND_ICON: Record<DbTableKind, React.ReactNode> = {
  table: <Table2 className="w-3.5 h-3.5 text-sky-400" />,
  view: <Eye className="w-3.5 h-3.5 text-violet-400" />,
  materialized_view: <Layers className="w-3.5 h-3.5 text-violet-400" />,
  foreign_table: <Table2 className="w-3.5 h-3.5 text-gray-400" />,
};

// ---------------------------------------------------------------- tree

const ConnectionTree: React.FC<{
  connection: FlowConnection;
  open: boolean;
  selected: Selection | null;
  onToggle: () => void;
  onSelect: (s: Selection) => void;
  onSql: () => void;
  onEdit: () => void;
  sqlActive: boolean;
  /** Changes at each View tables for this connection: the row is scrolled to and marked for a moment. */
  focusAt?: number;
}> = ({ connection, open, selected, onToggle, onSelect, onSql, onEdit, sqlActive, focusAt }) => {
  const rowRef = useRef<HTMLDivElement>(null);
  const [flash, setFlash] = useState(false);
  useEffect(() => {
    if (!focusAt) return;
    rowRef.current?.scrollIntoView({ block: 'nearest' });
    setFlash(true);
    const t = setTimeout(() => setFlash(false), 1800);
    return () => clearTimeout(t);
  }, [focusAt]);
  const [schemas, setSchemas] = useState<string[] | null>(null);
  const [tables, setTables] = useState<Record<string, DbTable[] | 'loading'>>({});
  const [openSchemas, setOpenSchemas] = useState<Set<string>>(new Set(['public']));
  const [error, setError] = useState<string | null>(null);

  const loadSchemas = useCallback(async () => {
    setError(null);
    setSchemas(null);
    setTables({});
    try {
      setSchemas(await apiService.listDbSchemas(connection.id));
    } catch (err) {
      setError(textOf(err, 'Failed to read the schemas.'));
    }
  }, [connection.id]);

  useEffect(() => {
    if (open && schemas === null && !error) loadSchemas();
  }, [open, schemas, error, loadSchemas]);

  const loadTables = useCallback(async (schema: string) => {
    setTables((t) => ({ ...t, [schema]: 'loading' }));
    try {
      const list = await apiService.listDbTables(connection.id, schema);
      setTables((t) => ({ ...t, [schema]: list }));
    } catch (err) {
      setError(textOf(err, `Failed to read the tables of ${schema}.`));
      setTables((t) => {
        const { [schema]: _, ...rest } = t;
        return rest;
      });
    }
  }, [connection.id]);

  useEffect(() => {
    if (!open || !schemas) return;
    schemas.filter((s) => openSchemas.has(s) && tables[s] === undefined).forEach(loadTables);
  }, [open, schemas, openSchemas, tables, loadTables]);

  const toggleSchema = (schema: string) =>
    setOpenSchemas((set) => {
      const next = new Set(set);
      if (next.has(schema)) next.delete(schema); else next.add(schema);
      return next;
    });

  const pg = connection.postgres;
  return (
    <div ref={rowRef}>
      <div className={`flex items-center gap-1 group rounded transition-colors ${flash ? 'bg-violet-500/15 ring-1 ring-violet-400/50' : ''}`}>
        <button onClick={onToggle} className="flex-1 min-w-0 flex items-center gap-1.5 px-2 py-1.5 rounded text-sm text-gray-200 hover:bg-[#262626]" title={pg ? `${pg.username}@${pg.host}:${pg.port}/${pg.database}` : undefined}>
          {open ? <ChevronDown className="w-3.5 h-3.5 shrink-0" /> : <ChevronRight className="w-3.5 h-3.5 shrink-0" />}
          <Database className={`w-3.5 h-3.5 shrink-0 ${pg?.provider === 'supabase' ? 'text-emerald-400' : 'text-sky-300'}`} />
          <span className="truncate">{connection.name}</span>
          {pg?.provider === 'supabase' && <span className="text-[10px] uppercase tracking-wider text-emerald-400/80">supabase</span>}
        </button>
        {/* SQL always visible: it works without opening the tables */}
        <button onClick={onSql} title="Run a SELECT on this connection" aria-label={`SQL editor of ${connection.name}`}
                className={`px-1.5 py-0.5 rounded border text-[11px] font-mono ${sqlActive ? 'border-emerald-500/40 bg-emerald-500/20 text-emerald-300' : 'border-[#3d3d3d] text-gray-400 hover:text-white hover:bg-[#262626]'}`}>
          SQL
        </button>
        {open && (
          <>
            <button onClick={loadSchemas} title="Reload" aria-label={`Reload ${connection.name}`} className="p-1 rounded text-gray-500 hover:text-white hover:bg-[#262626]">
              <RefreshCw className="w-3.5 h-3.5" />
            </button>
          </>
        )}
        <button onClick={onEdit} title="Edit connection" aria-label={`Edit ${connection.name}`}
                className={`p-1 rounded text-gray-500 hover:text-white hover:bg-[#262626] focus:opacity-100 ${open || error ? '' : 'opacity-0 group-hover:opacity-100'}`}>
          <Pencil className="w-3.5 h-3.5" />
        </button>
      </div>
      {open && (
        <div className="ml-4 border-l border-[#2d2d2d] pl-1">
          {error && <p role="alert" className="px-2 py-1 text-xs text-red-400 break-words">{error}</p>}
          {!error && schemas === null && <p className="px-2 py-1 text-xs text-gray-500">Loading…</p>}
          {schemas?.length === 0 && <p className="px-2 py-1 text-xs text-gray-500">No schema the user can read.</p>}
          {schemas?.map((schema) => {
            const list = tables[schema];
            return (
              <div key={schema}>
                <button onClick={() => toggleSchema(schema)} className="w-full flex items-center gap-1.5 px-2 py-1 rounded text-xs text-gray-400 hover:bg-[#262626]">
                  {openSchemas.has(schema) ? <ChevronDown className="w-3 h-3" /> : <ChevronRight className="w-3 h-3" />}
                  <span className="truncate">{schema}</span>
                </button>
                {openSchemas.has(schema) && (
                  <div className="ml-4">
                    {list === 'loading' && <p className="px-2 py-0.5 text-xs text-gray-500">Loading…</p>}
                    {Array.isArray(list) && list.length === 0 && <p className="px-2 py-0.5 text-xs text-gray-500">No tables.</p>}
                    {Array.isArray(list) && list.map((t) => {
                      const active = selected?.connectionId === connection.id && selected.schema === schema && selected.table === t.name;
                      return (
                        <button
                          key={t.name}
                          onClick={() => onSelect({ connectionId: connection.id, schema, table: t.name })}
                          className={`w-full flex items-center gap-1.5 px-2 py-0.5 rounded text-xs ${active ? 'bg-emerald-500/15 text-white' : 'text-gray-300 hover:bg-[#262626]'}`}
                          title={`${t.kind.replace('_', ' ')}${t.estimated_rows !== null ? ` · ~${t.estimated_rows} rows` : ''}`}
                        >
                          {KIND_ICON[t.kind]}
                          <span className="truncate">{t.name}</span>
                        </button>
                      );
                    })}
                  </div>
                )}
              </div>
            );
          })}
        </div>
      )}
    </div>
  );
};

// ---------------------------------------------------------------- structure

const StructureTab: React.FC<{ structure: DbStructure }> = ({ structure }) => (
  <div className="flex-1 overflow-auto p-4 space-y-5 text-xs">
    <section>
      <h3 className="text-[11px] font-semibold text-gray-400 uppercase tracking-wider mb-2">Columns</h3>
      <table className="w-full font-mono">
        <thead className="text-gray-500 text-left">
          <tr><th className="py-1 pr-3 font-medium">Name</th><th className="py-1 pr-3 font-medium">Type</th><th className="py-1 pr-3 font-medium">Null</th><th className="py-1 font-medium">Default</th></tr>
        </thead>
        <tbody className="text-gray-200">
          {structure.columns.map((c) => (
            <tr key={c.name} className="border-t border-[#2d2d2d]">
              <td className="py-1 pr-3"><span className="inline-flex items-center gap-1">{c.primary_key && <KeyRound className="w-3 h-3 text-amber-400" aria-label="Primary key" />}{c.name}</span></td>
              <td className="py-1 pr-3 text-sky-300">{c.type}</td>
              <td className="py-1 pr-3 text-gray-400">{c.nullable ? 'yes' : 'no'}</td>
              <td className="py-1 text-gray-400 break-all">{c.default ?? ''}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
    <section>
      <h3 className="text-[11px] font-semibold text-gray-400 uppercase tracking-wider mb-2">Foreign keys</h3>
      {structure.foreign_keys.length === 0 ? <p className="text-gray-500">None.</p> : (
        <ul className="space-y-1 font-mono text-gray-200">
          {structure.foreign_keys.map((fk) => (
            <li key={fk.name}>({fk.columns.join(', ')}) → {fk.ref_schema}.{fk.ref_table} ({fk.ref_columns.join(', ')}) <span className="text-gray-500">{fk.name}</span></li>
          ))}
        </ul>
      )}
    </section>
    <section>
      <h3 className="text-[11px] font-semibold text-gray-400 uppercase tracking-wider mb-2">Indexes</h3>
      {structure.indexes.length === 0 ? <p className="text-gray-500">None.</p> : (
        <ul className="space-y-1 font-mono text-gray-200">
          {structure.indexes.map((ix) => (
            <li key={ix.name}>
              {ix.name} ({ix.columns.join(', ')})
              {ix.primary ? <span className="text-amber-400"> primary</span> : ix.unique ? <span className="text-emerald-400"> unique</span> : null}
            </li>
          ))}
        </ul>
      )}
    </section>
  </div>
);

// ---------------------------------------------------------------- data

const DataTab: React.FC<{ selection: Selection; structure: DbStructure }> = ({ selection, structure }) => {
  const [draft, setDraft] = useState<DbFilter[]>([]);
  const [filters, setFilters] = useState<DbFilter[]>([]);
  const [orderBy, setOrderBy] = useState<string | null>(null);
  const [direction, setDirection] = useState<'asc' | 'desc'>('asc');
  const [offsets, setOffsets] = useState<number[]>([0]);
  const [page, setPage] = useState<DbRows | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [exact, setExact] = useState<number | 'loading' | null>(null);
  const [copied, setCopied] = useState<string | null>(null);
  const offset = offsets[offsets.length - 1];
  const keys = useMemo(() => new Set(structure.columns.filter((c) => c.primary_key).map((c) => c.name)), [structure]);
  const columns = structure.columns.map((c) => c.name);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setError(null);
    apiService.listDbRows(selection.connectionId, selection.schema, selection.table, {
      limit: PAGE, offset, ...(orderBy ? { order_by: orderBy, direction } : { direction }), filters: filtersBody(filters),
    })
      .then((r) => { if (!cancelled) setPage(r); })
      .catch((err) => { if (!cancelled) { setError(textOf(err, 'Failed to read the rows.')); setPage(null); } })
      .finally(() => { if (!cancelled) setLoading(false); });
    return () => { cancelled = true; };
  }, [selection, offset, orderBy, direction, filters]);

  const restart = () => { setOffsets([0]); setExact(null); };
  const sort = (column: string) => {
    if (orderBy === column) setDirection((d) => (d === 'asc' ? 'desc' : 'asc'));
    else { setOrderBy(column); setDirection('asc'); }
    setOffsets([0]);
  };
  const apply = () => { setFilters(draft.filter((f) => f.column)); restart(); };
  const count = async () => {
    setExact('loading');
    try {
      setExact(await apiService.countDbRows(selection.connectionId, selection.schema, selection.table, filtersBody(filters)));
    } catch (err) {
      setExact(null);
      setError(textOf(err, 'Failed to count the rows.'));
    }
  };
  const copy = async () => {
    const q = copyAsQuery({ schema: selection.schema, table: selection.table, columns, filters, orderBy, direction, limit: PAGE });
    try {
      await navigator.clipboard.writeText(q.sql);
      const params = Object.entries(q.params).map(([k, v]) => `:${k} = ${v}`).join(', ');
      setCopied(params ? `Copied. Map in the node's parameters: ${params}` : 'Copied.');
    } catch {
      setCopied(`Copy this: ${q.sql}`);
    }
  };

  return (
    <div className="flex-1 min-h-0 flex flex-col">
      <div className="px-4 py-2 border-b border-[#2d2d2d] space-y-1.5">
        {draft.map((f, i) => (
          <div key={i} className="flex items-center gap-1.5">
            <select className={`${inputBase} text-xs`} value={f.column} aria-label="Filter column"
                    onChange={(e) => setDraft(draft.map((x, j) => (j === i ? { ...x, column: e.target.value } : x)))}>
              {columns.map((c) => <option key={c} value={c}>{c}</option>)}
            </select>
            <select className={`${inputBase} text-xs`} value={f.op} aria-label="Filter operator"
                    onChange={(e) => setDraft(draft.map((x, j) => (j === i ? { ...x, op: e.target.value as DbFilterOp } : x)))}>
              {FILTER_OPS.map((o) => <option key={o.op} value={o.op}>{o.label}</option>)}
            </select>
            {takesValue(f.op) && (
              <input className={`${inputBase} text-xs font-mono flex-1 min-w-0`} value={f.value ?? ''} aria-label="Filter value"
                     onChange={(e) => setDraft(draft.map((x, j) => (j === i ? { ...x, value: e.target.value } : x)))}
                     onKeyDown={(e) => { if (e.key === 'Enter') apply(); }} />
            )}
            <button className="p-1 rounded text-gray-500 hover:text-red-400" aria-label="Remove filter" onClick={() => setDraft(draft.filter((_, j) => j !== i))}>
              <Trash2 className="w-3.5 h-3.5" />
            </button>
          </div>
        ))}
        <div className="flex items-center gap-2 flex-wrap">
          <button className={`${button} text-xs py-1`} onClick={() => setDraft([...draft, { column: columns[0] ?? '', op: 'eq', value: '' }])}>
            <Filter className="w-3.5 h-3.5" />Add filter
          </button>
          {(draft.length > 0 || filters.length > 0) && <button className={`${primary} text-xs py-1`} onClick={apply}>Apply</button>}
          <button className={`${button} text-xs py-1`} onClick={copy} title="Copy the SELECT of this view, in the format of the Postgres node">
            <Copy className="w-3.5 h-3.5" />Copy as query
          </button>
          <span className="ml-auto text-xs text-gray-500">
            {structure.estimated_rows !== null ? `~${structure.estimated_rows} rows (estimate)` : 'Row count unknown'}
            {exact !== null && exact !== 'loading' && <span className="text-gray-300"> · {exact} rows{filters.length ? ' matching' : ''}</span>}
          </span>
          <button className="text-xs text-emerald-400 hover:text-emerald-300 disabled:opacity-50" onClick={count} disabled={exact === 'loading'}>
            {exact === 'loading' ? 'Counting…' : 'Exact count'}
          </button>
        </div>
        {copied && <p role="status" className="text-xs text-emerald-300 break-all">{copied}</p>}
        {keys.size === 0 && (
          <p className="flex items-center gap-1.5 text-xs text-amber-400/90">
            <AlertTriangle className="w-3.5 h-3.5" />No primary key: without an order, rows can move between pages.
          </p>
        )}
      </div>
      {error && <p role="alert" className="px-4 py-2 text-xs text-red-400 break-words">{error}</p>}
      {page && (
        <Grid columns={page.columns} rows={page.rows} truncatedCells={page.truncated_cells} firstRow={offset}
              orderBy={orderBy} direction={direction} onSort={sort} keys={keys} />
      )}
      <div className="h-10 shrink-0 flex items-center gap-2 px-4 border-t border-[#2d2d2d] text-xs text-gray-400">
        <button className={`${button} text-xs py-1`} disabled={offsets.length <= 1 || loading} onClick={() => setOffsets(offsets.slice(0, -1))}>Previous</button>
        <button className={`${button} text-xs py-1`} disabled={!page?.has_more || loading}
                onClick={() => page && setOffsets([...offsets, offset + page.rows.length])}>Next</button>
        {page && <span>Rows {page.rows.length ? `${offset + 1}–${offset + page.rows.length}` : '0'} · {page.duration_ms} ms</span>}
        {loading && <Loader2 className="w-3.5 h-3.5 animate-spin" />}
      </div>
    </div>
  );
};

// ---------------------------------------------------------------- SQL

const SqlTab: React.FC<{ connectionId: string; sql: string; onSql: (sql: string) => void }> = ({ connectionId, sql, onSql }) => {
  const [result, setResult] = useState<Awaited<ReturnType<typeof apiService.runDbQuery>> | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [running, setRunning] = useState(false);
  const [asking, setAsking] = useState<string[] | null>(null);
  const [values, setValues] = useState<Record<string, string>>({});

  // With :parameters, a value for each is asked first (the last ones typed come back)
  const run = () => {
    if (!sql.trim() || running) return;
    const names = sqlParameterNames(sql);
    if (!names.length) {
      void execute({});
      return;
    }
    setValues((prev) => Object.fromEntries(names.map((n) => [n, prev[n] ?? ''])));
    setAsking(names);
  };

  const execute = async (filled: Record<string, string>) => {
    setAsking(null);
    setRunning(true);
    setError(null);
    try {
      setResult(await apiService.runDbQuery(connectionId, sql, filled));
    } catch (err) {
      setResult(null);
      setError(textOf(err, 'The query failed.'));
    } finally {
      setRunning(false);
    }
  };

  return (
    <div className="flex-1 min-h-0 flex flex-col">
      <div className="p-3 border-b border-[#2d2d2d] space-y-2">
        <textarea
          className={`${mono} text-xs leading-5 resize-y`}
          rows={6}
          value={sql}
          spellCheck={false}
          aria-label="SQL"
          placeholder="select * from orders where status = 'paid' limit 100"
          onChange={(e) => onSql(e.target.value)}
          onKeyDown={(e) => { if (e.key === 'Enter' && (e.ctrlKey || e.metaKey)) { e.preventDefault(); run(); } }}
        />
        <div className="flex items-center gap-2">
          <button className={primary} onClick={run} disabled={running || !sql.trim()}>
            {running ? <Loader2 className="w-4 h-4 animate-spin" /> : <Play className="w-4 h-4" />}Run
          </button>
          <span className="text-xs text-gray-500">Ctrl/⌘+Enter · one SELECT, WITH, TABLE, VALUES, EXPLAIN or SHOW · read only · :name asks a value</span>
          {result && (
            <span className="ml-auto text-xs text-gray-400">
              {result.rows.length} rows · {result.duration_ms} ms
              {result.truncated && <span className="text-amber-400"> · cut at the row limit</span>}
            </span>
          )}
        </div>
      </div>
      {error && <p role="alert" className="px-4 py-3 text-xs text-red-400 whitespace-pre-wrap break-words">{error}</p>}
      {result && !error && <Grid columns={result.columns} rows={result.rows} truncatedCells={result.truncated_cells} />}
      <SqlParamsDialog names={asking} values={values} onValues={setValues} onCancel={() => setAsking(null)} onRun={() => void execute(values)}
                       intro="A value for each :parameter of the SQL. They go to the database as parameters, never inside the SQL." />
    </div>
  );
};

// ---------------------------------------------------------------- view

/** The read-only table viewer: a tab of the run workspace, next to the flows that query these databases. */
const DatabasesView: React.FC<DatabasesViewProps> = ({ focus, onError }) => {
  const [connections, setConnections] = useState<FlowConnection[] | null>(null);
  const [open, setOpen] = useState<Set<string>>(new Set(focus ? [focus.connectionId] : []));
  const [selection, setSelection] = useState<Selection | null>(null);
  const [sqlConnection, setSqlConnection] = useState<string | null>(null);
  const [structure, setStructure] = useState<DbStructure | null>(null);
  const [structureError, setStructureError] = useState<string | null>(null);
  const [tab, setTab] = useState<Tab>('data');
  const [sqlText, setSqlText] = useState<Record<string, string>>({});
  const [creating, setCreating] = useState(false);
  const [editing, setEditing] = useState<FlowConnection | null>(null);

  const load = useCallback(async () => {
    try {
      setConnections((await apiService.listFlowConnections()).filter((c) => c.type === 'postgres'));
    } catch (err) {
      onError(textOf(err, 'Failed to load the connections.'));
      setConnections([]);
    }
  }, [onError]);

  useEffect(() => { load(); }, [load]);

  useEffect(() => {
    if (!focus) return;
    setOpen((set) => new Set(set).add(focus.connectionId));
    setSqlConnection(null);
    // The table the node's SQL reads, when there is one: a wrong name only shows the error of its structure
    if (focus.table) setSelection({ connectionId: focus.connectionId, ...focus.table });
    if (tab === 'sql') setTab('data');
    // A connection made in a node after the list was read
    if (connections && !connections.some((c) => c.id === focus.connectionId)) load();
  }, [focus?.at]);

  useEffect(() => {
    if (!selection) return;
    let cancelled = false;
    setStructure(null);
    setStructureError(null);
    apiService.getDbTable(selection.connectionId, selection.schema, selection.table)
      .then((s) => { if (!cancelled) setStructure(s); })
      .catch((err) => { if (!cancelled) setStructureError(textOf(err, 'Failed to read the table.')); });
    return () => { cancelled = true; };
  }, [selection]);

  const toggle = (id: string) => setOpen((set) => {
    const next = new Set(set);
    if (next.has(id)) next.delete(id); else next.add(id);
    return next;
  });
  const select = (s: Selection) => {
    setSelection(s);
    setSqlConnection(null);
    if (tab === 'sql') setTab('data');
  };
  const openSql = (connectionId: string) => {
    setSqlConnection(connectionId);
    setTab('sql');
  };
  const showingSql = tab === 'sql' && sqlConnection;
  const focused = focus ? connections?.find((c) => c.id === focus.connectionId) ?? null : null;
  const connectionName = (id: string) => connections?.find((c) => c.id === id)?.name ?? id;
  // The table whose Data and Structure the tabs open: the one picked, unless SQL runs on another connection
  const tableShown = selection && (!showingSql || selection.connectionId === sqlConnection) ? selection : null;

  return (
    <div className="flex-1 min-h-0 flex flex-col min-w-0 text-gray-200">
      <div className="flex-1 min-h-0 flex">
        <aside className="w-72 shrink-0 border-r border-[#2d2d2d] bg-[#151515] flex flex-col">
          <div className="flex items-center justify-between px-3 py-2 border-b border-[#2d2d2d]">
            <span className="text-[11px] font-semibold text-gray-400 uppercase tracking-wider">Postgres · read only</span>
            <button onClick={() => setCreating(true)} className="p-1 rounded text-gray-400 hover:text-white hover:bg-[#262626]" title="New connection" aria-label="New connection">
              <Plus className="w-4 h-4" />
            </button>
          </div>
          <div className="flex-1 overflow-y-auto p-2 space-y-0.5">
            {connections === null && <p className="px-2 py-1 text-xs text-gray-500">Loading…</p>}
            {connections?.length === 0 && (
              <div className="px-2 py-4 text-xs text-gray-500 space-y-2">
                <p>No Postgres connection yet. Connections are shared with the flows: create one here or in a Postgres node of the flow editor.</p>
                <button className={button} onClick={() => setCreating(true)}><Plus className="w-4 h-4" />New connection</button>
              </div>
            )}
            {connections?.map((c) => (
              <ConnectionTree
                key={`${c.id}:${c.updated_at}`}
                connection={c}
                open={open.has(c.id)}
                selected={selection}
                onToggle={() => toggle(c.id)}
                onSelect={select}
                onSql={() => openSql(c.id)}
                onEdit={() => setEditing(c)}
                sqlActive={!!showingSql && sqlConnection === c.id}
                focusAt={focus?.connectionId === c.id ? focus.at : undefined}
              />
            ))}
          </div>
        </aside>
        <main className="flex-1 min-w-0 flex flex-col">
          {!showingSql && !selection ? (
            <div className="m-auto max-w-sm text-center space-y-3">
              <p className="text-sm text-gray-500">
                {focused
                  ? <>Pick a table of <span className="text-gray-200">{focused.name}</span> on the left to see its rows and structure, or run a SELECT with <span className="font-mono text-gray-300">SQL</span>.</>
                  : <>Open a connection and pick a table to see its rows and structure, or run a SELECT with <span className="font-mono text-gray-300">SQL</span>.</>}
              </p>
              {(connections?.length ?? 0) > 0 && (
                <div className="flex flex-wrap justify-center gap-2">
                  {(connections ?? []).slice(0, 6).map((c) => (
                    <button key={c.id} onClick={() => openSql(c.id)}
                            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md border border-[#3d3d3d] text-xs text-gray-300 hover:text-white hover:bg-[#262626]">
                      <Database className="w-3.5 h-3.5 text-sky-300" />SQL on {c.name}
                    </button>
                  ))}
                </div>
              )}
            </div>
          ) : (
            <>
              {/* Always the same three tabs: Data and Structure need a table of the connection shown */}
              <div className="h-10 shrink-0 flex items-center gap-1 px-4 border-b border-[#2d2d2d]">
                <span className="text-sm text-white mr-3 truncate">
                  {tableShown
                    ? <><span className="text-gray-500">{tableShown.schema}.</span>{tableShown.table}</>
                    : <span className="inline-flex items-center gap-2"><Database className="w-4 h-4 text-sky-300" />{connectionName(sqlConnection!)}</span>}
                </span>
                {(['data', 'structure'] as const).map((t) => (
                  <button key={t} onClick={() => { setSqlConnection(null); setTab(t); }} disabled={!tableShown}
                          aria-pressed={!showingSql && tab === t}
                          title={tableShown ? undefined : 'Pick a table of this connection'}
                          className={`px-3 py-1 rounded-full text-xs disabled:opacity-40 disabled:cursor-not-allowed ${!showingSql && tab === t ? 'bg-emerald-500/20 text-emerald-300' : 'text-gray-400 hover:bg-[#2d2d2d]'}`}>
                    {t === 'data' ? 'Data' : 'Structure'}
                  </button>
                ))}
                <button onClick={() => openSql(tableShown?.connectionId ?? sqlConnection!)} aria-pressed={!!showingSql}
                        className={`px-3 py-1 rounded-full text-xs ${showingSql ? 'bg-emerald-500/20 text-emerald-300' : 'text-gray-400 hover:bg-[#2d2d2d]'}`}>
                  SQL
                </button>
              </div>
              {showingSql ? (
                <SqlTab connectionId={sqlConnection!} sql={sqlText[sqlConnection!] ?? ''}
                        onSql={(text) => setSqlText((all) => ({ ...all, [sqlConnection!]: text }))} />
              ) : selection && (
                <>
                  {structureError && <p role="alert" className="px-4 py-3 text-xs text-red-400">{structureError}</p>}
                  {!structure && !structureError && <p className="px-4 py-3 text-xs text-gray-500">Loading…</p>}
                  {structure && (tab === 'structure'
                    ? <StructureTab structure={structure} />
                    : <DataTab key={`${selection.connectionId}/${selection.schema}/${selection.table}`} selection={selection} structure={structure} />)}
                </>
              )}
            </>
          )}
        </main>
      </div>
      {editing && (
        <ConnectionForm
          kind="postgres"
          connection={editing}
          onClose={() => setEditing(null)}
          onSaved={(c) => {
            setEditing(null);
            // A new updated_at remounts the tree, which reads the schemas again with the new settings
            setConnections((list) => (list ?? []).map((x) => (x.id === c.id ? c : x)));
            setOpen((set) => new Set(set).add(c.id));
          }}
        />
      )}
      {creating && (
        <ConnectionForm
          kind="postgres"
          connection={null}
          onClose={() => setCreating(false)}
          onSaved={(c) => {
            setCreating(false);
            setConnections((list) => [...(list ?? []), c]);
            setOpen((set) => new Set(set).add(c.id));
          }}
        />
      )}
    </div>
  );
};

export default DatabasesView;
