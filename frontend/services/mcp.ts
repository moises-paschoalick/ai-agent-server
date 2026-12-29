import type { McpAuthType, McpChanges, McpServer } from '../types';

/** The `mcp` item of an assistant's tools. */
export interface McpItem {
  type: 'mcp';
  server_label: string;
  server_id: string;
  allowed_tools?: string[];
}

export interface McpForm {
  name: string;
  url: string;
  authType: McpAuthType;
  headerName: string;
  /** Empty while editing keeps the stored one. */
  secret: string;
}

export interface McpPreset {
  id: string;
  label: string;
  /** `tested`: checked by us in a conversation. `example`: not checked in a conversation. */
  group: 'tested' | 'example' | 'custom';
  note: string;
  form: McpForm;
}

const preset = (group: McpPreset['group'], id: string, label: string, url: string, note: string, auth: Partial<McpForm> = {}): McpPreset =>
  ({ id, label, group, note, form: { name: group === 'custom' ? '' : label, url, authType: 'none', headerName: '', secret: '', ...auth } });

/** Shortcuts of the form. A `YOUR...` in an address has to be replaced before connecting. */
export const MCP_PRESETS: McpPreset[] = [
  preset('tested', 'exa', 'Exa', 'https://mcp.exa.ai/mcp', 'Web search. It works without a key, with a lower limit; with one, choose Bearer token.'),
  preset('tested', 'context7', 'Context7', 'https://mcp.context7.com/mcp',
    'Documentation of libraries and frameworks. It works without a key; for frequent use, create one and choose Bearer token. Tick both tools: one finds the library and the other reads its docs.'),
  preset('example', 'deepwiki', 'DeepWiki', 'https://mcp.deepwiki.com/mcp', 'Explains public GitHub repositories. No key.'),
  preset('example', 'microsoft', 'Microsoft Learn', 'https://learn.microsoft.com/api/mcp', 'Microsoft and Azure documentation. No key.'),
  preset('example', 'aws', 'AWS Knowledge', 'https://knowledge-mcp.global.api.aws', 'AWS documentation. No key.'),
  preset('example', 'cloudflare', 'Cloudflare Docs', 'https://docs.mcp.cloudflare.com/mcp', 'Cloudflare documentation. No key.'),
  preset('example', 'github', 'GitHub', 'https://api.githubcopilot.com/mcp/readonly',
    'Issues, pull requests and code, read only by this address. Use a personal access token that only reads the repositories you need.', { authType: 'bearer' }),
  preset('example', 'supabase', 'Supabase', 'https://mcp.supabase.com/mcp?project_ref=YOUR_PROJECT_REF&read_only=true',
    'Queries on your project, read only by this address. Put the id of the project in it and use a personal access token. For internal use: whoever talks to the assistant can read the database.', { authType: 'bearer' }),
  preset('example', 'google-maps', 'Google Maps', 'https://mapstools.googleapis.com/mcp',
    'Places, routes and weather. It needs a Google Maps Platform key. Its tools are long: tick only the ones you need.', { authType: 'header', headerName: 'X-Goog-Api-Key' }),
  preset('example', 'n8n', 'n8n', 'https://YOUR-N8N/mcp/YOUR-PATH',
    'Your own workflows as tools. Copy the production URL of the MCP Server Trigger node and use the token of its Bearer auth. In your network, its host goes in AGENT_MCP_ALLOWED_HOSTS.', { authType: 'bearer' }),
  preset('custom', 'custom', 'Custom', '', 'Any server that speaks MCP over Streamable HTTP.'),
];

export const MCP_AUTH: { id: McpAuthType; label: string }[] = [
  { id: 'none', label: 'None' },
  { id: 'bearer', label: 'Bearer token' },
  { id: 'header', label: 'Header with a key' },
];

/** More tools than this cost more in every call and make the choice harder for the model. */
export const MANY_MCP_TOOLS = 20;
const MAX_LABEL = 24;

export const toMcpForm = (s: McpServer): McpForm =>
  ({ name: s.name, url: s.url, authType: s.auth.type, headerName: s.auth.header_name ?? '', secret: '' });

/** Body of POST and PUT; an empty secret is left out, so the server keeps the stored one. */
export function mcpBody(form: McpForm, digest?: string): Record<string, unknown> {
  return {
    name: form.name.trim(),
    url: form.url.trim(),
    auth: {
      type: form.authType,
      ...(form.authType === 'header' ? { header_name: form.headerName.trim() } : {}),
      ...(form.authType !== 'none' && form.secret.trim() ? { secret: form.secret.trim() } : {}),
    },
    ...(digest ? { digest } : {}),
  };
}

const origin = (url: string) => {
  try {
    return new URL(url.trim()).origin;
  } catch {
    return url.trim();
  }
};

/** The secret has to be typed: there is none yet, or the stored one would go to another address. */
export const needsSecret = (form: McpForm, server: McpServer | null) =>
  form.authType !== 'none' && (!server?.auth.secret_set || origin(form.url) !== origin(server.url));

export const canConnect = (form: McpForm, server: McpServer | null) =>
  !!form.name.trim() && !!form.url.trim() && !/YOUR[-_]/.test(form.url) && (form.authType !== 'header' || !!form.headerName.trim())
  && (!needsSecret(form, server) || !!form.secret.trim());

export const noChanges = (c: McpChanges) => !c.added.length && !c.changed.length && !c.removed.length;

function parsed(toolsJson: string): any[] | null {
  try {
    const tools = JSON.parse(toolsJson.trim() || '[]');
    return Array.isArray(tools) ? tools : null;
  } catch {
    return null;
  }
}

const isMcp = (tool: any): tool is McpItem => tool?.type === 'mcp';

/** The mcp items of the tools JSON; null when it is not a valid list. */
export const mcpItems = (toolsJson: string): McpItem[] | null => parsed(toolsJson)?.filter(isMcp) ?? null;

/** A label of the server's name that the assistant does not use yet: a-z, 0-9 and "-". */
export function labelFor(name: string, used: string[]): string {
  const base = name.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase().replace(/[^a-z0-9]+/g, '-')
    .slice(0, MAX_LABEL).replace(/^-+|-+$/g, '') || 'mcp';
  if (!used.includes(base)) return base;
  for (let n = 2; ; n++) {
    const label = `${base.slice(0, MAX_LABEL - `-${n}`.length)}-${n}`;
    if (!used.includes(label)) return label;
  }
}

const write = (tools: any[]) => JSON.stringify(tools, null, 2);

/** Adds the server with no tool allowed. */
export function addMcp(toolsJson: string, server: McpServer): string {
  const tools = parsed(toolsJson);
  if (!tools) return toolsJson;
  const label = labelFor(server.name, tools.filter(isMcp).map((t) => t.server_label));
  return write([...tools, { type: 'mcp', server_label: label, server_id: server.id, allowed_tools: [] }]);
}

/** Changes the `index`-th mcp item, or takes it out with null; the other tools stay as they are. */
export function changeMcp(toolsJson: string, index: number, patch: Partial<McpItem> | null): string {
  const tools = parsed(toolsJson);
  if (!tools) return toolsJson;
  let at = -1;
  return write(tools.flatMap((t) => {
    if (!isMcp(t) || ++at !== index) return [t];
    return patch ? [{ ...t, ...patch }] : [];
  }));
}

export const toggleTool = (allowed: string[] | undefined, name: string, on: boolean): string[] =>
  on ? [...(allowed ?? []).filter((t) => t !== name), name] : (allowed ?? []).filter((t) => t !== name);

export const allowedCount = (items: McpItem[]) => items.reduce((sum, i) => sum + new Set(i.allowed_tools ?? []).size, 0);

/** A ticked tool may change data: with a channel, anyone who writes to it can trigger it. */
export const changesData = (items: McpItem[], servers: McpServer[]) => items.some((i) => (i.allowed_tools ?? []).some((name) => {
  const tool = servers.find((s) => s.id === i.server_id)?.tools.find((t) => t.name === name);
  return tool !== undefined && !tool.read_only;
}));
