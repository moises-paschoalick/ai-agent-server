import React, { useState } from 'react';
import { ExternalLink, FileText, Image, Mic, RotateCcw, Square } from 'lucide-react';
import { ChannelMessage, ChannelType } from '../types';
import { Step, mediaLabel, stepsOf } from '../services/flow';
import { mediaSrc } from '../services/mappers';
import AudioPlayer from './AudioPlayer';
import RunLog from './RunLog';
import StatusBadge from './StatusBadge';

interface ChannelMessagesProps {
  type: ChannelType;
  messages: ChannelMessage[];
  hasMore: boolean;
  selectedId: string | null;
  onSelect: (id: string | null) => void;
  onLoadMore: () => void;
  /** Ends when the server has answered, well or not. */
  onCancel: (message: ChannelMessage) => Promise<void>;
  onRetry: (message: ChannelMessage) => void;
  onToolOutputs: (message: ChannelMessage, outputs: { tool_call_id: string; output: string }[]) => Promise<void>;
  onOpenThread: (threadId: string) => void;
}

const ICONS = { audio: Mic, image: Image, document: FileText };

const KeptFile: React.FC<{ media: NonNullable<ChannelMessage['media']> }> = ({ media }) => {
  const src = mediaSrc(media.url!);
  if (media.type === 'audio') return <AudioPlayer src={src} />;
  return (
    <a href={src} target="_blank" rel="noreferrer" className="inline-flex items-center gap-1 text-xs text-blue-300 hover:text-white">
      {media.type === 'image' ? <img src={src} alt="Received" className="max-h-40 rounded border border-[#2d2d2d]" /> : <>Open {media.name ?? 'the PDF'}<ExternalLink className="w-3 h-3" /></>}
    </a>
  );
};

const STEPS: Step[] = ['message', 'run', 'output'];
const action = 'inline-flex items-center gap-1 px-2 py-1 text-xs rounded border border-[#3d3d3d] text-gray-300 hover:text-white hover:border-emerald-500/50 transition';

/** Results of the client tools a run is waiting for, typed by hand and sent together. */
const ToolOutputs: React.FC<{ message: ChannelMessage; onSubmit: ChannelMessagesProps['onToolOutputs'] }> = ({ message, onSubmit }) => {
  const [outputs, setOutputs] = useState<Record<string, string>>({});
  const [isSending, setIsSending] = useState(false);

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    setIsSending(true);
    await onSubmit(message, message.run.tool_calls.map((c) => ({ tool_call_id: c.id, output: outputs[c.id] ?? '' })));
    setIsSending(false);
  };

  return (
    <form onSubmit={submit} className="space-y-2 p-3 bg-[#161616] border border-[#2d2d2d] rounded-md">
      <p className="text-xs text-gray-400">The assistant is waiting for these tools. Without a result, it goes on without them after a short wait:</p>
      {message.run.tool_calls.map((call) => (
        <label key={call.id} className="block">
          <span className="block text-xs font-mono text-emerald-400">{call.name}</span>
          <span className="block text-xs font-mono text-gray-500 break-all mb-1">{call.arguments}</span>
          <input
            value={outputs[call.id] ?? ''}
            onChange={(e) => setOutputs((prev) => ({ ...prev, [call.id]: e.target.value }))}
            placeholder="Result"
            className="w-full bg-[#212121] border border-[#2d2d2d] rounded px-2 py-1 text-sm outline-none focus:ring-1 focus:ring-emerald-500"
          />
        </label>
      ))}
      <button type="submit" disabled={isSending} className={action}>Send results</button>
    </form>
  );
};

const ChannelMessages: React.FC<ChannelMessagesProps> = ({
  type, messages, hasMore, selectedId, onSelect, onLoadMore, onCancel, onRetry, onToolOutputs, onOpenThread,
}) => {
  const [stopping, setStopping] = useState<string | null>(null);
  const stop = async (m: ChannelMessage) => {
    setStopping(m.id);
    await onCancel(m);
    setStopping(null);
  };

  if (messages.length === 0) {
    return <p className="p-6 text-sm text-gray-500">No messages yet. Activate the channel and write to {type === 'web' ? 'it on its chat page' : type === 'whatsapp' ? 'the number on WhatsApp' : 'the bot on Telegram'}.</p>;
  }
  return (
    <div>
      <table className="w-full text-sm">
        <thead className="sticky top-0 z-10 bg-[#111] text-left text-xs text-gray-500">
          <tr className="whitespace-nowrap">
            <th className="font-medium px-4 py-2">Contact</th>
            <th className="font-medium px-4 py-2">Text</th>
            <th className="font-medium px-4 py-2">1. Message</th>
            <th className="font-medium px-4 py-2">2. Run</th>
            <th className="font-medium px-4 py-2">3. Output</th>
            <th className="px-4 py-2"><span className="sr-only">Actions</span></th>
          </tr>
        </thead>
        <tbody>
          {messages.map((m) => {
            const steps = stepsOf(m);
            const selected = m.id === selectedId;
            const errors = STEPS.filter((s) => steps[s].error);
            const media = mediaLabel(m);
            const Icon = m.media ? ICONS[m.media.type] : null;
            const details = errors.length > 0 || !!m.audio?.error || (!!media && !!m.text) || !!m.media?.url;
            const waiting = m.run.status === 'requires_action';
            const hasLog = !!m.thread_id && !!m.run.id;
            return (
              <React.Fragment key={m.id}>
                <tr
                  onClick={() => onSelect(selected ? null : m.id)}
                  className={`border-t border-[#222] cursor-pointer ${selected ? 'bg-emerald-500/10' : 'hover:bg-[#181818]'}`}
                >
                  <td className="px-4 py-2 whitespace-nowrap">
                    <button aria-pressed={selected} title="Show in the flow and open the run log" className="text-left text-gray-200 focus-visible:outline-2 focus-visible:outline-emerald-500">
                      {m.contact.name || m.contact.id}
                      <span className="block text-[11px] text-gray-500">{new Date(m.created_at * 1000).toLocaleString()}</span>
                    </button>
                  </td>
                  <td className="px-4 py-2 w-full max-w-0">
                    <span className="flex items-center gap-2">
                      {media && (
                        <span className="inline-flex shrink-0 items-center gap-1 px-1.5 py-0.5 rounded bg-violet-500/15 text-[11px] text-violet-300">
                          {Icon && <Icon className="w-3 h-3" aria-hidden />}{media}
                        </span>
                      )}
                      <span className="truncate text-gray-300" title={m.text}>{m.text}</span>
                    </span>
                    {!selected && steps.output.error && <span className="block truncate text-xs text-red-300" title={steps.output.error}>{steps.output.error}</span>}
                  </td>
                  {STEPS.map((s) => (
                    <td key={s} className="px-4 py-2" title={steps[s].error ?? undefined}>
                      <StatusBadge status={steps[s].status} />
                      {s === 'output' && m.audio && (
                        <span title={m.audio.error ?? undefined} className={`block mt-0.5 text-[11px] whitespace-nowrap ${m.audio.error ? 'text-amber-400' : 'text-gray-500'}`}>
                          audio {m.audio.status}
                        </span>
                      )}
                    </td>
                  ))}
                  <td className="px-4 py-2" onClick={(e) => e.stopPropagation()}>
                    <div className="flex justify-end gap-1.5">
                      {(m.can_cancel || m.run.status === 'cancelling') && (
                        <button className={`${action} disabled:opacity-60 whitespace-nowrap`} disabled={!m.can_cancel || stopping === m.id} onClick={() => stop(m)}>
                          <Square className="w-3 h-3 fill-current text-red-400" />{!m.can_cancel || stopping === m.id ? 'Stopping…' : 'Stop'}
                        </button>
                      )}
                      {m.can_retry && <button className={action} onClick={() => onRetry(m)}><RotateCcw className="w-3.5 h-3.5" />Retry</button>}
                      {m.thread_id && (
                        <button className={action} onClick={() => onOpenThread(m.thread_id!)} title="Open the conversation in the chat">
                          <ExternalLink className="w-3.5 h-3.5" />Thread
                        </button>
                      )}
                    </div>
                  </td>
                </tr>
                {(waiting || (selected && (details || hasLog))) && (
                  <tr className={selected ? 'bg-emerald-500/10' : ''}>
                    <td colSpan={6} className="px-4 pb-3 space-y-2">
                      {selected && m.media?.url && <KeptFile media={m.media} />}
                      {selected && media && m.text && <p className="text-sm text-gray-300 whitespace-pre-wrap break-words max-h-72 overflow-y-auto">{m.text}</p>}
                      {selected && m.audio?.error && <p className="text-xs text-amber-300 break-words">audio: {m.audio.error}</p>}
                      {selected && errors.map((s) => <p key={s} className="text-xs text-red-300 break-words">{s}: {steps[s].error}</p>)}
                      {waiting && <ToolOutputs key={m.run.tool_calls.map((c) => c.id).join()} message={m} onSubmit={onToolOutputs} />}
                      {selected && hasLog && <RunLog threadId={m.thread_id!} runId={m.run.id!} runStatus={m.run.status} />}
                    </td>
                  </tr>
                )}
              </React.Fragment>
            );
          })}
        </tbody>
      </table>
      {hasMore && <button onClick={onLoadMore} className={`${action} m-4`}>Load older messages</button>}
    </div>
  );
};

export default ChannelMessages;
