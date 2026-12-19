import { describe, expect, it } from 'vitest';
import type { PlaygroundMessage } from '../types';
import { appendPlayground, attachments, refreshPlayground, toolsLabel } from './playground';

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
