import React, { useState } from 'react';
import { CheckCircle2, ClipboardPaste, Info, KeyRound, Pencil, Plus, XCircle } from 'lucide-react';
import Modal from '../Modal';
import { apiService } from '../../services/api';
import type { MissingConnection } from '../../services/flows';
import type { FlowAuthType, FlowConnection, FlowConnectionTest, FlowPgProvider, FlowSslMode } from '../../types';
import {
  SUPABASE_HOST_TEMPLATE, SUPABASE_SESSION_PORT, SUPABASE_TRANSACTION_PORT, SUPABASE_USER_TEMPLATE, parseConnectionString,
} from '../../services/databases';
import { Field, KeyValueEditor, button, input, inputBase, mono, primary, textOf } from './ui';

type Kind = 'http' | 'postgres';

export interface Form {
  name: string;
  baseUrl: string;
  auth: FlowAuthType;
  username: string;
  headerName: string;
  headers: Record<string, string>;
  host: string;
  port: string;
  database: string;
  pgUser: string;
  sslMode: FlowSslMode;
  provider: FlowPgProvider;
  transactionPooler: boolean;
  /** Empty keeps the saved one. */
  secret: string;
}

export const toForm = (c: FlowConnection | null): Form => ({
  name: c?.name ?? '',
  baseUrl: c?.http?.base_url ?? 'https://',
  auth: c?.http?.auth.type ?? 'none',
  username: c?.http?.auth.username ?? '',
  headerName: c?.http?.auth.header_name ?? '',
  headers: c?.http?.headers ?? {},
  host: c?.postgres?.host ?? '',
  port: String(c?.postgres?.port ?? 5432),
  database: c?.postgres?.database ?? '',
  pgUser: c?.postgres?.username ?? '',
  sslMode: c?.postgres?.ssl_mode ?? 'require',
  provider: c?.postgres?.provider ?? 'postgres',
  transactionPooler: c?.postgres?.transaction_pooler ?? false,
  secret: '',
});

/** The form of a connection that an imported file names: what the file has, never a secret (design D8). */
export function fromExported(m: MissingConnection): Partial<Form> {
  const e = m.exported;
  const fields: Partial<Form> = { name: m.name };
  if (e?.postgres) {
    const p = e.postgres;
    Object.assign(fields, { host: p.host, port: String(p.port), database: p.database, pgUser: p.username, sslMode: p.ssl_mode,
      provider: p.provider, transactionPooler: p.transaction_pooler });
  }
  if (e?.http) {
    const h = e.http;
    Object.assign(fields, { baseUrl: h.base_url, auth: h.auth.type, username: h.auth.username ?? '', headerName: h.auth.header_name ?? '',
      headers: { ...h.headers } });
  }
  return fields;
}

/** The Supabase button: the session pooler, which works over IPv4; region and project ref are left to fill in. */
export function supabasePreset(f: Form): Partial<Form> {
  return {
    provider: 'supabase',
    host: f.host && f.host.includes('supabase') ? f.host : SUPABASE_HOST_TEMPLATE,
    port: String(SUPABASE_SESSION_PORT),
    database: f.database || 'postgres',
    pgUser: f.pgUser && f.pgUser.startsWith('postgres.') ? f.pgUser : SUPABASE_USER_TEMPLATE,
    sslMode: 'require',
    transactionPooler: false,
  };
}

/** The fields from a pasted URI, or the reason it was not taken. Nothing of the URI itself is kept. */
export function fromConnectionString(text: string): Partial<Form> | { error: string } {
  const parsed = parseConnectionString(text);
  if ('error' in parsed) return parsed;
  return {
    host: parsed.host,
    port: String(parsed.port),
    database: parsed.database,
    pgUser: parsed.user,
    ...(parsed.password ? { secret: parsed.password } : {}),
    ...(parsed.supabase ? { provider: 'supabase' as const, sslMode: 'require' as const } : {}),
    transactionPooler: parsed.port === SUPABASE_TRANSACTION_PORT,
  };
}

/** Body of POST and PUT /flow-connections: the secret only when typed. */
export function connectionBody(kind: Kind, f: Form): Record<string, unknown> {
  const secret = f.secret ? f.secret : undefined;
  if (kind === 'http') {
    return {
      name: f.name.trim(),
      type: 'http',
      http: {
        base_url: f.baseUrl.trim(),
        auth: {
          type: f.auth,
          ...(f.auth === 'basic' ? { username: f.username } : {}),
          ...(f.auth === 'header' ? { header_name: f.headerName.trim() } : {}),
          ...(f.auth !== 'none' && secret !== undefined ? { secret } : {}),
        },
        headers: Object.fromEntries(Object.entries(f.headers).filter(([k]) => k.trim())),
      },
    };
  }
  return {
    name: f.name.trim(),
    type: 'postgres',
    postgres: {
      host: f.host.trim(),
      port: Number(f.port) || 5432,
      database: f.database.trim(),
      username: f.pgUser.trim(),
      ssl_mode: f.sslMode,
      provider: f.provider,
      transaction_pooler: f.transactionPooler,
      ...(secret !== undefined ? { password: secret } : {}),
    },
  };
}

const SECRET_LABEL: Record<FlowAuthType, string> = { none: '', bearer: 'Token', basic: 'Password', header: 'Header value' };

export const ConnectionForm: React.FC<{
  kind: Kind;
  connection: FlowConnection | null;
  onClose: () => void;
  onSaved: (c: FlowConnection) => void;
  /** Fields filled before, such as from an imported file (a new connection only). */
  initial?: Partial<Form>;
  /** A line on top of the form. */
  note?: string;
}> = ({ kind, connection, onClose, onSaved, initial, note }) => {
  const [form, setForm] = useState<Form>(() => ({ ...toForm(connection), ...initial }));
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const [pasted, setPasted] = useState('');
  const [pasteError, setPasteError] = useState<string | null>(null);
  const set = (patch: Partial<Form>) => setForm((prev) => ({ ...prev, ...patch }));
  const takeConnectionString = (text: string) => {
    const fields = fromConnectionString(text);
    if ('error' in fields) {
      setPasteError(fields.error);
      return;
    }
    set(fields);
    setPasteError(null);
    setPasted(''); // the URI holds the password: not kept once split
  };
  const setPort = (port: string) => set(port === String(SUPABASE_TRANSACTION_PORT) ? { port, transactionPooler: true } : { port });
  const secretSet = connection?.secret_set ?? false;
  const secretHint = secretSet ? 'A secret is saved. Leave empty to keep it.' : 'Stored encrypted; never shown again.';

  const save = async (e: React.FormEvent) => {
    e.preventDefault();
    setSaving(true);
    setError(null);
    try {
      const body = connectionBody(kind, form);
      onSaved(connection ? await apiService.updateFlowConnection(connection.id, body) : await apiService.createFlowConnection(body));
    } catch (err) {
      setError(textOf(err, 'Failed to save the connection.'));
    } finally {
      setSaving(false);
    }
  };

  const secretField = (label: string) => (
    <Field label={label} hint={secretHint}>
      <div className="relative">
        <input
          className={`${input} pr-8`}
          type="password"
          autoComplete="new-password"
          value={form.secret}
          autoFocus={!!initial}
          placeholder={secretSet ? '••••••••' : ''}
          onChange={(e) => set({ secret: e.target.value })}
        />
        {secretSet && <KeyRound className="absolute right-2.5 top-2 w-4 h-4 text-emerald-500" aria-label="Secret saved" />}
      </div>
    </Field>
  );

  return (
    <Modal
      isOpen
      onClose={onClose}
      title={`${connection ? 'Edit' : 'New'} ${kind === 'http' ? 'HTTP' : 'Postgres'} connection`}
      footer={
        <div className="flex items-center gap-2">
          <div className="flex-1 min-w-0">{error && <p role="alert" className="text-sm text-red-400">{error}</p>}</div>
          <button type="button" onClick={onClose} className="px-4 py-2 text-sm text-gray-400 hover:text-white">Cancel</button>
          <button type="submit" form="connection-form" disabled={saving} className={primary}>{saving ? 'Saving...' : 'Save'}</button>
        </div>
      }
    >
      <form id="connection-form" onSubmit={save} className="space-y-3">
        {note && <p className="text-xs text-sky-200 bg-sky-500/10 border border-sky-500/20 rounded px-3 py-2">{note}</p>}
        <Field label="Name">
          <input className={input} value={form.name} onChange={(e) => set({ name: e.target.value })} maxLength={100} required autoFocus={!initial} />
        </Field>
        {kind === 'http' ? (
          <>
            <Field label="Base URL" hint="Nodes call paths under it, and only on this host.">
              <input className={mono} value={form.baseUrl} onChange={(e) => set({ baseUrl: e.target.value })} required />
            </Field>
            <Field label="Authentication">
              <select className={input} value={form.auth} onChange={(e) => set({ auth: e.target.value as FlowAuthType })}>
                <option value="none">None</option>
                <option value="bearer">Bearer token</option>
                <option value="basic">Basic (user and password)</option>
                <option value="header">Header with a key</option>
              </select>
            </Field>
            {form.auth === 'basic' && (
              <Field label="User"><input className={input} value={form.username} onChange={(e) => set({ username: e.target.value })} required /></Field>
            )}
            {form.auth === 'header' && (
              <Field label="Header name"><input className={mono} value={form.headerName} placeholder="X-Api-Key" onChange={(e) => set({ headerName: e.target.value })} required /></Field>
            )}
            {form.auth !== 'none' && secretField(SECRET_LABEL[form.auth])}
            <Field label="Fixed headers" hint="Sent on every call; not for secrets (use the authentication).">
              <KeyValueEditor value={form.headers} onChange={(headers) => set({ headers })} keyPlaceholder="Header" valuePlaceholder="Value" addLabel="Add header" />
            </Field>
          </>
        ) : (
          <>
            <div className="flex items-center gap-2">
              <button type="button" className={button} onClick={() => set(supabasePreset(form))} aria-pressed={form.provider === 'supabase'}
                      title="Fill in the Supabase session pooler">
                Supabase
              </button>
              <span className="text-xs text-gray-500">{form.provider === 'supabase' ? 'Supabase project' : 'Any Postgres'}</span>
            </div>
            <Field label="Paste connection string" hint="The URI is split into the fields below; the password goes to the password field.">
              <div className="flex gap-1.5">
                <input
                  className={`${mono} flex-1 min-w-0`}
                  type="password"
                  autoComplete="off"
                  value={pasted}
                  placeholder="postgresql://user:password@host:5432/postgres"
                  aria-label="Paste connection string"
                  onChange={(e) => setPasted(e.target.value)}
                  onPaste={(e) => { e.preventDefault(); takeConnectionString(e.clipboardData.getData('text')); }}
                />
                <button type="button" className={button} onClick={() => takeConnectionString(pasted)} disabled={!pasted} aria-label="Use connection string">
                  <ClipboardPaste className="w-4 h-4" />
                </button>
              </div>
              {pasteError && <span role="alert" className="block text-xs text-red-400 mt-1">{pasteError}</span>}
            </Field>
            <div className="grid grid-cols-3 gap-2">
              <div className="col-span-2"><Field label="Host"><input className={mono} value={form.host} onChange={(e) => set({ host: e.target.value })} required /></Field></div>
              <Field label="Port"><input className={mono} inputMode="numeric" value={form.port} onChange={(e) => setPort(e.target.value)} required /></Field>
            </div>
            <Field label="Database"><input className={mono} value={form.database} onChange={(e) => set({ database: e.target.value })} required /></Field>
            <Field label="User" hint="Prefer a user that can only read what the flows need.">
              <input className={mono} value={form.pgUser} onChange={(e) => set({ pgUser: e.target.value })} required />
            </Field>
            {secretField('Password')}
            <Field label="SSL">
              <select className={input} value={form.sslMode} onChange={(e) => set({ sslMode: e.target.value as FlowSslMode })}>
                <option value="require">Require</option>
                <option value="verify-full">Verify the certificate</option>
                <option value="disable">Disable</option>
              </select>
            </Field>
            <label className="flex items-start gap-2 text-sm text-gray-200">
              <input type="checkbox" className="mt-0.5 accent-emerald-500" checked={form.transactionPooler}
                     onChange={(e) => set({ transactionPooler: e.target.checked })} />
              <span>
                Transaction pooler
                <span className="block text-xs text-gray-500">Supabase on port 6543 or PgBouncer in transaction mode: no prepared statements on the server.</span>
              </span>
            </label>
            {form.provider === 'supabase' && (
              <p className="flex gap-1.5 text-xs text-gray-400">
                <Info className="w-3.5 h-3.5 shrink-0 mt-px" />
                <span>
                  Use the pooler host from Connect in the Supabase dashboard: the direct host (db.&lt;ref&gt;.supabase.co) is IPv6 only
                  unless the project has the IPv4 add-on. Create a role that can only read what the flows need, instead of postgres.
                </span>
              </p>
            )}
          </>
        )}
      </form>
    </Modal>
  );
};

/** Chooses a connection of the node's type, creates or edits one there, and tests it. */
const ConnectionField: React.FC<{
  kind: Kind;
  value: string;
  connections: FlowConnection[];
  onChange: (id: string) => void;
  onSaved: (c: FlowConnection) => void;
  /** HTTP: the path tested. */
  testPath?: string;
  optional?: boolean;
}> = ({ kind, value, connections, onChange, onSaved, testPath, optional }) => {
  const [editing, setEditing] = useState<FlowConnection | 'new' | null>(null);
  const [test, setTest] = useState<FlowConnectionTest | null>(null);
  const [testError, setTestError] = useState<string | null>(null);
  const [testing, setTesting] = useState(false);
  const mine = connections.filter((c) => c.type === kind);
  const current = mine.find((c) => c.id === value) ?? null;

  const runTest = async () => {
    if (!current) return;
    setTesting(true);
    setTest(null);
    setTestError(null);
    try {
      setTest(await apiService.testFlowConnection(current.id, kind === 'http' ? testPath : undefined));
    } catch (err) {
      setTestError(textOf(err, 'Failed to test the connection.'));
    } finally {
      setTesting(false);
    }
  };

  return (
    <div>
      <span className="block text-[11px] font-semibold text-gray-400 uppercase tracking-wider mb-1">Connection</span>
      <div className="flex gap-1.5">
        <select className={`${inputBase} flex-1 min-w-0`} value={value} aria-label="Connection" onChange={(e) => { onChange(e.target.value); setTest(null); }}>
          <option value="">{optional ? 'None: a full URL' : 'Choose a connection'}</option>
          {value && !current && <option value={value}>Not found: {value}</option>}
          {mine.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
        </select>
        <button type="button" className={button} onClick={() => setEditing('new')} title="New connection" aria-label="New connection"><Plus className="w-4 h-4" /></button>
        <button type="button" className={button} onClick={() => current && setEditing(current)} disabled={!current} title="Edit connection" aria-label="Edit connection">
          <Pencil className="w-4 h-4" />
        </button>
      </div>
      {current && (
        <div className="flex items-center gap-2 mt-1.5">
          <span className="flex-1 min-w-0 text-xs text-gray-500 font-mono truncate">
            {current.http ? current.http.base_url : `${current.postgres?.username}@${current.postgres?.host}:${current.postgres?.port}/${current.postgres?.database}`}
          </span>
          <button type="button" className="text-xs text-emerald-400 hover:text-emerald-300 disabled:opacity-50" onClick={runTest} disabled={testing}>
            {testing ? 'Testing…' : 'Test'}
          </button>
        </div>
      )}
      {test && (
        <p role="status" className={`flex items-start gap-1.5 mt-1 text-xs ${test.ok ? 'text-emerald-300' : 'text-red-300'}`}>
          {test.ok ? <CheckCircle2 className="w-3.5 h-3.5 mt-px shrink-0" /> : <XCircle className="w-3.5 h-3.5 mt-px shrink-0" />}
          <span>{test.ok ? 'Connected' : test.error ?? 'Failed'}{test.status !== null ? ` · HTTP ${test.status}` : ''} · {test.duration_ms} ms</span>
        </p>
      )}
      {testError && <p role="alert" className="mt-1 text-xs text-red-400">{testError}</p>}
      {editing && (
        <ConnectionForm
          kind={kind}
          connection={editing === 'new' ? null : editing}
          onClose={() => setEditing(null)}
          onSaved={(saved) => {
            setEditing(null);
            setTest(null);
            onSaved(saved);
            onChange(saved.id);
          }}
        />
      )}
    </div>
  );
};

export default ConnectionField;
