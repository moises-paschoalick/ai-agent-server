import React, { useEffect, useMemo, useRef, useState } from 'react';
import { useConfirm } from './ConfirmDialog';
import { ArrowLeft, ExternalLink, Globe, MessageCircle, MessageSquare, Pencil, Plug, Plus, Power, Send, Trash2 } from 'lucide-react';
import { AssistantSummary, Channel, ChannelMessage, ModelInfo } from '../types';
import { ApiError, apiService } from '../services/api';
import { LoadedMessages, channelHandle, refreshMessages, webChatUrl } from '../services/flow';
import { useVisiblePolling } from '../hooks/useVisiblePolling';
import ChannelEditor, { ChannelSection } from './ChannelEditor';
import ChannelFlow from './ChannelFlow';
import ChannelMessages from './ChannelMessages';
import RunMessages, { RunListKind } from './RunMessages';
import StatusBadge from './StatusBadge';
import WhatsAppWebhook from './WhatsAppWebhook';
import RunWorkspace from './RunWorkspace';
import { flowState } from '../services/flows';
import { useAssistantFlows } from '../hooks/useAssistantFlows';

interface ChannelsViewProps {
  assistants: AssistantSummary[];
  models: ModelInfo[];
  /** Reads the assistants again: one may have been created in another tab or by the API. */
  onReloadAssistants: () => void;
  onBack: () => void;
  onOpenThread: (threadId: string) => void;
  onError: (message: string) => void;
  /** Opened from the playground to edit a flow: the run of a channel of this assistant, on that flow's tab. */
  openFlow?: { assistantId: string; flowId: string } | null;
}

const REFRESH_MS = 3000;
const EMPTY: LoadedMessages = { items: [], hasMore: false };
const button = 'inline-flex items-center gap-1.5 px-3 py-1.5 text-sm rounded-md border border-[#3d3d3d] text-gray-300 hover:text-white hover:border-emerald-500/50 transition disabled:opacity-50';

const primary = 'inline-flex items-center gap-1.5 px-3 py-1.5 text-sm font-medium rounded-md border border-emerald-500 bg-emerald-600 text-white hover:bg-emerald-500 transition disabled:opacity-50';

const textOf = (err: unknown, fallback: string) => (err instanceof Error && err.message ? err.message : fallback);

/** Telegram and WhatsApp channels: the list, and for the selected one its flow and the messages received. */
const ChannelsView: React.FC<ChannelsViewProps> = ({ assistants, models, onReloadAssistants, onBack, onOpenThread, onError, openFlow = null }) => {
  const [channels, setChannels] = useState<Channel[] | null>(null);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [messages, setMessages] = useState<LoadedMessages>(EMPTY);
  const [messageId, setMessageId] = useState<string | null>(null);
  const [editor, setEditor] = useState<{ section: ChannelSection; channel: Channel | null } | null>(null);
  const [isBusy, setIsBusy] = useState(false);
  const confirm = useConfirm();
  /** The run workspace of the selected channel is open in place of the channel. */
  const [runOpen, setRunOpen] = useState(false);
  /** The Playground or the API item is selected in place of a channel. */
  const [runList, setRunList] = useState<RunListKind | null>(null);
  // A flow to open from the playground, until the channels are loaded; then the tab it starts on
  const [target, setTarget] = useState(openFlow);
  const [initialFlowId, setInitialFlowId] = useState<string | null>(null);
  // An answer that was requested before the last change or selection is old news
  const version = useRef(0);

  const channel = channels?.find((c) => c.id === selectedId) ?? channels?.[0] ?? null;
  const message = messages.items.find((m) => m.id === messageId) ?? null;
  const flows = useAssistantFlows(channel?.assistant_id ?? null);
  const flowNames = useMemo(
    () => (flows.enabled ? flows.mine.map((f) => ({ name: f.tool_name ?? f.trigger.name, published: flowState(f) === 'published' })) : null),
    [flows.enabled, flows.mine],
  );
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

  useEffect(() => {
    if (!target || !channels) return;
    setTarget(null);
    const found = channels.find((c) => c.assistant_id === target.assistantId);
    if (!found) {
      onError('No channel uses this assistant yet: flows are edited in the 2. Run of a channel. Create a channel with it first.');
      return;
    }
    if (found.id !== channel?.id) select(found.id);
    setInitialFlowId(target.flowId);
    setRunOpen(true);
  }, [target, channels]);

  // When the screen opens and whenever a form with the list of assistants opens
  useEffect(() => {
    onReloadAssistants();
  }, [editor !== null]);

  const select = (id: string) => {
    version.current++;
    setRunList(null);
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
        if (await confirm.ask({
          title: 'Take over the bot?',
          message: <>Another integration receives the messages of <strong className="text-gray-200">{channelHandle(target)}</strong>. Activating this channel stops that integration from receiving them.</>,
          confirmLabel: 'Activate here', danger: false,
        })) {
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
    if (!(await confirm.ask({
      title: 'Delete the channel?',
      message: <><strong className="text-gray-200">{target.name}</strong> is deleted with its contacts and messages. The threads are kept.</>,
      confirmLabel: 'Delete channel',
    }))) return;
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

  if (runOpen && channel) {
    return (
      <RunWorkspace
        // Another assistant has other flows: the tabs start again
        key={`${channel.id}:${channel.assistant_id}`}
        channel={channel}
        assistants={assistants}
        flows={flows}
        initialFlowId={initialFlowId}
        onBack={() => {
          setRunOpen(false);
          setInitialFlowId(null);
          flows.reload();
        }}
        onChannelSaved={replaceChannel}
        onOpenThread={onOpenThread}
        onError={onError}
      />
    );
  }

  return (
    <div className="flex-1 flex min-w-0 text-gray-200">
      {confirm.dialog}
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
        <div className="px-2 pt-2">
          <button
            onClick={() => setRunList('playground')}
            aria-current={runList === 'playground'}
            className={`w-full text-left p-3 rounded-lg border transition ${runList === 'playground' ? 'bg-violet-500/15 border-violet-500/50' : 'border-violet-500/20 hover:bg-violet-500/5'}`}
          >
            <span className="flex items-center gap-2 text-sm font-medium text-violet-200"><MessageSquare className="w-4 h-4 text-violet-300" />Playground</span>
            <span className="block text-xs text-gray-500 mt-1">The messages sent in the chat, with their runs and tools</span>
          </button>
          <button
            onClick={() => setRunList('api')}
            aria-current={runList === 'api'}
            className={`mt-2 w-full text-left p-3 rounded-lg border transition ${runList === 'api' ? 'bg-sky-500/15 border-sky-500/50' : 'border-sky-500/20 hover:bg-sky-500/5'}`}
          >
            <span className="flex items-center gap-2 text-sm font-medium text-sky-200"><Plug className="w-4 h-4 text-sky-300" />API</span>
            <span className="block text-xs text-gray-500 mt-1">The calls of programs, by /chat or /v1, with the key of each</span>
          </button>
          <div className="mt-2 border-t border-[#2d2d2d]" />
        </div>
        <nav aria-label="Channels" className="flex-1 overflow-y-auto p-2 space-y-1">
          {channels?.map((c) => (
            <button
              key={c.id}
              onClick={() => select(c.id)}
              aria-current={!runList && c.id === channel?.id}
              className={`w-full text-left p-3 rounded-lg border transition ${!runList && c.id === channel?.id ? 'bg-emerald-500/10 border-emerald-500/40' : 'border-transparent hover:bg-[#212121]'}`}
            >
              <span className="flex items-center justify-between gap-2">
                <span className="flex items-center gap-1.5 min-w-0">
                  {c.type === 'web' ? <Globe className="w-3.5 h-3.5 shrink-0 text-violet-400" aria-label="Web chat" /> : c.whatsapp ? <MessageCircle className="w-3.5 h-3.5 shrink-0 text-emerald-400" aria-label="WhatsApp" /> : <Send className="w-3.5 h-3.5 shrink-0 text-sky-400" aria-label="Telegram" />}
                  <span className="text-sm font-medium truncate">{c.name}</span>
                </span>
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
        {runList ? (
          <RunMessages key={runList} kind={runList} assistants={assistants} onOpenThread={onOpenThread} />
        ) : channel ? (
          <>
            <header className="min-h-14 flex items-center gap-3 px-6 py-2 border-b border-[#2d2d2d] bg-[#111]">
              {channel.type === 'web' ? (
                <span className="grid place-items-center w-9 h-9 shrink-0 rounded-full bg-violet-500/15"><Globe className="w-4 h-4 text-violet-400" aria-label="Web chat" /></span>
              ) : channel.whatsapp ? (
                <span className="grid place-items-center w-9 h-9 shrink-0 rounded-full bg-emerald-500/15"><MessageCircle className="w-4 h-4 text-emerald-400" aria-label="WhatsApp" /></span>
              ) : (
                <span className="grid place-items-center w-9 h-9 shrink-0 rounded-full bg-sky-500/15"><Send className="w-4 h-4 text-sky-400" aria-label="Telegram" /></span>
              )}
              <div className="min-w-0">
                <h2 className="text-sm font-semibold text-white truncate">{channel.name}</h2>
                {channel.type === 'web' ? (
                  <a href={webChatUrl(channel, window.location.origin)} target="_blank" rel="noreferrer" title="Open the public chat page" className="inline-flex items-center gap-1 text-xs text-violet-400 hover:underline truncate">
                    Open chat page<ExternalLink className="w-3 h-3" />
                  </a>
                ) : (
                  <a
                    href={channel.whatsapp ? `https://wa.me/${channel.whatsapp.display_phone.replace(/\D/g, '')}` : `https://t.me/${channel.bot?.username}`}
                    target="_blank" rel="noreferrer" title={channel.whatsapp ? 'Write to the number on WhatsApp' : 'Open the bot on Telegram'}
                    className={`block text-xs hover:underline truncate ${channel.whatsapp ? 'text-emerald-400' : 'text-sky-400'}`}
                  >
                    {channelHandle(channel)}{channel.whatsapp?.verified_name ? ` · ${channel.whatsapp.verified_name}` : ''}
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
            {channel.whatsapp && <WhatsAppWebhook key={`webhook-${channel.id}`} channel={channel} onChanged={replaceChannel} onError={onError} />}
            <section aria-label="Flow" className="h-72 shrink-0 border-b border-[#2d2d2d]">
              <ChannelFlow
                key={channel.id}
                channel={channel}
                assistantName={assistantName(channel)}
                message={message}
                flowCount={flows.enabled ? flows.count : null}
                flows={flowNames}
                onConfigure={(section) => (section === 'run' ? setRunOpen(true) : setEditor({ section, channel }))}
              />
            </section>
            <section aria-label="Messages" className="flex-1 overflow-y-auto">
              <ChannelMessages
                type={channel.type}
                messages={messages.items}
                hasMore={messages.hasMore}
                selectedId={messageId}
                onSelect={setMessageId}
                onLoadMore={loadMore}
                onCancel={(m) => change(() => apiService.cancelChannelMessage(channel.id, m.id), 'Failed to stop the message.')}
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
              <h2 className="text-lg font-semibold text-white">Answer on Telegram, WhatsApp and your site</h2>
              <p className="mt-2 text-sm text-gray-400">
                A channel connects a Telegram bot, a WhatsApp Business number or a web chat for your site to one of your assistants. Each person gets
                their own conversation, and you follow every message here: received, run and answered.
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
