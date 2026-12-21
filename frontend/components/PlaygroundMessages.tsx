import React, { useRef, useState } from 'react';
import { ChevronDown, ChevronRight, ExternalLink, MessageSquare, Paperclip, Square, Wrench } from 'lucide-react';
import { AssistantSummary, PlaygroundMessage } from '../types';
import { ApiError, apiService } from '../services/api';
import { LoadedPlayground, appendPlayground, attachments, refreshPlayground, toolsLabel } from '../services/playground';
import { incompleteLabel } from '../services/mappers';
import { useVisiblePolling } from '../hooks/useVisiblePolling';
import StatusBadge from './StatusBadge';
import RunLog from './RunLog';

const REFRESH_MS = 3000;
const EMPTY: LoadedPlayground = { items: [], hasMore: false };
const action = 'inline-flex items-center gap-1 px-2 py-1 text-xs rounded border border-[#3d3d3d] text-gray-300 hover:text-white hover:border-violet-500/50';

interface PlaygroundMessagesProps {
  assistants: AssistantSummary[];
  onOpenThread: (threadId: string) => void;
}

/** What was sent from the playground, newest first: the input, the run and its tools; a click opens the run log. */
const PlaygroundMessages: React.FC<PlaygroundMessagesProps> = ({ assistants, onOpenThread }) => {
  const [filter, setFilter] = useState('');
  const [list, setList] = useState<LoadedPlayground>(EMPTY);
  const [error, setError] = useState<string | null>(null);
  const [openId, setOpenId] = useState<string | null>(null);
  const [loaded, setLoaded] = useState(false);
  // An answer requested before the filter changed is old news
  const version = useRef(0);

  const refresh = async () => {
    const started = version.current;
    try {
      const page = await apiService.listPlaygroundMessages(filter || undefined);
      if (started !== version.current) return;
      setList((prev) => refreshPlayground(prev, page));
      setError(null);
      setLoaded(true);
    } catch (err) {
      if (started === version.current) setError(err instanceof Error ? err.message : 'Failed to load the playground messages.');
    }
  };
  useVisiblePolling(refresh, REFRESH_MS, filter);

  const changeFilter = (value: string) => {
    version.current++;
    setFilter(value);
    setList(EMPTY);
    setLoaded(false);
    setOpenId(null);
  };

  /** Runs asked to stop; the button stays off until the state changes. */
  const [stopping, setStopping] = useState<Set<string>>(new Set());
  const stop = async (m: PlaygroundMessage) => {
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
      const page = await apiService.listPlaygroundMessages(filter || undefined, last.run_id);
      setList((prev) => appendPlayground(prev, page));
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to load older messages.');
    }
  };

  const assistantName = (id: string | null) => (id ? assistants.find((a) => a.id === id)?.name ?? id : 'No assistant');

  return (
    <>
      <header className="min-h-14 flex items-center gap-3 px-6 py-2 border-b border-[#2d2d2d] bg-[#111]">
        <span className="grid place-items-center w-9 h-9 shrink-0 rounded-full bg-violet-500/15"><MessageSquare className="w-4 h-4 text-violet-300" /></span>
        <div className="min-w-0 flex-1">
          <h2 className="text-sm font-semibold text-white">Playground</h2>
          <p className="text-xs text-gray-500 truncate">Each message sent in the chat is a run: the tools it called and how they went.</p>
        </div>
        <label className="flex items-center gap-2 text-xs text-gray-400">
          Assistant
          <select value={filter} onChange={(e) => changeFilter(e.target.value)}
                  className="bg-[#1a1a1a] border border-[#3d3d3d] rounded-md px-2 py-1 text-sm text-gray-200 focus:outline-none focus:ring-1 focus:ring-violet-500">
            <option value="">All</option>
            {assistants.map((a) => <option key={a.id} value={a.id}>{a.name ?? a.id}</option>)}
            <option value="none">No assistant</option>
          </select>
        </label>
      </header>
      <section aria-label="Playground messages" className="flex-1 overflow-y-auto">
        {error && <p role="alert" className="px-6 py-3 text-xs text-red-400">{error}</p>}
        {loaded && list.items.length === 0 && (
          <p className="p-6 text-sm text-gray-500">No messages yet. Send one in the chat and it shows up here with its run.</p>
        )}
        <ul className="divide-y divide-[#222]">
          {list.items.map((m) => {
            const open = m.run_id === openId;
            const extra = attachments(m.input);
            const failed = m.tools.failed > 0;
            return (
              <li key={m.run_id} className={open ? 'bg-violet-500/[0.06]' : ''}>
                <div role="button" tabIndex={0} aria-expanded={open}
                     onClick={() => setOpenId(open ? null : m.run_id)}
                     onKeyDown={(e) => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); setOpenId(open ? null : m.run_id); } }}
                     title="Open the run log"
                     className="flex gap-4 px-6 py-3 cursor-pointer hover:bg-[#151515] focus-visible:outline-2 focus-visible:outline-violet-500">
                  <span className="pt-1 text-gray-500">{open ? <ChevronDown className="w-4 h-4" /> : <ChevronRight className="w-4 h-4" />}</span>
                  <div className="flex-1 min-w-0 space-y-2">
                    <div className="rounded-lg border border-violet-500/40 bg-violet-500/10 px-3 py-2">
                      <span className="block text-[10px] uppercase tracking-wide text-violet-300/80">Playground input</span>
                      <p className={`text-sm text-gray-100 whitespace-pre-wrap break-words ${open ? '' : 'line-clamp-2'}`}>
                        {m.input ? m.input.text || <span className="text-gray-500">(no text)</span> : <span className="text-gray-500">(conversation deleted)</span>}
                        {m.input?.input_truncated && <span className="text-gray-500"> …</span>}
                      </p>
                      {extra && <span className="mt-1 inline-flex items-center gap-1 text-[11px] text-violet-200/80"><Paperclip className="w-3 h-3" />{extra}</span>}
                    </div>
                    {m.last_error ? (
                      <p className="text-xs text-red-300 break-words">{m.last_error.code}: {m.last_error.message}</p>
                    ) : m.status === 'requires_action' ? (
                      <p className="text-xs text-sky-300">Waiting for the tool result in the playground.</p>
                    ) : m.answer ? (
                      <p className={`text-xs text-gray-400 break-words ${open ? '' : 'line-clamp-1'}`}>{m.answer}</p>
                    ) : null}
                    {incompleteLabel(m.incomplete_reason ?? undefined) && <p className="text-xs text-amber-400">{incompleteLabel(m.incomplete_reason ?? undefined)}</p>}
                  </div>
                  <div className="w-64 shrink-0 space-y-1.5 text-right">
                    <span className="block text-xs text-gray-300 truncate">{assistantName(m.assistant_id)}</span>
                    <span className="block text-[11px] text-gray-500">{new Date(m.created_at * 1000).toLocaleString()}</span>
                    <span className="flex items-center justify-end gap-1.5">
                      {m.model && <span className="text-[11px] font-mono text-gray-500 truncate max-w-[9rem]" title={m.model}>{m.model}</span>}
                      <StatusBadge status={m.status} />
                      {['in_progress', 'requires_action'].includes(m.status) && (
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
                    <RunLog threadId={m.thread_id} runId={m.run_id} runStatus={m.status} />
                  </div>
                )}
              </li>
            );
          })}
        </ul>
        {list.hasMore && <button onClick={loadMore} className={`${action} m-4`}>Load older messages</button>}
      </section>
    </>
  );
};

export default PlaygroundMessages;
