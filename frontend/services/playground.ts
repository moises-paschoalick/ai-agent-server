import type { PlaygroundMessage, PlaygroundMessagePage } from '../types';

export interface LoadedPlayground {
  items: PlaygroundMessage[];
  hasMore: boolean;
}

/**
 * The first page read again, with the older messages loaded by "Load more" kept below it: a poll brings new messages
 * and new states without losing what was scrolled to.
 */
export function refreshPlayground(prev: LoadedPlayground, page: PlaygroundMessagePage): LoadedPlayground {
  if (!page.has_more || page.data.length === 0) return { items: page.data, hasMore: page.has_more };
  const fresh = new Set(page.data.map((m) => m.run_id));
  const oldest = page.data[page.data.length - 1].created_at;
  const older = prev.items.filter((m) => !fresh.has(m.run_id) && m.created_at <= oldest);
  return { items: [...page.data, ...older], hasMore: older.length ? prev.hasMore : page.has_more };
}

/** "Load more": the next page under what is there. */
export function appendPlayground(prev: LoadedPlayground, page: PlaygroundMessagePage): LoadedPlayground {
  const known = new Set(prev.items.map((m) => m.run_id));
  return { items: [...prev.items, ...page.data.filter((m) => !known.has(m.run_id))], hasMore: page.has_more };
}

/** What came with the text: "2 images · 1 file", or null. */
export function attachments(input: PlaygroundMessage['input']): string | null {
  if (!input) return null;
  const parts = [
    input.images ? `${input.images} image${input.images > 1 ? 's' : ''}` : null,
    input.files ? `${input.files} file${input.files > 1 ? 's' : ''}` : null,
  ].filter(Boolean);
  return parts.length ? parts.join(' · ') : null;
}

/** The tools of a message in one line: "no tools", "2 tools", "2 tools · 1 failed". */
export function toolsLabel(tools: PlaygroundMessage['tools']): string {
  if (!tools.count) return 'no tools';
  const base = `${tools.count} tool${tools.count > 1 ? 's' : ''}`;
  return tools.failed ? `${base} · ${tools.failed} failed` : base;
}
