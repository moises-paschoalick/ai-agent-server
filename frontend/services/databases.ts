import type { DbFilter, DbFilterOp } from '../types';

/** The operators of the table viewer, with the label shown and whether they take a value. */
export const FILTER_OPS: { op: DbFilterOp; label: string; value: boolean }[] = [
  { op: 'eq', label: '=', value: true },
  { op: 'neq', label: '≠', value: true },
  { op: 'lt', label: '<', value: true },
  { op: 'lte', label: '≤', value: true },
  { op: 'gt', label: '>', value: true },
  { op: 'gte', label: '≥', value: true },
  { op: 'contains', label: 'contains', value: true },
  { op: 'is_null', label: 'is null', value: false },
  { op: 'not_null', label: 'is not null', value: false },
];

export const takesValue = (op: DbFilterOp) => FILTER_OPS.find((o) => o.op === op)?.value ?? true;

/** The filters sent to the server: those with a column, without a value where the operator takes none. */
export function filtersBody(filters: DbFilter[]): DbFilter[] {
  return filters
    .filter((f) => f.column)
    .map((f) => (takesValue(f.op) ? { column: f.column, op: f.op, value: f.value ?? '' } : { column: f.column, op: f.op }));
}

/** An identifier in double quotes, inner quotes doubled, as Postgres reads it. */
export const quoteIdent = (name: string) => `"${name.replace(/"/g, '""')}"`;

/** A :name parameter for a column: letters, digits and _ only, unique in the query. */
function parameterName(column: string, taken: Set<string>): string {
  let base = column.replace(/[^A-Za-z0-9_]/g, '_').replace(/^_+|_+$/g, '') || 'value';
  if (/^[0-9]/.test(base)) base = `p_${base}`;
  let name = base;
  for (let n = 2; taken.has(name); n++) name = `${base}_${n}`;
  taken.add(name);
  return name;
}

export interface CopiedQuery {
  sql: string;
  /** The value of each :parameter, as filtered in the grid. */
  params: Record<string, string>;
}

/**
 * The SELECT of the grid as the Postgres node takes it: quoted names, each filter value as a :parameter, the order
 * and the page size. `contains` keeps the raw value in the parameter and adds the % in the SQL.
 */
export function copyAsQuery(q: {
  schema: string;
  table: string;
  columns: string[];
  filters: DbFilter[];
  orderBy?: string | null;
  direction?: 'asc' | 'desc';
  limit: number;
}): CopiedQuery {
  const taken = new Set<string>();
  const params: Record<string, string> = {};
  const where = filtersBody(q.filters).map((f) => {
    const column = quoteIdent(f.column);
    if (f.op === 'is_null') return `${column} IS NULL`;
    if (f.op === 'not_null') return `${column} IS NOT NULL`;
    const name = parameterName(f.column, taken);
    params[name] = f.value ?? '';
    if (f.op === 'contains') return `${column}::text ILIKE '%' || :${name} || '%'`;
    const sqlOp = { eq: '=', neq: '<>', lt: '<', lte: '<=', gt: '>', gte: '>=' }[f.op];
    return `${column} ${sqlOp} :${name}`;
  });
  const cols = q.columns.length ? q.columns.map(quoteIdent).join(', ') : '*';
  const sql = `SELECT ${cols} FROM ${quoteIdent(q.schema)}.${quoteIdent(q.table)}`
    + (where.length ? ` WHERE ${where.join(' AND ')}` : '')
    + (q.orderBy ? ` ORDER BY ${quoteIdent(q.orderBy)} ${(q.direction ?? 'asc').toUpperCase()}` : '')
    + ` LIMIT ${q.limit}`;
  return { sql, params };
}

export interface ParsedConnectionString {
  host: string;
  port: number;
  database: string;
  user: string;
  password: string;
  supabase: boolean;
}

/** Hosts of Supabase: the poolers and the direct connection. */
export const isSupabaseHost = (host: string) => /(^|\.)supabase\.(com|co)$/i.test(host);

/**
 * Splits a postgresql:// URI (as the Supabase dashboard shows it) into the fields of the form; the password goes to
 * the secret field. Returns the reason when the text is not such a URI.
 */
export function parseConnectionString(text: string): ParsedConnectionString | { error: string } {
  const trimmed = text.trim();
  const match = /^(postgres|postgresql):\/\//i.exec(trimmed);
  if (!match) return { error: 'Paste a URI that starts with postgresql:// or postgres://.' };
  let url: URL;
  try {
    url = new URL(`http://${trimmed.slice(match[0].length)}`);
  } catch {
    return { error: 'The connection string is not a valid URI.' };
  }
  if (!url.hostname) return { error: 'The connection string has no host.' };
  if (!url.username) return { error: 'The connection string has no user.' };
  const port = url.port ? Number(url.port) : 5432;
  let database: string;
  let user: string;
  let password: string;
  try {
    database = decodeURIComponent(url.pathname.replace(/^\//, '')) || 'postgres';
    user = decodeURIComponent(url.username);
    password = decodeURIComponent(url.password);
  } catch {
    return { error: 'The connection string has an invalid % escape.' };
  }
  const host = url.hostname.replace(/^\[(.*)\]$/, '$1');
  return { host, port, database, user, password, supabase: isSupabaseHost(host) };
}

/**
 * A password the dashboard leaves for the user to replace, such as Supabase's [YOUR-PASSWORD]: never a real one.
 */
export function isPasswordPlaceholder(password: string): boolean {
  const p = password.trim();
  return /^\[.*\]$/.test(p) || /^<.*>$/.test(p) || /^\{.*\}$/.test(p) || /^\*+$/.test(p)
    || /^your[-_ ]?(db[-_ ]?|database[-_ ]?)?password$/i.test(p) || /^password$/i.test(p);
}

/** The Supabase pooler on 6543 works in transaction mode. */
export const SUPABASE_TRANSACTION_PORT = 6543;
export const SUPABASE_SESSION_PORT = 5432;
export const SUPABASE_HOST_TEMPLATE = 'aws-0-<region>.pooler.supabase.com';
export const SUPABASE_USER_TEMPLATE = 'postgres.<project-ref>';
export const SUPABASE_DIRECT_HOST_TEMPLATE = 'db.<project-ref>.supabase.co';

/** The direct host of a Supabase project, db.<ref>.supabase.co: IPv6 only unless the project has the IPv4 add-on. */
export const isSupabaseDirectHost = (host: string) => /^db\.[^.]+\.supabase\.co$/i.test(host.trim());

export type SupabaseMethod = 'direct' | 'transaction' | 'session';

/** The connection method of the Connect dialog of Supabase that host and port match. */
export function supabaseMethodOf(host: string, port: string | number): SupabaseMethod {
  if (isSupabaseDirectHost(host)) return 'direct';
  return String(port).trim() === String(SUPABASE_TRANSACTION_PORT) ? 'transaction' : 'session';
}

/**
 * Host, port, user and pooler mode for a method, keeping the project ref and the region already typed in any of
 * the forms (db.<ref>.supabase.co, postgres.<ref>, aws-N-<region>.pooler.supabase.com).
 */
export function supabaseMethodFields(method: SupabaseMethod, f: { host: string; pgUser: string }):
  { host: string; port: string; pgUser: string; transactionPooler: boolean } {
  const ref = /^db\.([^.]+)\.supabase\.co$/i.exec(f.host.trim())?.[1] ?? /^postgres\.(.+)$/.exec(f.pgUser.trim())?.[1] ?? null;
  const pooler = /\.pooler\.supabase\.com$/i.test(f.host.trim()) ? f.host.trim() : SUPABASE_HOST_TEMPLATE;
  if (method === 'direct') {
    return { host: ref ? `db.${ref}.supabase.co` : SUPABASE_DIRECT_HOST_TEMPLATE, port: String(SUPABASE_SESSION_PORT), pgUser: 'postgres', transactionPooler: false };
  }
  const user = ref ? `postgres.${ref}` : SUPABASE_USER_TEMPLATE;
  return method === 'transaction'
    ? { host: pooler, port: String(SUPABASE_TRANSACTION_PORT), pgUser: user, transactionPooler: true }
    : { host: pooler, port: String(SUPABASE_SESSION_PORT), pgUser: user, transactionPooler: false };
}

/** A value of a cell as text for the grid: JSON for objects and lists, "NULL" for null. */
export function cellText(value: unknown): string {
  if (value === null || value === undefined) return 'NULL';
  if (typeof value === 'object') return JSON.stringify(value);
  return String(value);
}

/**
 * The :name parameters of a Postgres node's SQL, in order, each once, as the server finds them: not inside quotes,
 * dollar quotes or comments, and not the :: of a cast.
 */
/**
 * The first table a SQL reads (after FROM, JOIN, UPDATE, INTO or DELETE FROM), as schema and name, so View tables can
 * open it; public when no schema is written. null for none, or a subquery or function there.
 */
export function firstTableOf(sql: string): { schema: string; table: string } | null {
  const clean = sql.replace(/--[^\n]*/g, ' ').replace(/\/\*[\s\S]*?\*\//g, ' ').replace(/'(?:[^']|'')*'/g, "''");
  const ident = String.raw`(?:"(?:[^"]|"")+"|[A-Za-z_][\w$]*)`;
  const re = new RegExp(String.raw`\b(?:from|join|update|into)\s+(${ident})(?:\s*\.\s*(${ident}))?(\s*\()?`, 'gi');
  const unquote = (s: string) => (s.startsWith('"') ? s.slice(1, -1).replace(/""/g, '"') : s.toLowerCase());
  for (const m of clean.matchAll(re)) {
    if (m[3]) continue; // a function such as generate_series(...)
    const first = unquote(m[1]);
    if (!m[2] && ['select', 'lateral', 'only'].includes(first)) continue;
    return m[2] ? { schema: first, table: unquote(m[2]) } : { schema: 'public', table: first };
  }
  return null;
}

export function sqlParameterNames(sql: string): string[] {
  const names: string[] = [];
  let i = 0;
  while (i < sql.length) {
    const ch = sql[i];
    if (ch === "'" || ch === '"') {
      const end = sql.indexOf(ch, i + 1);
      i = end < 0 ? sql.length : end + 1;
    } else if (ch === '-' && sql[i + 1] === '-') {
      const end = sql.indexOf('\n', i);
      i = end < 0 ? sql.length : end + 1;
    } else if (ch === '/' && sql[i + 1] === '*') {
      const end = sql.indexOf('*/', i + 2);
      i = end < 0 ? sql.length : end + 2;
    } else if (ch === '$') {
      const tag = /^\$[A-Za-z_]*\$/.exec(sql.slice(i));
      if (tag) {
        const end = sql.indexOf(tag[0], i + tag[0].length);
        i = end < 0 ? sql.length : end + tag[0].length;
      } else i++;
    } else if (ch === ':' && sql[i + 1] === ':') {
      i += 2;
    } else if (ch === ':') {
      const name = /^[A-Za-z0-9_]+/.exec(sql.slice(i + 1));
      if (name) {
        if (!names.includes(name[0])) names.push(name[0]);
        i += 1 + name[0].length;
      } else i++;
    } else i++;
  }
  return names;
}

/** The value a parameter comes filled with in Run: the node's own value when it is fixed, not an expression. */
export function testValueOf(param: unknown): string {
  if (param === null || param === undefined) return '';
  const text = typeof param === 'string' ? param : JSON.stringify(param);
  return text.includes('{{') ? '' : text;
}
