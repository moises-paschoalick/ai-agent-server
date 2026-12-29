import { describe, expect, it } from 'vitest';
import type { ApiCall, ApiRunServerItem, ApiRunTimeline, PlaygroundMessage } from '../types';
import { appendPlayground, attachments, callLine, callerLabel, earlierLabel, earlierTexts, entryLabel, knownCallers, refreshPlayground, shortRoute, toolsLabel, waterfall } from './playground';

const msg = (run_id: string, created_at: number, status = 'completed') =>
  ({ run_id, created_at, status, tools: { count: 0, failed: 0, names: [] } }) as unknown as PlaygroundMessage;

describe('playground list', () => {
  it('replaces the list when the first page has everything', () => {
    const prev = { items: [msg('r1', 1)], hasMore: false };
    expect(refreshPlayground(prev, { data: [msg('r2', 2), msg('r1', 1, 'failed')], last_id: 'r1', has_more: false }))
      .toEqual({ items: [msg('r2', 2), msg('r1', 1, 'failed')], hasMore: false });
  });

  it('keeps the older messages loaded below a fresh first page', () => {
    const prev = { items: [msg('r3', 3), msg('r2', 2), msg('r1', 1)], hasMore: false };
    const next = refreshPlayground(prev, { data: [msg('r4', 4), msg('r3', 3)], last_id: 'r3', has_more: true });
    expect(next.items.map((m) => m.run_id)).toEqual(['r4', 'r3', 'r2', 'r1']);
    expect(next.hasMore).toBe(false);
  });

  it('appends the next page without repeating', () => {
    const prev = { items: [msg('r3', 3), msg('r2', 2)], hasMore: true };
    expect(appendPlayground(prev, { data: [msg('r2', 2), msg('r1', 1)], last_id: 'r1', has_more: false }).items.map((m) => m.run_id))
      .toEqual(['r3', 'r2', 'r1']);
  });

  it('labels the attachments and the tools', () => {
    expect(attachments({ text: 'oi', images: 2, files: 1 })).toBe('2 images · 1 file');
    expect(attachments({ text: 'oi', images: 0, files: 0 })).toBeNull();
    expect(attachments(null)).toBeNull();
    expect(toolsLabel({ count: 0, failed: 0, names: [] })).toBe('no tools');
    expect(toolsLabel({ count: 1, failed: 0, names: ['a'] })).toBe('1 tool');
    expect(toolsLabel({ count: 2, failed: 1, names: ['a', 'b'] })).toBe('2 tools · 1 failed');
  });
});

describe('API runs', () => {
  it('names the entry and the key of a run', () => {
    expect(entryLabel('chat')).toBe('/chat');
    expect(entryLabel('v1')).toBe('/v1');
    expect(callerLabel({ caller: '3f9a0c2b7d41', playground_key: false })).toBe('…2b7d41');
    expect(callerLabel({ caller: '3f9a0c2b7d41', playground_key: true })).toBe('playground key');
    expect(callerLabel({ caller: null, playground_key: false })).toBe('no key');
  });

  it('offers each key once, keeping those offered before', () => {
    const first = knownCallers([], [
      { caller: 'aaaaaaaaaaaa', playground_key: false },
      { caller: 'bbbbbbbbbbbb', playground_key: true },
      { caller: 'aaaaaaaaaaaa', playground_key: false },
      { caller: null, playground_key: false },
    ]);
    expect(first).toEqual([{ caller: 'aaaaaaaaaaaa', label: '…aaaaaa' }, { caller: 'bbbbbbbbbbbb', label: 'playground key' }]);
    // Filtered by one key, the list brings only that key: the others stay in the filter
    expect(knownCallers(first, [{ caller: 'bbbbbbbbbbbb', playground_key: true }])).toBe(first);
    expect(knownCallers(first, [{ caller: 'cccccccccccc', playground_key: false }]).map((k) => k.caller))
      .toEqual(['aaaaaaaaaaaa', 'bbbbbbbbbbbb', 'cccccccccccc']);
  });
});

describe('earlier messages', () => {
  it('says how many user messages came before the input', () => {
    const input = (earlier_messages?: number) => ({ text: 'oi', images: 0, files: 0, earlier_messages });
    expect(earlierLabel(input(2))).toBe('+2 messages');
    expect(earlierLabel(input(1))).toBe('+1 message');
    expect(earlierLabel(input(0))).toBeNull();
    expect(earlierLabel(input())).toBeNull();
    expect(earlierLabel(null)).toBeNull();
  });
});

describe('earlier texts', () => {
  const m = (role: string, value: string) => ({ role, content: [{ type: 'text', text: { value } }] });
  it('takes the user messages back to the previous answer, oldest first', () => {
    expect(earlierTexts([m('user', 'segunda'), m('user', 'primeira'), m('assistant', 'ok'), m('user', 'antiga')], 5))
      .toEqual(['primeira', 'segunda']);
    expect(earlierTexts([m('user', 'segunda'), m('user', 'primeira')], 1)).toEqual(['segunda']);
    expect(earlierTexts([], 2)).toEqual([]);
  });
});

const apiCall = (over: Partial<ApiCall>): ApiCall => ({
  at: '2026-12-23T10:00:00Z', method: 'POST', route: '/v1/threads/{thread_id}/messages', status: 200,
  latency_ms: 12, count: 1, last_at: null, run_status: null, ...over,
});

describe('calls of an API run', () => {
  it('shortens the thread part of the route', () => {
    expect(shortRoute('/v1/threads/{thread_id}/runs/{run_id}')).toBe('…/runs/{run_id}');
    expect(shortRoute('/threads/{thread_id}/stop')).toBe('…/stop');
    expect(shortRoute('/v1/threads')).toBe('/v1/threads');
    expect(shortRoute('/chat')).toBe('/chat');
  });

  it('shows a call with its time and a group with its count, span and last status', () => {
    expect(callLine(apiCall({}))).toEqual({ method: 'POST', route: '…/messages', status: '200', failed: false, detail: '12 ms' });
    const group = callLine(apiCall({ method: 'GET', route: '/v1/threads/{thread_id}/runs/{run_id}', count: 14,
      last_at: '2026-12-23T10:00:07Z', run_status: 'requires_action' }));
    expect(group.detail).toBe('×14 · 7 s · last status requires_action');
    expect(callLine(apiCall({ status: 400 })).failed).toBe(true);
  });
});

describe('waterfall', () => {
  const call = (over: Partial<ApiCall>): ApiCall => ({
    at: '2026-11-20T12:00:00.000Z', method: 'POST', route: '/v1/threads/{thread_id}/runs', status: 200, latency_ms: 20,
    count: 1, last_at: null, run_status: null, ...over,
  });
  const server = (over: Partial<ApiRunServerItem>): ApiRunServerItem => ({
    kind: 'model', start: '2026-11-20T12:00:00.000Z', latency_ms: null, ttft_ms: null, model: null, prompt_tokens: null,
    completion_tokens: null, outcome: null, name: null, tool_kind: null, waiting: null, ...over,
  });
  const timeline = (calls: ApiCall[], items: ApiRunServerItem[]): ApiRunTimeline => ({ run_id: 'run_1', start: null, end: null, calls, server: items });

  it('places each bar on one axis from the first start to the last end', () => {
    const w = waterfall(timeline(
      [call({}), call({ at: '2026-11-20T12:00:09.000Z', latency_ms: 1000, route: '/v1/threads/{thread_id}/runs/{run_id}/submit_tool_outputs' })],
      [server({ start: '2026-11-20T12:00:01.000Z', latency_ms: 4000, ttft_ms: 1000, outcome: 'tool_call' })]), null);

    expect(w.rows.map((r) => r.side)).toEqual(['program', 'server', 'program']);
    expect(w.rows[0].left).toBe(0);
    expect(w.rows[0].width).toBeCloseTo(0.2);
    expect(w.rows[2].left).toBeCloseTo(90);
    expect(w.rows[2].width).toBeCloseTo(10);
    expect(w.rows[2].label).toBe('…/runs/{run_id}/submit_tool_outputs');
    expect(w.rows[1]).toMatchObject({ kind: 'model', method: 'LLM', left: 10, width: 40, firstToken: 0.25, duration: '4.0 s' });
    expect(w.rows[1].title).toContain('first token 1.0 s');
    expect(w.rows[1].title).toContain('answer 3.0 s');
  });

  it('draws a group of reads from its first to its last read', () => {
    const w = waterfall(timeline([call({}), call({
      method: 'GET', route: '/v1/threads/{thread_id}/runs/{run_id}', at: '2026-11-20T12:00:01.000Z', last_at: '2026-11-20T12:00:08.000Z',
      latency_ms: 2000, count: 14, run_status: 'requires_action',
    })], [server({ start: '2026-11-20T12:00:00.000Z', latency_ms: 500 })]), null);

    expect(w.rows.map((r) => r.kind)).toEqual(['call', 'model', 'group']);
    expect(w.rows[2]).toMatchObject({ kind: 'group', duration: '×14 · 7 s', note: 'last status requires_action', left: 10, width: 90 });
  });

  it('runs a client tool that waits for the program until now', () => {
    const items = [server({ kind: 'tool', name: 'get_order_status', tool_kind: 'client', start: '2026-11-20T12:00:02.000Z', waiting: true })];
    const w = waterfall(timeline([call({})], items), Date.parse('2026-11-20T12:00:10.000Z'));

    expect(w.rows[1]).toMatchObject({ kind: 'client', method: 'TOOL', waiting: true, note: 'waiting for the program', left: 20, width: 80, duration: '8.0 s…' });
  });

  it('ends a client tool when the program sent the result', () => {
    const items = [server({ kind: 'tool', name: 'get_order_status', tool_kind: 'client', start: '2026-11-20T12:00:02.000Z', latency_ms: 3000, waiting: false })];
    const w = waterfall(timeline([call({ at: '2026-11-20T12:00:05.000Z', latency_ms: 5000 })], items), null);

    expect(w.rows[0]).toMatchObject({ kind: 'client', waiting: false, note: 'run by the program', duration: '3.0 s', left: 0, width: 37.5 });
  });

  it('marks a failed call and says when no server event was kept', () => {
    const w = waterfall(timeline([call({ status: 400, latency_ms: 0 })], []), null);

    expect(w.rows[0]).toMatchObject({ failed: true, width: 0 });
    const tools = waterfall(timeline([], [server({ latency_ms: 900, ttft_ms: 900, outcome: 'tool_call' })]), null);
    expect(tools.rows[0].firstToken).toBeNull();
    expect(tools.rows[0].title).toContain('no text streamed');
    expect(w.noServer).toBe(true);
    expect(waterfall(timeline([], []), null)).toEqual({ rows: [], noServer: false });
  });
});
