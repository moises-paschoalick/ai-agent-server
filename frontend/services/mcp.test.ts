import { describe, expect, it, vi, afterEach } from 'vitest';
import type { McpServer } from '../types';
import { ApiError, apiService } from './api';
import { MCP_PRESETS, addMcp, allowedCount, canConnect, changeMcp, changesData, labelFor, mcpBody, mcpItems, needsSecret, toMcpForm, toggleTool } from './mcp';

afterEach(() => vi.unstubAllGlobals());

const server = (extra: Partial<McpServer> = {}): McpServer => ({
  id: 'mcps_1', name: 'Exa', url: 'https://mcp.exa.ai/mcp', auth: { type: 'bearer', secret_set: true },
  tools: [{ name: 'search', read_only: true, available: true }, { name: 'remove', read_only: false, available: true }],
  tools_updated_at: 1, assistants: [], created_at: 1, updated_at: 1, ...extra,
});
const FUNCTION = { type: 'function', function: { name: 'f' } };
const SEARCH = { type: 'file_search', file_search: { max_num_results: 8 } };

describe('mcp items in the tools JSON', () => {
  it('adds a server with nothing ticked and keeps the other tools', () => {
    const tools = JSON.parse(addMcp(JSON.stringify([FUNCTION, SEARCH]), server()));
    expect(tools).toEqual([FUNCTION, SEARCH, { type: 'mcp', server_label: 'exa', server_id: 'mcps_1', allowed_tools: [] }]);
    const twice = mcpItems(addMcp(JSON.stringify(tools), server()));
    expect(twice?.map((i) => i.server_label)).toEqual(['exa', 'exa-2']);
  });

  it('changes and removes only the item asked for', () => {
    const json = JSON.stringify([{ type: 'mcp', server_label: 'a', server_id: '1' }, FUNCTION, { type: 'mcp', server_label: 'b', server_id: '2' }]);
    expect(mcpItems(changeMcp(json, 1, { allowed_tools: ['x'] }))).toEqual([
      { type: 'mcp', server_label: 'a', server_id: '1' }, { type: 'mcp', server_label: 'b', server_id: '2', allowed_tools: ['x'] }]);
    expect(JSON.parse(changeMcp(json, 0, null))).toEqual([FUNCTION, { type: 'mcp', server_label: 'b', server_id: '2' }]);
  });

  it('leaves invalid JSON alone', () => {
    expect(mcpItems('[')).toBeNull();
    expect(addMcp('[', server())).toBe('[');
    expect(changeMcp('{}', 0, null)).toBe('{}');
  });

  it('makes labels the server accepts', () => {
    expect(labelFor('Catálogo da Loja!', [])).toBe('catalogo-da-loja');
    expect(labelFor('日本', [])).toBe('mcp');
    const long = 'a'.repeat(40);
    expect(labelFor(long, [])).toHaveLength(24);
    expect(labelFor(long, ['a'.repeat(24)])).toBe(`${'a'.repeat(22)}-2`);
  });

  it('counts the ticked tools and finds the ones that change data', () => {
    const item = { type: 'mcp' as const, server_label: 'exa', server_id: 'mcps_1' };
    expect(toggleTool(undefined, 'search', true)).toEqual(['search']);
    expect(toggleTool(['search', 'remove'], 'search', false)).toEqual(['remove']);
    expect(allowedCount([{ ...item, allowed_tools: ['search'] }, item])).toBe(1);
    expect(changesData([{ ...item, allowed_tools: ['search'] }], [server()])).toBe(false);
    expect(changesData([{ ...item, allowed_tools: ['remove'] }], [server()])).toBe(true);
    // Gone from the service: it is not offered, so it changes nothing
    expect(changesData([{ ...item, allowed_tools: ['old'] }], [server()])).toBe(false);
  });
});

describe('connecting a server', () => {
  it('sends the secret only when it was typed', () => {
    const form = toMcpForm(server());
    expect(form.secret).toBe('');
    expect(mcpBody(form)).toEqual({ name: 'Exa', url: 'https://mcp.exa.ai/mcp', auth: { type: 'bearer' } });
    expect(mcpBody({ ...form, authType: 'header', headerName: 'x-api-key', secret: ' k ' }, 'd1'))
      .toEqual({ name: 'Exa', url: 'https://mcp.exa.ai/mcp', auth: { type: 'header', header_name: 'x-api-key', secret: 'k' }, digest: 'd1' });
    expect(mcpBody({ ...form, authType: 'none', secret: 'k' }).auth).toEqual({ type: 'none' });
  });

  it('asks for the secret again when the address changes', () => {
    const form = toMcpForm(server());
    expect(needsSecret(form, server())).toBe(false);
    expect(needsSecret({ ...form, url: 'https://mcp.exa.ai/other' }, server())).toBe(false);
    expect(needsSecret({ ...form, url: 'https://example.com/mcp' }, server())).toBe(true);
    expect(canConnect({ ...form, url: 'https://example.com/mcp' }, server())).toBe(false);
    // As they are, only the ones that need no key connect
    expect(MCP_PRESETS.filter((p) => canConnect(p.form, null)).map((p) => p.id))
      .toEqual(['exa', 'context7', 'deepwiki', 'microsoft', 'aws', 'cloudflare']);
    // With a key too, but not while the address has a part to fill in
    expect(MCP_PRESETS.filter((p) => p.form.authType !== 'none' && canConnect({ ...p.form, secret: 'k' }, null)).map((p) => p.id))
      .toEqual(['github', 'google-maps']);
    const supabase = MCP_PRESETS.find((p) => p.id === 'supabase')!.form;
    expect(canConnect({ ...supabase, url: supabase.url.replace('YOUR_PROJECT_REF', 'abc'), secret: 'k' }, null)).toBe(true);
  });

  it('keeps the changes that come with a refused update', async () => {
    const changes = { digest: 'd', added: [], changed: [], removed: [] };
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response(JSON.stringify({ error: { message: 'changed', code: 'mcp_tools_changed', changes } }), { status: 409 })));
    const error = await apiService.updateMcpServer('mcps_1', {}).catch((e) => e);
    expect(error).toBeInstanceOf(ApiError);
    expect(error.changes).toEqual(changes);
  });
});
