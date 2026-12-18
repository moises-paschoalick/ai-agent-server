import React, { useEffect, useRef, useState } from 'react';
import { ArrowLeft, ExternalLink, Globe, Pencil, Plus, Power, Send, Trash2 } from 'lucide-react';
import { AssistantSummary, Channel, ChannelMessage, ModelInfo } from '../types';
import { ApiError, apiService } from '../services/api';
import { LoadedMessages, channelHandle, refreshMessages, webChatUrl } from '../services/flow';
import { useVisiblePolling } from '../hooks/useVisiblePolling';
import ChannelEditor, { ChannelSection } from './ChannelEditor';
import ChannelFlow from './ChannelFlow';
import ChannelMessages from './ChannelMessages';
import StatusBadge from './StatusBadge';
import FlowEditor from './flows/FlowEditor';
import { useAssistantFlows } from '../hooks/useAssistantFlows';

interface ChannelsViewProps {
  assistants: AssistantSummary[];
  models: ModelInfo[];
  /** Reads the assistants again: one may have been created in another tab or by the API. */
  onReloadAssistants: () => void;
  onBack: () => void;
  onOpenThread: (threadId: string) => void;
  onError: (message: string) => void;
}

const REFRESH_MS = 3000;
const EMPTY: LoadedMessages = { items: [], hasMore: false };
const button = 'inline-flex items-center gap-1.5 px-3 py-1.5 text-sm rounded-md border border-[#3d3d3d] text-gray-300 hover:text-white hover:border-emerald-500/50 transition disabled:opacity-50';

const primary = 'inline-flex items-center gap-1.5 px-3 py-1.5 text-sm font-medium rounded-md border border-emerald-500 bg-emerald-600 text-white hover:bg-emerald-500 transition disabled:opacity-50';

const textOf = (err: unknown, fallback: string) => (err instanceof Error && err.message ? err.message : fallback);

/** Telegram channels: the list, and for the selected one its flow and the messages received. */
const ChannelsView: React.FC<ChannelsViewProps> = ({ assistants, models, onReloadAssistants, onBack, onOpenThread, onError }) => {
  const [channels, setChannels] = useState<Channel[] | null>(null);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [messages, setMessages] = useState<LoadedMessages>(EMPTY);
  const [messageId, setMessageId] = useState<string | null>(null);
  const [editor, setEditor] = useState<{ section: ChannelSection; channel: Channel | null } | null>(null);
  const [isBusy, setIsBusy] = useState(false);
  /** The flow open in the editor: an id, or 'new'. */
  const [openFlow, setOpenFlow] = useState<string | null>(null);
  // An answer that was requested before the last change or selection is old news
  const version = useRef(0);

  const channel = channels?.find((c) => c.id === selectedId) ?? channels?.[0] ?? null;
  const message = messages.items.find((m) => m.id === messageId) ?? null;
  const flows = useAssistantFlows(channel?.assistant_id ?? null);
  const assistantName = (c: Channel) => {
    const a = assistants.find((x) => x.id === c.assistant_id);
    return a ? a.name ?? '(unnamed)' : null;
  };

  const refresh = async () => {
    const started = version.current;
    try {
      const list = await apiService.listChannels();
      const current = list.find((c) => c.id === channel?.id) ?? list[0];
      const page = current ? await apiService.listChannelMessages(current.id) : null;
      if (started !== version.current) return;
      setChannels(list);
      setLoadError(null);
      setMessages((prev) => (page ? refreshMessages(current!.id === channel?.id ? prev : EMPTY, page) : EMPTY));
    } catch (err) {
      if (started === version.current) setLoadError(textOf(err, 'Failed to load the channels.'));
    }
  };
  useVisiblePolling(refresh, REFRESH_MS, selectedId);

  // When the screen opens and whenever a form with the list of assistants opens
  useEffect(() => {
    onReloadAssistants();
  }, [editor !== null]);

  const select = (id: string) => {
    version.current++;
    setSelectedId(id);
    setMessages(EMPTY);
    setMessageId(null);
  };

  const replaceChannel = (saved: Channel) => {
    version.current++;
    setChannels((prev) => (prev?.some((c) => c.id === saved.id) ? prev.map((c) => (c.id === saved.id ? saved : c)) : [...(prev ?? []), saved]));
  };

  const toggle = async (target: Channel) => {
    setIsBusy(true);
    try {
      if (target.active) {
        replaceChannel(await apiService.deactivateChannel(target.id));
        return;
      }
      try {
        replaceChannel(await apiService.activateChannel(target.id));
      } catch (err) {
        if (!(err instanceof ApiError) || err.status !== 409 || !err.message.includes('replace_webhook')) throw err;
        if (window.confirm(`Another integration receives the messages of @${target.bot?.username}. Activate this channel and stop that integration from receiving them?`)) {
          replaceChannel(await apiService.activateChannel(target.id, true));
        }
      }
    } catch (err) {
      onError(textOf(err, 'Failed to change the channel.'));
    } finally {
      setIsBusy(false);
    }
  };

  const remove = async (target: Channel) => {
    if (!window.confirm(`Delete channel "${target.name}"? Its contacts and messages are deleted; the threads are kept.`)) return;
    try {
      await apiService.deleteChannel(target.id);
      version.current++;
      setChannels((prev) => prev?.filter((c) => c.id !== target.id) ?? null);
      setSelectedId(null);
      setMessages(EMPTY);
      setMessageId(null);
    } catch (err) {
      onError(textOf(err, 'Failed to delete the channel.'));
    }
  };

  const loadMore = async () => {
    const last = messages.items[messages.items.length - 1];
    if (!channel || !last) return;
    const started = version.current;
    try {
      const page = await apiService.listChannelMessages(channel.id, last.id);
      if (started !== version.current) return;
      setMessages((prev) => ({
        items: [...prev.items, ...page.data.filter((m) => !prev.items.some((p) => p.id === m.id))],
        hasMore: page.has_more,
      }));
    } catch (err) {
      onError(textOf(err, 'Failed to load older messages.'));
    }
  };

  const change = async (call: () => Promise<ChannelMessage>, fallback: string) => {
    try {
      const changed = await call();
      version.current++;
      setMessages((prev) => ({ ...prev, items: prev.items.map((m) => (m.id === changed.id ? changed : m)) }));
    } catch (err) {
      onError(textOf(err, fallback));
      refresh();
    }
  };

  const sendToolOutputs = async (m: ChannelMessage, outputs: { tool_call_id: string; output: string }[]) => {
    try {
      await apiService.submitToolOutputs(m.thread_id!, m.run.id!, outputs);
    } catch (err) {
      onError(textOf(err, 'Failed to send the results.'));
    }
    await refresh();
  };

  if (openFlow && channel) {
    return (
      <FlowEditor
        key={openFlow}
        flowId={openFlow === 'new' ? null : openFlow}
        channel={channel}
        assistantName={assistantName(channel)}
        onBack={() => {
          setOpenFlow(null);
          flows.reload();
          setEditor({ section: 'run', channel });
        }}
        onChanged={flows.reload}
        onOpenThread={onOpenThread}
      />
    );
  }

  return (
    <div className="flex-1 flex min-w-0 text-gray-200">
      <aside className="w-72 shrink-0 flex flex-col bg-[#171717] border-r border-[#2d2d2d]">
        <div className="h-14 flex items-center justify-between px-4 border-b border-[#2d2d2d]">
          <button onClick={onBack} className="inline-flex items-center gap-2 text-sm text-gray-400 hover:text-white">
            <ArrowLeft className="w-4 h-4" />Chat
          </button>
          <h1 className="text-sm font-semibold text-white">Channels</h1>
          <span className="w-12" />
        </div>
        <div className="p-3 pb-1">
          <button onClick={() => setEditor({ section: 'all', channel: null })} className={`${primary} w-full justify-center`}>
            <Plus className="w-4 h-4" />New channel
          </button>
        </div>
        {loadError && <p role="alert" className="p-4 text-xs text-red-400">{loadError}</p>}
        <nav aria-label="Channels" className="flex-1 overflow-y-auto p-2 space-y-1">
          {channels?.map((c) => (
            <button
              key={c.id}
              onClick={() => select(c.id)}
              aria-current={c.id === channel?.id}
              className={`w-full text-left p-3 rounded-lg border transition ${c.id === channel?.id ? 'bg-emerald-500/10 border-emerald-500/40' : 'border-transparent hover:bg-[#212121]'}`}
            >
              <span className="flex items-center justify-between gap-2">
                <span className="text-sm font-medium truncate">{c.name}</span>
                <StatusBadge status={c.connection.status} />
              </span>
              <span className="block text-xs text-gray-500 truncate mt-1">
                {channelHandle(c)} · {assistants.find((a) => a.id === c.assistant_id)?.name ?? c.assistant_id}
              </span>
            </button>
          ))}
        </nav>
      </aside>

      <main className="flex-1 min-w-0 flex flex-col bg-[#0b0b0b]">
        {channel ? (
          <>
            <header className="min-h-14 flex items-center gap-3 px-6 py-2 border-b border-[#2d2d2d] bg-[#111]">
              <span className="grid place-items-center w-9 h-9 shrink-0 rounded-full bg-sky-500/15">
                {channel.type === 'web' ? <Globe className="w-4 h-4 text-sky-400" /> : <Send className="w-4 h-4 text-sky-400" />}
              </span>
              <div className="min-w-0">
                <h2 className="text-sm font-semibold text-white truncate">{channel.name}</h2>
                {channel.type === 'web' ? (
                  <a href={webChatUrl(channel, window.location.origin)} target="_blank" rel="noreferrer" title="Open the public chat page" className="inline-flex items-center gap-1 text-xs text-sky-400 hover:underline truncate">
                    Open chat page<ExternalLink className="w-3 h-3" />
                  </a>
                ) : (
                  <a href={`https://t.me/${channel.bot?.username}`} target="_blank" rel="noreferrer" title="Open the bot on Telegram" className="block text-xs text-sky-400 hover:underline truncate">
                    @{channel.bot?.username}
                  </a>
                )}
              </div>
              <StatusBadge status={channel.connection.status} />
              <span className="flex-1 min-w-0 text-xs text-red-300 truncate" title={channel.connection.error ?? undefined}>{channel.connection.error}</span>
              <button className={channel.active ? button : primary} onClick={() => toggle(channel)} disabled={isBusy}>
                <Power className="w-4 h-4" />{channel.active ? 'Deactivate' : 'Activate'}
              </button>
              {channel.active && channel.connection.status === 'error' && (
                <button className={button} onClick={() => toggle({ ...channel, active: false })} disabled={isBusy}>Reconnect</button>
              )}
              <button className={button} onClick={() => setEditor({ section: 'all', channel })} title="Edit channel" aria-label="Edit channel"><Pencil className="w-4 h-4" /></button>
              <button className={button} onClick={() => remove(channel)} title="Delete channel" aria-label="Delete channel"><Trash2 className="w-4 h-4" /></button>
            </header>
            <section aria-label="Flow" className="h-72 shrink-0 border-b border-[#2d2d2d]">
              <ChannelFlow
                key={channel.id}
                channel={channel}
                assistantName={assistantName(channel)}
                message={message}
                flowCount={flows.enabled ? flows.count : null}
                onConfigure={(section) => setEditor({ section, channel })}
              />
            </section>
            <section aria-label="Messages" className="flex-1 overflow-y-auto">
              <ChannelMessages
                messages={messages.items}
                hasMore={messages.hasMore}
                selectedId={messageId}
                onSelect={setMessageId}
                onLoadMore={loadMore}
                onCancel={(m) => change(() => apiService.cancelChannelMessage(channel.id, m.id), 'Failed to cancel the message.')}
                onRetry={(m) => change(() => apiService.retryChannelMessage(channel.id, m.id), 'Failed to try again.')}
                onToolOutputs={sendToolOutputs}
                onOpenThread={onOpenThread}
              />
            </section>
          </>
        ) : (
          channels && (
            <div className="m-auto max-w-md text-center p-6">
              <span className="grid place-items-center w-14 h-14 mx-auto mb-4 rounded-full bg-sky-500/15"><Send className="w-6 h-6 text-sky-400" /></span>
              <h2 className="text-lg font-semibold text-white">Answer on Telegram or on your site</h2>
              <p className="mt-2 text-sm text-gray-400">
                A channel connects a Telegram bot, or a web chat embedded in your site, to one of your assistants. Each person gets their own
                conversation, and you follow every message here: received, run and answered.
              </p>
              <button className={`${primary} mt-5`} onClick={() => setEditor({ section: 'all', channel: null })}><Plus className="w-4 h-4" />New channel</button>
            </div>
          )
        )}
      </main>

      <ChannelEditor
        section={editor?.section ?? null}
        channel={editor?.channel ?? null}
        assistants={assistants}
        models={models}
        onClose={() => setEditor(null)}
        onOpenThread={onOpenThread}
        flows={flows}
        onOpenFlow={(id) => {
          setEditor(null);
          setOpenFlow(id ?? 'new');
        }}
        onSaved={(saved) => {
          setEditor(null);
          replaceChannel(saved);
          flows.reload();
          if (saved.id !== channel?.id) select(saved.id);
        }}
      />
    </div>
  );
};

export default ChannelsView;
