import type { ApiCall, ApiRun, PlaygroundMessage } from '../types';

export interface LoadedPlayground<T extends PlaygroundMessage = PlaygroundMessage> {
  items: T[];
  hasMore: boolean;
}

interface Page<T> {
  data: T[];
  last_id?: string | null;
  has_more: boolean;
}

type WithCaller = { caller?: string | null; playground_key?: boolean };

/**
 * The first page read again, with the older messages loaded by "Load more" kept below it: a poll brings new messages
 * and new states without losing what was scrolled to.
 */
export function refreshPlayground<T extends PlaygroundMessage>(prev: LoadedPlayground<T>, page: Page<T>): LoadedPlayground<T> {
  if (!page.has_more || page.data.length === 0) return { items: page.data, hasMore: page.has_more };
  const fresh = new Set(page.data.map((m) => m.run_id));
  const oldest = page.data[page.data.length - 1].created_at;
  const older = prev.items.filter((m) => !fresh.has(m.run_id) && m.created_at <= oldest);
  return { items: [...page.data, ...older], hasMore: older.length ? prev.hasMore : page.has_more };
}

/** "Load more": the next page under what is there. */
export function appendPlayground<T extends PlaygroundMessage>(prev: LoadedPlayground<T>, page: Page<T>): LoadedPlayground<T> {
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

/** Which API the program called: "/chat" or "/v1". */
export function entryLabel(entry: ApiRun['entry']): string {
  return entry === 'chat' ? '/chat' : '/v1';
}

/** The key of a run in a few characters: "playground key", or the end of its hash ("…7d41c2"). */
export function callerLabel(run: WithCaller): string {
  if (run.playground_key) return 'playground key';
  return run.caller ? `…${run.caller.slice(-6)}` : 'no key';
}

export interface KnownCaller {
  caller: string;
  label: string;
}

/**
 * The keys to offer in the filter: those already offered, then the new ones of the loaded runs. Kept across filter
 * changes, since a list filtered by one key only brings that key.
 */
export function knownCallers(prev: KnownCaller[], runs: WithCaller[]): KnownCaller[] {
  const seen = new Set(prev.map((k) => k.caller));
  const added: KnownCaller[] = [];
  for (const run of runs) {
    if (run.caller && !seen.has(run.caller)) {
      seen.add(run.caller);
      added.push({ caller: run.caller, label: callerLabel(run) });
    }
  }
  return added.length ? [...prev, ...added] : prev;
}

/** The user messages before the input that the run also answered: "+2 messages", or null. */
export function earlierLabel(input: PlaygroundMessage['input']): string | null {
  const n = input?.earlier_messages ?? 0;
  return n > 0 ? `+${n} message${n > 1 ? 's' : ''}` : null;
}

/**
 * The texts of the user messages a run answered before its input, oldest first: from the messages older than the input
 * (newest first), those of the user up to the previous answer, at most {@code count}.
 */
export function earlierTexts(olderFirstNewest: { role: string; content: { type: string; text?: { value: string } }[] }[], count: number): string[] {
  const texts: string[] = [];
  for (const m of olderFirstNewest) {
    if (m.role !== 'user' || texts.length >= count) break;
    texts.push(m.content.map((c) => c.text?.value ?? '').filter(Boolean).join('\n'));
  }
  return texts.reverse();
}

/** The route without the thread part, which every call of the run shares: /v1/threads/{thread_id}/runs → …/runs. */
export function shortRoute(route: string): string {
  return route.replace(/^(\/v1)?\/threads\/\{thread_id\}(?=\/)/, '…');
}

export interface CallLine {
  method: string;
  route: string;
  status: string;
  /** 400 and above. */
  failed: boolean;
  /** "12 ms", or for a group "×14 · 7 s · last status requires_action". */
  detail: string;
}

/** What a row of the Calls section shows for one call or group. */
export function callLine(call: ApiCall): CallLine {
  const status = call.status == null ? '' : String(call.status);
  const parts: string[] = [];
  if (call.count > 1) {
    const seconds = call.last_at ? Math.round((Date.parse(call.last_at) - Date.parse(call.at)) / 1000) : 0;
    parts.push(`×${call.count}`, `${seconds} s`);
    if (call.run_status) parts.push(`last status ${call.run_status}`);
  } else {
    if (call.latency_ms != null) parts.push(`${call.latency_ms} ms`);
    if (call.run_status) parts.push(`status ${call.run_status}`);
  }
  return { method: call.method, route: shortRoute(call.route), status, failed: (call.status ?? 0) >= 400, detail: parts.join(' · ') };
}
