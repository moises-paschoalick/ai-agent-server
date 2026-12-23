import type { ApiCall, ApiRun, ApiRunServerItem, ApiRunTimeline, PlaygroundMessage } from '../types';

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

/** "12 ms" under a second, else "2.5 s". */
export function duration(ms: number): string {
  if (ms < 1000) return `${Math.round(ms)} ms`;
  const s = ms / 1000;
  return `${s < 10 ? s.toFixed(1) : Math.round(s)} s`;
}

/** One row of the Calls waterfall: the columns, and the bar in percent of the axis. */
export interface WaterfallRow {
  side: 'program' | 'server';
  /** call, group (of reads), model, tool (run on the server) or client (a tool the program runs). */
  kind: 'call' | 'group' | 'model' | 'tool' | 'client';
  start: string;
  method: string;
  label: string;
  /** Shown after the label: the last status of a group, the kind of a tool. */
  note: string;
  status: string;
  failed: boolean;
  /** The duration column: "12 ms", "×7 · 3 s". */
  duration: string;
  left: number;
  width: number;
  /** Of a model call: the share of the bar until the first token, 0 to 1. */
  firstToken: number | null;
  /** A client tool whose result the program has not sent yet: the bar runs to now. */
  waiting: boolean;
  /** The numbers, for the bar's tooltip. */
  title: string;
}

export interface Waterfall {
  rows: WaterfallRow[];
  /** The calls came, but no model call or tool of the run was kept. */
  noServer: boolean;
}

const ms = (iso: string) => Date.parse(iso);

/** When a call or group ended: a group at its last read; plus the duration. */
function callEnd(call: ApiCall): number {
  return ms(call.last_at ?? call.at) + (call.latency_ms ?? 0);
}

function serverEnd(item: ApiRunServerItem, now: number | null, axisEnd: number): number {
  if (item.latency_ms != null) return ms(item.start) + item.latency_ms;
  return item.waiting ? Math.max(now ?? axisEnd, ms(item.start)) : ms(item.start);
}

/**
 * The Calls waterfall of an API run: the program's calls and what the server did, in one sequence by start, each with a
 * bar on one axis from the first start to the last end. {@code now}, while the run goes on, stretches the axis so a tool waiting for
 * the program grows.
 */
export function waterfall(timeline: ApiRunTimeline, now: number | null): Waterfall {
  const starts = [...timeline.calls.map((c) => ms(c.at)), ...timeline.server.map((s) => ms(s.start))];
  if (starts.length === 0) return { rows: [], noServer: false };
  const t0 = Math.min(...starts);
  let t1 = Math.max(...timeline.calls.map(callEnd), ...timeline.server.map((s) => serverEnd(s, null, t0)));
  if (now != null) t1 = Math.max(t1, now);
  const span = Math.max(t1 - t0, 1);
  const bar = (from: number, to: number) => ({ left: ((from - t0) / span) * 100, width: (Math.max(to - from, 0) / span) * 100 });

  const rows: WaterfallRow[] = timeline.calls.map((call) => {
    const line = callLine(call);
    const group = call.count > 1;
    const seconds = group && call.last_at ? Math.round((ms(call.last_at) - ms(call.at)) / 1000) : 0;
    const time = group ? `${call.count} reads over ${seconds} s` : call.latency_ms != null ? duration(call.latency_ms) : '';
    return {
      side: 'program', kind: group ? 'group' : 'call', start: call.at, method: line.method, label: line.route,
      note: call.run_status ? (group ? `last status ${call.run_status}` : `status ${call.run_status}`) : '',
      status: line.status, failed: line.failed,
      duration: group ? `×${call.count} · ${seconds} s` : call.latency_ms != null ? duration(call.latency_ms) : '',
      ...bar(ms(call.at), callEnd(call)), firstToken: null, waiting: false,
      title: [`${line.method} ${call.route}`, `status ${line.status}`, time, call.run_status ? `run ${call.run_status}` : ''].filter(Boolean).join('\n'),
    };
  });

  for (const item of timeline.server) {
    const from = ms(item.start);
    const to = serverEnd(item, now, t1);
    if (item.kind === 'model') {
      const total = item.latency_ms ?? 0;
      // Equal to the duration when no text was streamed (an answer that only asks for tools): no split then
      const ttft = item.ttft_ms != null && total > 0 && item.ttft_ms < total ? item.ttft_ms : null;
      const tokens = item.prompt_tokens != null ? `${item.prompt_tokens} in / ${item.completion_tokens ?? 0} out` : '';
      rows.push({
        side: 'server', kind: 'model', start: item.start, method: 'LLM', label: 'Model', note: item.outcome === 'tool_call' ? 'asked for tools' : item.outcome ?? '',
        status: '', failed: !!item.outcome && !['tool_call', 'message'].includes(item.outcome), duration: duration(total),
        ...bar(from, to), firstToken: ttft != null ? ttft / total : null, waiting: false,
        title: [item.model ?? 'Model', `total ${duration(total)}`, ttft != null ? `first token ${duration(ttft)}` : '',
          ttft != null ? `answer ${duration(total - ttft)}` : 'no text streamed', tokens].filter(Boolean).join('\n'),
      });
    } else {
      const client = item.tool_kind === 'client' || item.tool_kind === 'unknown';
      const waiting = !!item.waiting;
      const took = to - from;
      rows.push({
        side: 'server', kind: client ? 'client' : 'tool', start: item.start, method: 'TOOL', label: item.name ?? 'tool',
        note: client ? (waiting ? 'waiting for the program' : 'run by the program') : item.tool_kind ?? '',
        status: '', failed: false, duration: waiting ? `${duration(took)}…` : item.latency_ms != null ? duration(item.latency_ms) : '',
        ...bar(from, to), firstToken: null, waiting,
        title: [`${item.name} (${item.tool_kind})`, client ? (waiting ? `waiting for the result for ${duration(took)}` : `the program sent the result after ${duration(took)}`)
          : item.latency_ms != null ? `took ${duration(item.latency_ms)}` : ''].filter(Boolean).join('\n'),
      });
    }
  }
  // One sequence by start, the program's calls and the server's work interleaved (a stable sort keeps ties in place)
  rows.sort((a, b) => ms(a.start) - ms(b.start));
  return { rows, noServer: timeline.calls.length > 0 && timeline.server.length === 0 };
}
