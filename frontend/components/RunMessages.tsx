import React, { useEffect, useRef, useState } from 'react';
import { ChevronDown, ChevronRight, ExternalLink, KeyRound, MessageSquare, Paperclip, Plug, Square, Wrench } from 'lucide-react';
import { ApiRun, ApiRunTimeline, AssistantSummary, PlaygroundMessage } from '../types';
import { ApiError, apiService } from '../services/api';
import {
  KnownCaller, LoadedPlayground, appendPlayground, attachments, callerLabel, earlierLabel, earlierTexts, entryLabel, knownCallers, refreshPlayground, toolsLabel, waterfall, type WaterfallRow,
} from '../services/playground';
import { incompleteLabel } from '../services/mappers';
import { useVisiblePolling } from '../hooks/useVisiblePolling';
import StatusBadge from './StatusBadge';
import RunLog from './RunLog';

const REFRESH_MS = 3000;

export type RunListKind = 'playground' | 'api';

/** Tailwind needs whole class names, so each list spells out its own. */
const LOOK = {
  playground: {
    title: 'Playground',
    subtitle: 'Each message sent in the chat is a run: the tools it called and how they went.',
    icon: <MessageSquare className="w-4 h-4 text-violet-300" />,
    iconBg: 'bg-violet-500/15',
    label: 'Playground input',
    labelText: 'text-violet-300/80',
    box: 'border-violet-500/40 bg-violet-500/10',
    extra: 'text-violet-200/80',
    open: 'bg-violet-500/[0.06]',
    focus: 'focus-visible:outline-violet-500 focus:ring-violet-500',
    action: 'hover:border-violet-500/50',
    waiting: 'Waiting for the tool result in the playground.',
    empty: 'No messages yet. Send one in the chat and it shows up here with its run.',
    aria: 'Playground messages',
  },
  api: {
    title: 'API',
    subtitle: 'The runs that programs created: POST /chat with a key of AGENT_API_KEYS, and every /v1 run.',
    icon: <Plug className="w-4 h-4 text-sky-300" />,
    iconBg: 'bg-sky-500/15',
    label: 'API input',
    labelText: 'text-sky-300/80',
    box: 'border-sky-500/40 bg-sky-500/10',
    extra: 'text-sky-200/80',
    open: 'bg-sky-500/[0.06]',
    focus: 'focus-visible:outline-sky-500 focus:ring-sky-500',
    action: 'hover:border-sky-500/50',
    waiting: 'Waiting for the program to send the tool result.',
    empty: 'No API calls yet. A program that calls POST /chat with a key of AGENT_API_KEYS, or creates a /v1 run, shows up here.',
    aria: 'API runs',
  },
} as const;

interface RunMessagesProps {
  kind: RunListKind;
  assistants: AssistantSummary[];
  onOpenThread: (threadId: string) => void;
}

type Item = PlaygroundMessage & Partial<Pick<ApiRun, 'entry' | 'caller' | 'playground_key'>>;

/** The user messages the run answered before its input, read when the row opens. */
const EarlierMessages: React.FC<{ threadId: string; messageId: string; count: number }> = ({ threadId, messageId, count }) => {
  const [texts, setTexts] = useState<string[] | null>(null);
  const [failed, setFailed] = useState(false);
  useEffect(() => {
    let live = true;
    apiService.listMessagesBefore(threadId, messageId)
      .then((page) => { if (live) setTexts(earlierTexts(page.data, count)); })
      .catch(() => { if (live) setFailed(true); });
    return () => { live = false; };
  }, [threadId, messageId, count]);
  if (failed) return <p className="text-xs text-gray-500">Could not read the earlier messages.</p>;
  if (!texts) return <p className="text-xs text-gray-500">Loading the earlier messages…</p>;
  return (
    <ol className="space-y-1 border-l border-[#3d3d3d] pl-2">
      {texts.map((text, i) => (
        <li key={i} className="text-sm text-gray-300 whitespace-pre-wrap break-words">{text || <span className="text-gray-500">(no text)</span>}</li>
      ))}
    </ol>
  );
};

const ACTIVE_RUN = ['queued', 'in_progress', 'requires_action', 'cancelling'];

/**
 * What the program did around the run and what the server did in it, as a waterfall on one axis: read every 3 s while
 * the run goes on; once it has ended, read now and again 12 s later, when the last group of polls has been written.
 */
const ApiCalls: React.FC<{ runId: string; runStatus: string }> = ({ runId, runStatus }) => {
  const [timeline, setTimeline] = useState<ApiRunTimeline | null>(null);
  const [failed, setFailed] = useState(false);
  const [now, setNow] = useState(() => Date.now());
  const active = ACTIVE_RUN.includes(runStatus);
  useEffect(() => {
    let live = true;
    const read = () => apiService.getApiRunTimeline(runId)
      .then((t) => { if (live) { setTimeline(t); setNow(Date.now()); setFailed(false); } })
      .catch(() => { if (live) setFailed(true); });
    read();
    const interval = active ? setInterval(read, 3000) : undefined;
    const later = active ? undefined : setTimeout(read, 12000);
    return () => { live = false; clearInterval(interval); clearTimeout(later); };
  }, [runId, active]);

  const chart = timeline ? waterfall(timeline, active ? now : null) : null;
  const grid = 'grid grid-cols-[5.5rem_2.75rem_minmax(0,17rem)_2.5rem_6.5rem_minmax(8rem,1fr)] items-center gap-x-2';
  const barLook: Record<WaterfallRow['kind'], string> = {
    call: 'bg-gray-400', group: 'bg-gray-500/70', model: 'bg-violet-400', tool: 'bg-amber-400',
    client: 'border border-dashed border-sky-400 bg-sky-400/15',
  };
  const row = (r: WaterfallRow, i: number) => (
    <li key={`${r.side}-${r.start}-${i}`} className={`${grid} text-xs py-px ${r.side === 'server' ? 'bg-white/[0.02]' : ''}`}>
      <span className="text-gray-500 tabular-nums">{new Date(r.start).toLocaleTimeString()}</span>
      <span className={`font-mono ${r.side === 'program' ? 'text-gray-300' : r.kind === 'model' ? 'text-[10px] text-violet-300' : 'text-[10px] text-amber-300'}`}>{r.method}</span>
      <span className="flex min-w-0 items-baseline gap-1.5" title={r.title}>
        <span className={`truncate ${r.side === 'program' ? 'font-mono text-gray-200' : 'text-gray-200'}`}>{r.label}</span>
        {r.note && <span className={`shrink-0 text-[11px] ${r.waiting ? 'text-sky-300' : 'text-gray-500'}`}>{r.note}</span>}
      </span>
      <span className={`tabular-nums text-right ${r.failed ? 'text-red-400' : 'text-gray-400'}`}>{r.status}</span>
      <span className="tabular-nums text-right text-gray-400">{r.duration}</span>
      <span className="relative h-3 rounded-sm bg-[#1a1a1a]" title={r.title}>
        <span className={`absolute inset-y-0.5 rounded-sm overflow-hidden ${r.failed ? 'bg-red-400' : barLook[r.kind]} ${r.waiting ? 'animate-pulse' : ''}`}
              style={{ left: `${r.left}%`, width: `${r.width}%`, minWidth: '2px' }}>
          {r.firstToken != null && <span className="absolute inset-y-0 left-0 bg-violet-200/70" style={{ width: `${r.firstToken * 100}%` }} />}
        </span>
      </span>
    </li>
  );
  const hasServer = chart?.rows.some((r) => r.side === 'server') ?? false;

  return (
    <div className="space-y-1">
      <div className="flex items-center gap-3">
        <p className="text-[11px] uppercase tracking-wider text-gray-500">Calls</p>
        {hasServer && (
          <span className="flex items-center gap-2 text-[10px] text-gray-500">
            <span className="inline-flex items-center gap-1"><span className="w-2.5 h-2 rounded-sm bg-violet-200/70" />first token</span>
            <span className="inline-flex items-center gap-1"><span className="w-2.5 h-2 rounded-sm bg-violet-400" />answer</span>
            <span className="inline-flex items-center gap-1"><span className="w-2.5 h-2 rounded-sm bg-amber-400" />tool</span>
            <span className="inline-flex items-center gap-1"><span className="w-2.5 h-2 rounded-sm border border-dashed border-sky-400" />program running a tool</span>
          </span>
        )}
      </div>
      {failed && !timeline && <p className="text-xs text-gray-500">Could not read the calls.</p>}
      {!failed && !timeline && <p className="text-xs text-gray-500">Loading the calls…</p>}
      {chart && chart.rows.length === 0 && (
        <p className="text-xs text-gray-500">No calls recorded: runs made before this version keep none.</p>
      )}
      {chart && chart.rows.length > 0 && <ol className="border-l border-[#3d3d3d] pl-2">{chart.rows.map(row)}</ol>}
      {chart?.noServer && <p className="text-xs text-gray-500">No server events kept for this run.</p>}
    </div>
  );
};

/**
 * The runs of the playground, or of the programs that call the API, newest first: the input, the run and its tools;
 * a click opens the run log.
 */
const RunMessages: React.FC<RunMessagesProps> = ({ kind, assistants, onOpenThread }) => {
  const look = LOOK[kind];
  const action = `inline-flex items-center gap-1 px-2 py-1 text-xs rounded border border-[#3d3d3d] text-gray-300 hover:text-white ${look.action}`;
  const empty: LoadedPlayground<Item> = { items: [], hasMore: false };
  const [filter, setFilter] = useState('');
  const [caller, setCaller] = useState('');
  const [callers, setCallers] = useState<KnownCaller[]>([]);
  const [list, setList] = useState<LoadedPlayground<Item>>(empty);
  const [error, setError] = useState<string | null>(null);
  const [openId, setOpenId] = useState<string | null>(null);
  const [loaded, setLoaded] = useState(false);
  // An answer requested before the filter changed is old news
  const version = useRef(0);

  const fetchPage = (before?: string): Promise<{ data: Item[]; has_more: boolean }> =>
    kind === 'api'
      ? apiService.listApiRuns(filter || undefined, caller || undefined, before)
      : apiService.listPlaygroundMessages(filter || undefined, before);

  const received = (data: Item[]) => {
    if (kind === 'api') setCallers((prev) => knownCallers(prev, data));
  };

  const refresh = async () => {
    const started = version.current;
    try {
      const page = await fetchPage();
      if (started !== version.current) return;
      setList((prev) => refreshPlayground(prev, page));
      received(page.data);
      setError(null);
      setLoaded(true);
    } catch (err) {
      if (started === version.current) setError(err instanceof Error ? err.message : `Failed to load the ${look.aria.toLowerCase()}.`);
    }
  };
  useVisiblePolling(refresh, REFRESH_MS, `${kind}|${filter}|${caller}`);

  const reset = () => {
    version.current++;
    setList(empty);
    setLoaded(false);
    setOpenId(null);
  };
  const changeFilter = (value: string) => {
    reset();
    setFilter(value);
  };
  const changeCaller = (value: string) => {
    reset();
    setCaller(value);
  };

  /** Runs asked to stop; the button stays off until the state changes. */
  const [stopping, setStopping] = useState<Set<string>>(new Set());
  const stop = async (m: Item) => {
    setStopping((prev) => new Set(prev).add(m.run_id));
    try {
      await apiService.cancelRun(m.thread_id, m.run_id);
    } catch (err) {
      // 400: it ended meanwhile, and the list says how
      if (!(err instanceof ApiError && err.status === 400)) {
        setError(err instanceof Error ? err.message : 'Failed to stop the run.');
        setStopping((prev) => new Set([...prev].filter((id) => id !== m.run_id)));
        return;
      }
    }
    refresh();
  };

  const loadMore = async () => {
    const last = list.items[list.items.length - 1];
    if (!last) return;
    try {
      const page = await fetchPage(last.run_id);
      setList((prev) => appendPlayground(prev, page));
      received(page.data);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to load older runs.');
    }
  };

  const assistantName = (id: string | null) => (id ? assistants.find((a) => a.id === id)?.name ?? id : 'No assistant');
  const select = `bg-[#1a1a1a] border border-[#3d3d3d] rounded-md px-2 py-1 text-sm text-gray-200 focus:outline-none focus:ring-1 ${look.focus}`;

  return (
    <>
      <header className="min-h-14 flex items-center gap-3 px-6 py-2 border-b border-[#2d2d2d] bg-[#111]">
        <span className={`grid place-items-center w-9 h-9 shrink-0 rounded-full ${look.iconBg}`}>{look.icon}</span>
        <div className="min-w-0 flex-1">
          <h2 className="text-sm font-semibold text-white">{look.title}</h2>
          <p className="text-xs text-gray-500 truncate">{look.subtitle}</p>
        </div>
        {kind === 'api' && (
          <label className="flex items-center gap-2 text-xs text-gray-400" title="The end of the hash of each key (SHA-256, first 12 characters)">
            Key
            <select value={caller} onChange={(e) => changeCaller(e.target.value)} className={select}>
              <option value="">All</option>
              {callers.map((k) => <option key={k.caller} value={k.caller}>{k.label}</option>)}
            </select>
          </label>
        )}
        <label className="flex items-center gap-2 text-xs text-gray-400">
          Assistant
          <select value={filter} onChange={(e) => changeFilter(e.target.value)} className={select}>
            <option value="">All</option>
            {assistants.map((a) => <option key={a.id} value={a.id}>{a.name ?? a.id}</option>)}
            <option value="none">No assistant</option>
          </select>
        </label>
      </header>
      <section aria-label={look.aria} className="flex-1 overflow-y-auto">
        {error && <p role="alert" className="px-6 py-3 text-xs text-red-400">{error}</p>}
        {loaded && list.items.length === 0 && <p className="p-6 text-sm text-gray-500">{look.empty}</p>}
        <ul className="divide-y divide-[#222]">
          {list.items.map((m) => {
            const open = m.run_id === openId;
            const extra = attachments(m.input);
            const earlier = earlierLabel(m.input);
            const failed = m.tools.failed > 0;
            return (
              <li key={m.run_id} className={open ? look.open : ''}>
                <div role="button" tabIndex={0} aria-expanded={open}
                     onClick={() => setOpenId(open ? null : m.run_id)}
                     onKeyDown={(e) => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); setOpenId(open ? null : m.run_id); } }}
                     title="Open the run log"
                     className={`flex gap-4 px-6 py-3 cursor-pointer hover:bg-[#151515] focus-visible:outline-2 ${look.focus}`}>
                  <span className="pt-1 text-gray-500">{open ? <ChevronDown className="w-4 h-4" /> : <ChevronRight className="w-4 h-4" />}</span>
                  <div className="flex-1 min-w-0 space-y-2">
                    <div className={`rounded-lg border px-3 py-2 ${look.box}`}>
                      <span className={`flex items-center gap-2 text-[10px] uppercase tracking-wide ${look.labelText}`}>
                        {look.label}
                        {m.entry && <span className="font-mono normal-case">{entryLabel(m.entry)}</span>}
                        {earlier && (
                          <span className="normal-case tracking-normal text-gray-400" title="The run also answered the user messages sent before this one">
                            {earlier}
                          </span>
                        )}
                      </span>
                      {open && earlier && m.input?.message_id && (
                        <div className="my-1">
                          <EarlierMessages threadId={m.thread_id} messageId={m.input.message_id} count={m.input.earlier_messages ?? 0} />
                        </div>
                      )}
                      <p className={`text-sm text-gray-100 whitespace-pre-wrap break-words ${open ? '' : 'line-clamp-2'}`}>
                        {m.input ? m.input.text || <span className="text-gray-500">(no text)</span> : <span className="text-gray-500">{m.entry ? '(no user message)' : '(conversation deleted)'}</span>}
                        {m.input?.input_truncated && <span className="text-gray-500"> …</span>}
                      </p>
                      {extra && <span className={`mt-1 inline-flex items-center gap-1 text-[11px] ${look.extra}`}><Paperclip className="w-3 h-3" />{extra}</span>}
                    </div>
                    {m.last_error ? (
                      <p className="text-xs text-red-300 break-words">{m.last_error.code}: {m.last_error.message}</p>
                    ) : m.status === 'requires_action' ? (
                      <p className="text-xs text-sky-300">{look.waiting}</p>
                    ) : m.answer ? (
                      <p className={`text-xs text-gray-400 break-words ${open ? '' : 'line-clamp-1'}`}>{m.answer}</p>
                    ) : null}
                    {incompleteLabel(m.incomplete_reason ?? undefined) && <p className="text-xs text-amber-400">{incompleteLabel(m.incomplete_reason ?? undefined)}</p>}
                  </div>
                  <div className="w-64 shrink-0 space-y-1.5 text-right">
                    <span className="block text-xs text-gray-300 truncate">{assistantName(m.assistant_id)}</span>
                    <span className="block text-[11px] text-gray-500">{new Date(m.created_at * 1000).toLocaleString()}</span>
                    {kind === 'api' && (
                      <span className="flex items-center justify-end gap-1 text-[11px] font-mono text-gray-400" title={m.caller ? `Key hash ${m.caller}` : undefined}>
                        <KeyRound className="w-3 h-3 text-gray-500" />{callerLabel(m)}
                      </span>
                    )}
                    <span className="flex items-center justify-end gap-1.5">
                      {m.model && <span className="text-[11px] font-mono text-gray-500 truncate max-w-[9rem]" title={m.model}>{m.model}</span>}
                      <StatusBadge status={m.status} />
                      {['queued', 'in_progress', 'requires_action'].includes(m.status) && (
                        // The row opens the log with a click, Enter or space: not from here
                        <span onClick={(e) => e.stopPropagation()} onKeyDown={(e) => e.stopPropagation()}>
                          <button className={`${action} disabled:opacity-60`} disabled={stopping.has(m.run_id)} onClick={() => stop(m)}>
                            <Square className="w-3 h-3 fill-current text-red-400" />{stopping.has(m.run_id) ? 'Stopping…' : 'Stop'}
                          </button>
                        </span>
                      )}
                    </span>
                    <span className="flex flex-wrap justify-end gap-1">
                      {m.tools.names.map((name) => (
                        <span key={name} className="inline-flex items-center gap-1 px-1.5 py-0.5 rounded bg-[#1f1f1f] border border-[#333] text-[11px] font-mono text-gray-300">
                          <Wrench className="w-3 h-3 text-gray-500" />{name}
                        </span>
                      ))}
                      <span className={`px-1.5 py-0.5 rounded border text-[11px] ${failed ? 'bg-red-500/15 border-red-500/40 text-red-300' : 'border-transparent text-gray-500'}`}>
                        {toolsLabel(m.tools)}
                      </span>
                    </span>
                  </div>
                </div>
                {open && (
                  <div className="pl-14 pr-6 pb-4 space-y-2">
                    <div className="flex justify-end">
                      <button className={action} onClick={() => onOpenThread(m.thread_id)} title="Open the conversation in the chat">
                        <ExternalLink className="w-3.5 h-3.5" />Thread
                      </button>
                    </div>
                    {kind === 'api' && <ApiCalls runId={m.run_id} runStatus={m.status} />}
                    <RunLog threadId={m.thread_id} runId={m.run_id} runStatus={m.status} />
                  </div>
                )}
              </li>
            );
          })}
        </ul>
        {list.hasMore && <button onClick={loadMore} className={`${action} m-4`}>Load older runs</button>}
      </section>
    </>
  );
};

export default RunMessages;
