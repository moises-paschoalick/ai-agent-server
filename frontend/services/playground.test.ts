import { describe, expect, it } from 'vitest';
import type { PlaygroundMessage } from '../types';
import { appendPlayground, attachments, callerLabel, earlierLabel, earlierTexts, entryLabel, knownCallers, refreshPlayground, toolsLabel } from './playground';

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
