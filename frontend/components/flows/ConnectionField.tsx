import React, { useEffect, useRef, useState } from 'react';
import { AlertTriangle, CheckCircle2, ClipboardPaste, Info, KeyRound, Pencil, Plus, XCircle } from 'lucide-react';
import Modal from '../Modal';
import { apiService } from '../../services/api';
import type { MissingConnection } from '../../services/flows';
import type { FlowAuthType, FlowConnection, FlowConnectionTest, FlowPgProvider, FlowSslMode } from '../../types';
import {
  SUPABASE_HOST_TEMPLATE, SUPABASE_SESSION_PORT, SUPABASE_TRANSACTION_PORT, SUPABASE_USER_TEMPLATE, SupabaseMethod, isPasswordPlaceholder, isSupabaseDirectHost,
  parseConnectionString, supabaseMethodFields, supabaseMethodOf,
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

const SSL_MODES: { id: FlowSslMode; label: string; encrypted: boolean; verified: boolean; description: string }[] = [
  { id: 'disable', label: 'Disable', encrypted: false, verified: false,
    description: 'Plain text. Only for a database on the same machine or a private network, like the compose Postgres.' },
  { id: 'require', label: 'Require', encrypted: true, verified: false,
    description: 'Encrypted, without checking who answers. Enough for Supabase and most cloud databases.' },
  { id: 'verify-full', label: 'Verify the certificate', encrypted: true, verified: true,
    description: 'Encrypted, and checks the certificate signature and the host name: protects against someone posing as the server.' },
];

const SslMark: React.FC<{ ok: boolean; label: string }> = ({ ok, label }) => (
  <span className={`inline-flex items-center gap-1 ${ok ? 'text-emerald-300' : 'text-gray-500'}`} aria-label={`${label}: ${ok ? 'yes' : 'no'}`}>
    {ok ? <CheckCircle2 className="w-3.5 h-3.5" /> : <XCircle className="w-3.5 h-3.5" />}{label}
  </span>
);

const SUPABASE_METHODS: { id: SupabaseMethod; label: string; port: number; description: string; badges: { text: string; tone: 'ok' | 'warn' }[] }[] = [
  { id: 'session', label: 'Session pooler', port: SUPABASE_SESSION_PORT, badges: [{ text: 'IPv4', tone: 'ok' }, { text: 'Recommended', tone: 'ok' }],
    description: 'A long-lived server like this one, from an IPv4 network: works as a plain Postgres connection.' },
  { id: 'transaction', label: 'Transaction pooler', port: SUPABASE_TRANSACTION_PORT, badges: [{ text: 'IPv4', tone: 'ok' }],
    description: 'Many short connections, such as serverless functions. The flows run without prepared statements on the server.' },
  { id: 'direct', label: 'Direct connection', port: SUPABASE_SESSION_PORT, badges: [{ text: 'IPv6 only', tone: 'warn' }],
    description: 'Straight to the database. Needs IPv6, or the IPv4 add-on of the project.' },
];

/** Back to any Postgres: the Supabase templates still untouched are cleared, what was typed stays. */
export function postgresPreset(f: Form): Partial<Form> {
  return {
    provider: 'postgres',
    host: f.host === SUPABASE_HOST_TEMPLATE ? '' : f.host,
    pgUser: f.pgUser === SUPABASE_USER_TEMPLATE ? '' : f.pgUser,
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
    ...(parsed.password && !isPasswordPlaceholder(parsed.password) ? { secret: parsed.password } : {}),
    ...(parsed.supabase ? { provider: 'supabase' as const, sslMode: 'require' as const } : {}),
    transactionPooler: parsed.port === SUPABASE_TRANSACTION_PORT,
  };
}

/** What a pasted URI gave for the password: a real one, a placeholder to replace, or none. */
export function pastedPassword(text: string): 'taken' | 'placeholder' | 'missing' {
  const parsed = parseConnectionString(text);
  if ('error' in parsed || !parsed.password) return 'missing';
  return isPasswordPlaceholder(parsed.password) ? 'placeholder' : 'taken';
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
  const [draftTest, setDraftTest] = useState<FlowConnectionTest | null>(null);
  // What each provider had when the other was chosen, so switching back and forth loses nothing
  const [byProvider, setByProvider] = useState<Partial<Record<FlowPgProvider, Partial<Form>>>>({});
  const [testing, setTesting] = useState(false);
  const [pasted, setPasted] = useState('');
  const [pasteError, setPasteError] = useState<string | null>(null);
  const set = (patch: Partial<Form>) => setForm((prev) => ({ ...prev, ...patch }));
  const takeConnectionString = (text: string) => {
    const fields = fromConnectionString(text);
    if ('error' in fields) {
      setPasteError(fields.error);
      return;
    }
    const password = pastedPassword(text);
    // A placeholder or no password: the old one would be wrong for the new URI
    set(password === 'taken' ? fields : { ...fields, secret: '' });
    const note = password === 'missing' && secretSet ? null : password; // editing: an empty password keeps the saved one
    setPasswordNote(note);
    if (note === 'placeholder' || note === 'missing') setTimeout(() => passwordRef.current?.focus(), 0);
    setPasteError(null);
    setPasted(''); // the URI holds the password: not kept once split
  };
  const switchProvider = (to: FlowPgProvider) => {
    const { host, port, database, pgUser, sslMode, transactionPooler } = form;
    setByProvider((all) => ({ ...all, [form.provider]: { host, port, database, pgUser, sslMode, transactionPooler } }));
    const kept = byProvider[to];
    set(kept ? { ...kept, provider: to } : to === 'supabase' ? supabasePreset(form) : postgresPreset(form));
  };
  // The pooler host (with its region) survives a trip through the direct connection
  const poolerHost = useRef('');
  const chooseMethod = (method: SupabaseMethod) => {
    if (/\.pooler\.supabase\.com$/i.test(form.host.trim())) poolerHost.current = form.host.trim();
    const from = method !== 'direct' && isSupabaseDirectHost(form.host) && poolerHost.current ? { ...form, host: poolerHost.current } : form;
    set(supabaseMethodFields(method, from));
  };
  const setPort = (port: string) => set(port === String(SUPABASE_TRANSACTION_PORT) ? { port, transactionPooler: true } : { port });
  const secretSet = connection?.secret_set ?? false;
  const [passwordNote, setPasswordNote] = useState<'taken' | 'placeholder' | 'missing' | null>(null);
  const passwordRef = useRef<HTMLInputElement>(null);
  const asksPassword = passwordNote === 'placeholder' || passwordNote === 'missing';
  const secretHint = secretSet ? 'A secret is saved. Leave empty to keep it.' : 'Stored encrypted; never shown again.';

  // The settings as typed, not saved yet; any change clears the last result
  const testDraft = async () => {
    setTesting(true);
    setDraftTest(null);
    setError(null);
    try {
      setDraftTest(await apiService.testFlowConnectionDraft(connectionBody(kind, form), connection?.id));
    } catch (err) {
      setError(textOf(err, 'Failed to test the connection.'));
    } finally {
      setTesting(false);
    }
  };
  useEffect(() => setDraftTest(null), [form]);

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
          ref={passwordRef}
          className={`${input} pr-8 ${asksPassword ? 'ring-1 ring-amber-400/70 border-amber-400/70' : ''}`}
          type="password"
          autoComplete="new-password"
          value={form.secret}
          autoFocus={!!initial}
          placeholder={asksPassword ? 'Type the database password' : secretSet ? '••••••••' : ''}
          onChange={(e) => { set({ secret: e.target.value }); setPasswordNote(null); }}
        />
        {secretSet && <KeyRound className="absolute right-2.5 top-2 w-4 h-4 text-emerald-500" aria-label="Secret saved" />}
      </div>
      {passwordNote === 'placeholder' && (
        <span role="alert" className="block text-xs text-amber-300 mt-1">
          The connection string has a placeholder, such as [YOUR-PASSWORD], instead of the password: type the database password here.
          In Supabase it is set in Database → Settings.
        </span>
      )}
      {passwordNote === 'missing' && (
        <span role="alert" className="block text-xs text-amber-300 mt-1">The connection string has no password: type it here.</span>
      )}
      {passwordNote === 'taken' && (
        <span className="block text-xs text-emerald-300 mt-1">Taken from the connection string. Use Test to check it.</span>
      )}
    </Field>
  );

  return (
    <Modal
      isOpen
      onClose={onClose}
      title={`${connection ? 'Edit' : 'New'} ${kind === 'http' ? 'HTTP' : 'Postgres'} connection`}
      footer={
        <div className="flex items-center gap-2">
          <div className="flex-1 min-w-0">
            {error && <p role="alert" className="text-sm text-red-400">{error}</p>}
            {!error && draftTest && (
              <p role="status" className={`flex items-start gap-1.5 text-sm ${draftTest.ok ? 'text-emerald-300' : 'text-red-300'}`}>
                {draftTest.ok ? <CheckCircle2 className="w-4 h-4 mt-0.5 shrink-0" /> : <XCircle className="w-4 h-4 mt-0.5 shrink-0" />}
                <span className="break-words">{draftTest.ok ? 'Connected' : draftTest.error ?? 'Failed'}{draftTest.status != null ? ` · HTTP ${draftTest.status}` : ''} · {draftTest.duration_ms} ms</span>
              </p>
            )}
          </div>
          <button type="button" onClick={testDraft} disabled={testing || saving} className={button}
                  title={kind === 'http' ? 'A GET on the base URL with these settings, without saving' : 'select 1 with these settings, without saving'}>
            {testing ? 'Testing…' : 'Test'}
          </button>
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
              <div role="group" aria-label="Provider" className="inline-flex rounded-md border border-[#3d3d3d] overflow-hidden text-sm">
                {(['postgres', 'supabase'] as const).map((p) => (
                  <button key={p} type="button" aria-pressed={form.provider === p}
                          onClick={() => form.provider !== p && switchProvider(p)}
                          title={p === 'supabase' ? 'Fill in the Supabase session pooler' : 'Any Postgres server'}
                          className={`px-3 py-1.5 ${form.provider === p ? 'bg-emerald-500/20 text-emerald-300' : 'text-gray-400 hover:text-white hover:bg-[#262626]'}`}>
                    {p === 'supabase' ? 'Supabase' : 'Postgres'}
                  </button>
                ))}
              </div>
            </div>
            {form.provider === 'supabase' && (
              <Field label="Connection method" hint="As in Connect of the Supabase dashboard: copy the string of the same method below.">
                <div role="radiogroup" aria-label="Connection method" className="grid gap-1.5">
                  {SUPABASE_METHODS.map((m) => {
                    const chosen = supabaseMethodOf(form.host, form.port) === m.id;
                    return (
                      <button key={m.id} type="button" role="radio" aria-checked={chosen}
                              onClick={() => !chosen && chooseMethod(m.id)}
                              className={`text-left px-3 py-2 rounded-lg border transition ${chosen ? 'border-emerald-500/60 bg-emerald-500/10' : 'border-[#3d3d3d] hover:bg-[#262626]'}`}>
                        <span className="flex items-center gap-2">
                          <span className={`w-3 h-3 rounded-full border ${chosen ? 'border-emerald-400 bg-emerald-400' : 'border-gray-500'}`} />
                          <span className="text-sm text-gray-100">{m.label}</span>
                          <span className="font-mono text-[11px] text-gray-500">:{m.port}</span>
                          {m.badges.map((b) => (
                            <span key={b.text} className={`text-[10px] uppercase tracking-wider px-1.5 py-0.5 rounded ${b.tone === 'warn' ? 'bg-amber-500/15 text-amber-300' : 'bg-emerald-500/15 text-emerald-300'}`}>{b.text}</span>
                          ))}
                        </span>
                        <span className="block text-xs text-gray-400 mt-0.5 ml-5">{m.description}</span>
                      </button>
                    );
                  })}
                </div>
              </Field>
            )}
            <Field label="Paste connection string" hint="The URI is split into the fields below. A real password goes to the password field; a placeholder such as [YOUR-PASSWORD] is left out.">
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
              {isSupabaseDirectHost(form.host) && (
                <p role="alert" className="col-span-3 flex gap-1.5 text-xs text-amber-300 bg-amber-500/10 border border-amber-500/30 rounded px-2.5 py-2">
                  <AlertTriangle className="w-3.5 h-3.5 shrink-0 mt-px" />
                  <span>
                    The direct connection of Supabase is IPv6 only: from an IPv4 network, like most Docker hosts, it does not connect.
                    Use the Session pooler from Connect, or buy the IPv4 add-on.
                    {form.provider === 'supabase' && <> <button type="button" className="underline hover:text-amber-200" onClick={() => chooseMethod('session')}>Switch to Session pooler</button></>}
                  </span>
                </p>
              )}
              <Field label="Port"><input className={mono} inputMode="numeric" value={form.port} onChange={(e) => setPort(e.target.value)} required /></Field>
            </div>
            <Field label="Database"><input className={mono} value={form.database} onChange={(e) => set({ database: e.target.value })} required /></Field>
            <Field label="User" hint="Prefer a user that can only read what the flows need.">
              <input className={mono} value={form.pgUser} onChange={(e) => set({ pgUser: e.target.value })} required />
            </Field>
            {secretField('Password')}
            <Field label="SSL" hint="Encrypted: nobody on the way reads the queries or the rows. Server checked: the certificate proves it is really your database.">
              <div role="radiogroup" aria-label="SSL" className="grid gap-1.5">
                {SSL_MODES.map((m) => {
                  const chosen = form.sslMode === m.id;
                  return (
                    <button key={m.id} type="button" role="radio" aria-checked={chosen} onClick={() => set({ sslMode: m.id })}
                            className={`text-left px-3 py-2 rounded-lg border transition ${chosen ? 'border-emerald-500/60 bg-emerald-500/10' : 'border-[#3d3d3d] hover:bg-[#262626]'}`}>
                      <span className="flex flex-wrap items-center gap-x-2 gap-y-1">
                        <span className={`w-3 h-3 rounded-full border ${chosen ? 'border-emerald-400 bg-emerald-400' : 'border-gray-500'}`} />
                        <span className="text-sm text-gray-100">{m.label}</span>
                        {form.provider === 'supabase' && m.id === 'require' && (
                          <span className="text-[10px] uppercase tracking-wider px-1.5 py-0.5 rounded bg-emerald-500/15 text-emerald-300">Recommended</span>
                        )}
                        <span className="ml-auto flex items-center gap-2 text-[11px]">
                          <SslMark ok={m.encrypted} label="Encrypted" />
                          <SslMark ok={m.verified} label="Server checked" />
                        </span>
                      </span>
                      <span className="block text-xs text-gray-400 mt-0.5 ml-5">{m.description}</span>
                    </button>
                  );
                })}
              </div>
              {form.sslMode === 'verify-full' && (
                <span role="alert" className="flex gap-1.5 mt-1.5 text-xs text-amber-300">
                  <AlertTriangle className="w-3.5 h-3.5 shrink-0 mt-px" />
                  <span>
                    The server's CA certificate must be in the Agent Server (the driver reads ~/.postgresql/root.crt); it cannot be uploaded
                    here yet. Without it, Test fails: use Require, which still encrypts.
                  </span>
                </span>
              )}
              {form.sslMode === 'disable' && form.provider === 'supabase' && (
                <span role="alert" className="flex gap-1.5 mt-1.5 text-xs text-amber-300">
                  <AlertTriangle className="w-3.5 h-3.5 shrink-0 mt-px" />Over the internet, Disable sends the password and the rows in plain text: use Require.
                </span>
              )}
            </Field>
            {/* In Supabase the connection method sets it */}
            {form.provider !== 'supabase' && <label className="flex items-start gap-2 text-sm text-gray-200">
              <input type="checkbox" className="mt-0.5 accent-emerald-500" checked={form.transactionPooler}
                     onChange={(e) => set({ transactionPooler: e.target.checked })} />
              <span>
                Transaction pooler
                <span className="block text-xs text-gray-500">PgBouncer or another pooler in transaction mode: no prepared statements on the server.</span>
              </span>
            </label>}
            {form.provider === 'supabase' && (
              <p className="flex gap-1.5 text-xs text-gray-400">
                <Info className="w-3.5 h-3.5 shrink-0 mt-px" />
                <span>
                  Create a role that can only read what the flows need, instead of postgres.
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
          <span>{test.ok ? 'Connected' : test.error ?? 'Failed'}{test.status != null ? ` · HTTP ${test.status}` : ''} · {test.duration_ms} ms</span>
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
