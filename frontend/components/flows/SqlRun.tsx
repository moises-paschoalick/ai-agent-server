import React, { useState } from 'react';
import { Loader2, Play, X } from 'lucide-react';
import Modal from '../Modal';
import Grid from '../DbGrid';
import { apiService } from '../../services/api';
import { sqlParameterNames, testValueOf } from '../../services/databases';
import type { DbQueryResult } from '../../types';
import { Field, mono, primary, textOf } from './ui';

/**
 * Run in the panel of a Postgres node: the node's SQL on its connection, read only, through the table viewer. With
 * :parameters a dialog asks a value for each, filled with the node's value when it is fixed; the values go to the
 * database as parameters, as the node sends them.
 */
const SqlRun: React.FC<{
  connectionId: string | null;
  sql: string;
  params: Record<string, unknown>;
  /** The node writes: here the query still runs read only. */
  writes: boolean;
}> = ({ connectionId, sql, params, writes }) => {
  const [asking, setAsking] = useState<string[] | null>(null);
  const [values, setValues] = useState<Record<string, string>>({});
  const [running, setRunning] = useState(false);
  const [result, setResult] = useState<DbQueryResult | null>(null);
  const [error, setError] = useState<string | null>(null);

  const execute = async (filled: Record<string, string>) => {
    if (!connectionId) return;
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

  const start = () => {
    const names = sqlParameterNames(sql);
    if (!names.length) {
      execute({});
      return;
    }
    // The last values typed win over the node's, so a second run asks with what was used
    setValues((prev) => Object.fromEntries(names.map((n) => [n, prev[n] ?? testValueOf(params?.[n])])));
    setAsking(names);
  };

  const disabled = !connectionId || !sql.trim() || running;
  return (
    <div className="space-y-2">
      <div className="flex items-center gap-2">
        <button type="button" className={`${primary} py-1 text-xs`} onClick={start} disabled={disabled}
                title={!connectionId ? 'Choose a connection first' : 'Run this SQL on the connection, read only'}>
          {running ? <Loader2 className="w-3.5 h-3.5 animate-spin" /> : <Play className="w-3.5 h-3.5" />}Run
        </button>
        {result && !error && (
          <span className="text-xs text-gray-400">
            {result.rows.length} rows · {result.duration_ms} ms{result.truncated && <span className="text-amber-400"> · cut at the row limit</span>}
          </span>
        )}
        {(result || error) && (
          <button type="button" onClick={() => { setResult(null); setError(null); }} className="ml-auto p-1 rounded text-gray-500 hover:text-white" aria-label="Hide the result">
            <X className="w-3.5 h-3.5" />
          </button>
        )}
      </div>
      {writes && <p className="text-[11px] text-gray-500">Run is always read only: a write runs only in the flow.</p>}
      {error && <p role="alert" className="text-xs text-red-400 whitespace-pre-wrap break-words">{error}</p>}
      {result && !error && (
        <div className="h-56 flex flex-col rounded-md border border-[#2d2d2d] bg-[#0b0b0b] overflow-hidden">
          <Grid columns={result.columns} rows={result.rows} truncatedCells={result.truncated_cells} />
        </div>
      )}

      <SqlParamsDialog names={asking} values={values} onValues={setValues} onCancel={() => setAsking(null)} onRun={() => execute(values)}
                       hintOf={(name) => (typeof params?.[name] === 'string' && (params[name] as string).includes('{{') ? `In the flow: ${params[name]}` : undefined)}
                       intro="A value for each parameter of the SQL. In the flow they come from the node's parameters; here they go to the database the same way, as parameters." />
    </div>
  );
};

/** Asks a value for each :parameter of a SQL before it runs; the values go to the database as parameters. */
export const SqlParamsDialog: React.FC<{
  names: string[] | null;
  values: Record<string, string>;
  onValues: (update: (prev: Record<string, string>) => Record<string, string>) => void;
  onCancel: () => void;
  onRun: () => void;
  intro: string;
  hintOf?: (name: string) => string | undefined;
}> = ({ names, values, onValues, onCancel, onRun, intro, hintOf }) => (
  <Modal
    isOpen={names !== null}
    onClose={onCancel}
    title="Run with these values"
    footer={
      <div className="flex justify-end gap-2">
        <button type="button" onClick={onCancel} className="px-4 py-2 text-sm text-gray-400 hover:text-white">Cancel</button>
        <button type="submit" form="sql-run-params" className={primary}><Play className="w-4 h-4" />Run</button>
      </div>
    }
  >
    <form id="sql-run-params" className="space-y-3" onSubmit={(e) => { e.preventDefault(); onRun(); }}>
      <p className="text-xs text-gray-400">{intro}</p>
      {names?.map((name, index) => (
        <Field key={name} label={`:${name}`} hint={hintOf?.(name)}>
          <input className={mono} value={values[name] ?? ''} autoFocus={index === 0} spellCheck={false}
                 onChange={(e) => onValues((prev) => ({ ...prev, [name]: e.target.value }))} />
        </Field>
      ))}
    </form>
  </Modal>
);

export default SqlRun;
