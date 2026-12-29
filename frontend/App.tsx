
import React, { Suspense, lazy, useState, useEffect, useCallback, useMemo, useRef } from 'react';
import { useConfirm } from './components/ConfirmDialog';
import Sidebar from './components/Sidebar';
import AppMenu from './components/AppMenu';
import SettingsModal from './components/SettingsModal';
import { anyProviderKey } from './components/ProvidersPanel';
import ChatContainer from './components/ChatContainer';
import Toast from './components/Toast';
import NewChatNotice from './components/NewChatNotice';
import HistoryView from './components/HistoryView';
import AssistantPicker from './components/AssistantPicker';
import ThreadMenu from './components/ThreadMenu';
import { useAssistants } from './hooks/useAssistants';
import { AssistantConfig, CostTotals, Message, MessageRole, ModelInfo, Thread, ToolDefinition } from './types';
import { ApiError, apiService, StreamError } from './services/api';
import { stopAnswer } from './services/stopAnswer';
import { applyDelta, failStream, finishStream, modelOptions, replyImages, toThreads, toTools, mergeHistory, toMessages } from './services/mappers';
import { Attachment, ReadingModels, attachmentsBody, loadReadingModels, saveReadingModels, sentFiles, storedMessage } from './services/files';
import { useVisiblePolling } from './hooks/useVisiblePolling';
import { useAssistantFlows } from './hooks/useAssistantFlows';
import { flowToolStates } from './services/flows';

// Loaded only when opened: it brings the flow library
const ChannelsView = lazy(() => import('./components/ChannelsView'));
const CostsView = lazy(() => import('./components/CostsView'));
const DatabasesPage = lazy(() => import('./components/DatabasesPage'));
const KnowledgeView = lazy(() => import('./components/KnowledgeView'));
const McpView = lazy(() => import('./components/McpView'));

const STREAM_KEY = 'agentServer.streamResponses';
const THREAD_KEY = 'agentServer.currentThread';

const loadThreadId = () => {
  try {
    return localStorage.getItem(THREAD_KEY);
  } catch {
    return null;
  }
};

/** Message of the backend error (error.message) when there is one. */
const errorMessage = (err: unknown, fallback: string) =>
  err instanceof Error && err.message ? err.message : fallback;

const App: React.FC = () => {
  const confirm = useConfirm();
  // Assistant Settings
  const [config, setConfig] = useState<AssistantConfig>(() => {
    const saved = localStorage.getItem('assistant_config');
    // The model is the backend's (GET /model): never one saved in the browser or made up here, so a
    // backend that does not answer leaves the field empty instead of showing a model without provider
    return saved ? { ...JSON.parse(saved), model: '' } : {
      name: 'Default Assistant',
      systemInstructions: 'You are a helpful assistant.',
      model: '',
      tools: []
    };
  });

  // Application State
  const [threads, setThreads] = useState<Thread[]>([]);
  const [currentThreadId, setCurrentThreadId] = useState<string | null>(loadThreadId);
  const [messages, setMessages] = useState<Message[]>([]);
  // The thread open before the page was reloaded is loaded first (see handleSelectThread)
  const [isLoading, setIsLoading] = useState(currentThreadId !== null);
  const [view, setView] = useState<'chat' | 'channels' | 'costs' | 'databases' | 'knowledge' | 'mcp'>('chat');
  const [threadCost, setThreadCost] = useState<CostTotals | null>(null);
  const [error, setError] = useState<string | null>(null);
  /** The assistant whose instructions were just saved, while a conversation is open: suggests a new chat. */
  const [newChatFor, setNewChatFor] = useState<string | null>(null);
  /** Bumped to open the System prompt of the selected assistant from its editor. */
  const [openInstructions, setOpenInstructions] = useState(0);
  const [isDebugMode, setIsDebugMode] = useState(false);
  // Stream answers as they are generated (remembered in this browser; on by default)
  const [streamResponses, setStreamResponses] = useState<boolean>(() => {
    try {
      return localStorage.getItem(STREAM_KEY) !== 'false';
    } catch {
      return true;
    }
  });
  const streamAbort = useRef<AbortController | null>(null);
  /** The thread of the answer being waited for (a new chat has no open thread when it is sent). */
  const answeringThread = useRef<string | null>(null);
  const [isStopping, setIsStopping] = useState(false);

  const toggleStreamResponses = (on: boolean) => {
    setStreamResponses(on);
    try {
      localStorage.setItem(STREAM_KEY, String(on));
    } catch {
      // storage blocked: the choice lasts until the page reloads
    }
  };

  // Models that read the files of the chat (remembered in this browser)
  const [readingModels, setReadingModels] = useState<ReadingModels>(loadReadingModels);
  const changeReadingModels = (models: ReadingModels) => {
    setReadingModels(models);
    saveReadingModels(models);
  };

  // Leaving the thread drops the answer it waits for; when it was streaming, the backend stops generating it
  const stopStream = () => {
    streamAbort.current?.abort();
    streamAbort.current = null;
    setIsStopping(false);
  };

  // History View State
  const [showHistory, setShowHistory] = useState(false);
  const [historyThreadId, setHistoryThreadId] = useState<string | null>(null);
  const [historyMessages, setHistoryMessages] = useState<any[]>([]);

  // Models State
  const [availableModels, setAvailableModels] = useState<ModelInfo[]>([]);

  // /v1 assistants: the selected one scopes the sidebar fields and new threads
  const assistants = useAssistants();
  // Functions of the assistant that declare a flow: read only in the sidebar (the flow decides its tool)
  const assistantFlows = useAssistantFlows(assistants.selectedId);
  const flowTools = useMemo(() => (assistantFlows.enabled ? flowToolStates(assistantFlows.all) : {}), [assistantFlows.enabled, assistantFlows.all]);
  // Back from the channels, where flows are created and published: the assistant's tools may have changed
  const reloadFlows = assistantFlows.reload;
  const refreshAssistant = assistants.refreshSelected;
  const [returned, setReturned] = useState(false);
  // A flow to open in the channels screen, from the Edit of a flow tool in the sidebar
  const [flowTarget, setFlowTarget] = useState<{ assistantId: string; flowId: string } | null>(null);
  useEffect(() => {
    if (view !== 'chat') {
      setReturned(true);
      return;
    }
    if (!returned) return;
    reloadFlows();
    refreshAssistant();
  }, [view, reloadFlows, refreshAssistant]);

  // Left panel, remembered per browser
  const [isSidebarOpen, setIsSidebarOpen] = useState(() => {
    try {
      return localStorage.getItem('sidebar_open') !== 'false';
    } catch {
      return true;
    }
  });

  useEffect(() => {
    try {
      localStorage.setItem('sidebar_open', String(isSidebarOpen));
    } catch {
      // only a convenience
    }
  }, [isSidebarOpen]);

  // Sync config to local storage
  useEffect(() => {
    localStorage.setItem('assistant_config', JSON.stringify(config));
  }, [config]);

  // Load System Prompt from Backend
  useEffect(() => {
    const loadSystemPrompt = async () => {
      try {
        const { system_prompt } = await apiService.getSystemPrompt();
        setConfig(prev => ({ ...prev, systemInstructions: system_prompt }));
      } catch (err) {
        console.error("Failed to load system prompt", err);
      }
    };
    loadSystemPrompt();
  }, []);

  // Fetch tools helper function
  const fetchTools = useCallback(async () => {
    try {
      const tools: ToolDefinition[] = toTools(await apiService.getTools());
      setConfig(prev => ({ ...prev, tools }));
    } catch (err) {
      console.error("Failed to fetch tools", err);
    }
  }, []);

  // Load models and tools independently: a failure in one does not hide the other.
  // Loaded again when a provider key is saved or removed in the settings.
  const loadModels = useCallback(async () => {
    let models: ModelInfo[] = [];
    try {
      models = await apiService.listModels();
    } catch (err) {
      console.error("Failed to load models", err);
    }
    try {
      const { model } = await apiService.getCurrentModel();
      setAvailableModels(modelOptions(models, model));
      setConfig(prev => ({ ...prev, model }));
    } catch (err) {
      setAvailableModels(models);
      console.error("Failed to load current model", err);
    }
  }, []);

  useEffect(() => {
    loadModels();
    fetchTools();
  }, [loadModels, fetchTools]);

  // Hidden when the server answers 404 (AGENT_MCP_ENABLED=false)
  const [mcpEnabled, setMcpEnabled] = useState(false);
  useEffect(() => {
    apiService.listMcpServers().then(() => setMcpEnabled(true), (err) => setMcpEnabled(!(err instanceof ApiError && err.status === 404)));
  }, []);

  // The app menu: who signed in (login page on), and the settings, opened by itself while no provider has a key
  const [sessionUser, setSessionUser] = useState<string | null>(null);
  const [isSettingsOpen, setIsSettingsOpen] = useState(false);
  useEffect(() => {
    apiService.getSession().then((s) => setSessionUser(s.login_required ? s.user ?? null : null), () => {});
    apiService.listProviderKeys().then((keys) => { if (!anyProviderKey(keys)) setIsSettingsOpen(true); }, () => {});
  }, []);
  const appMenu = <AppMenu user={sessionUser} onOpenSettings={() => setIsSettingsOpen(true)} />;

  const handleSaveSystemPrompt = async (prompt: string) => {
    try {
      await apiService.updateSystemPrompt(prompt);
      alert('System instructions saved successfully!');
    } catch (err) {
      setError(errorMessage(err, 'Failed to save system instructions.'));
    }
  };

  const handleModelChange = async (model: string) => {
    try {
      await apiService.updateModel(model);
    } catch (err) {
      setError(errorMessage(err, 'Failed to update model.'));
    }
  };

  const handleUpdateAssistant = async (patch: Record<string, unknown>) => {
    const before = assistants.assistant;
    try {
      await assistants.update(patch);
      // New instructions while a conversation is open: the model also follows that conversation, so suggest a new chat
      if ('instructions' in patch && before && (before.instructions ?? '').trim() !== String(patch.instructions ?? '').trim()
          && messages.length > 0) {
        setNewChatFor(before.name ?? before.id);
      }
    } catch (err) {
      setError(errorMessage(err, 'Failed to save the assistant.'));
    }
  };

  const handleUpdateTool = async (name: string, toolDef: any) => {
    try {
      await apiService.updateTool(name, toolDef);
      // Refresh tools list after update
      await fetchTools();
    } catch (err) {
      setError(errorMessage(err, 'Failed to update tool.'));
    }
  };

  const fetchThreads = useCallback(async () => {
    try {
      const mappedThreads: Thread[] = toThreads(await apiService.getThreadSummaries());
      setThreads(mappedThreads);
    } catch (err) {
      console.error("Failed to fetch threads", err);
      // Optional: don't show error to user immediately on mount
    }
  }, []);

  useEffect(() => {
    fetchThreads();
  }, [fetchThreads]);

  // "New thread" only clears the chat: the thread is created by the first message, so no empty
  // threads pile up in the menu
  const handleNewThread = () => {
    stopStream();
    setCurrentThreadId(null);
    setMessages([]);
  };

  // Creates the thread for the first message; null when it could not be created
  const createThread = async (): Promise<string | null> => {
    try {
      const { conversation_id } = await apiService.createThread();
      setCurrentThreadId(conversation_id);
      return conversation_id;
    } catch (err) {
      setError(errorMessage(err, 'The request failed. Check the backend.'));
      return null;
    }
  };

  // Threads belong to no assistant (as in OpenAI); the menu groups them by the last one that
  // answered. Picking another assistant goes to the most recent thread it answered, or to an empty
  // new conversation
  const handleSelectAssistant = (id: string | null) => {
    assistants.select(id);
    const current = threads.find(t => t.conversation_id === currentThreadId);
    if (currentThreadId && current?.assistantId === id) return;
    const latest = threads
      .filter(t => t.assistantId === id)
      .sort((a, b) => b.lastActivityAt - a.lastActivityAt)[0];
    if (latest) {
      handleSelectThread(latest.conversation_id);
    } else {
      stopStream();
      setCurrentThreadId(null);
      setMessages([]);
    }
  };

  // Opening a thread selects the assistant that answered it last, so the next message goes on with it
  const handleOpenThread = (thread: Thread) => {
    if (thread.assistantId === null) {
      assistants.select(null);
    } else if (assistants.assistants.some(a => a.id === thread.assistantId)) {
      assistants.select(thread.assistantId);
    }
    handleSelectThread(thread.conversation_id);
  };

  // A thread of a channel may be newer than the list in the menu
  const handleOpenChannelThread = async (threadId: string) => {
    try {
      const fresh: Thread[] = toThreads(await apiService.getThreadSummaries());
      setThreads(fresh);
      setView('chat');
      const thread = fresh.find(t => t.conversation_id === threadId);
      if (thread) {
        handleOpenThread(thread);
      } else {
        setError('This thread no longer exists.');
      }
    } catch (err) {
      setError(errorMessage(err, 'Failed to open the thread.'));
    }
  };

  // Handle switching threads and loading history. A remembered thread that was deleted gives way to a new
  // conversation; after any other failure it stays open, so the next message does not go to another thread
  const handleSelectThread = async (threadId: string, remembered = false) => {
    try {
      setIsLoading(true);
      stopStream();
      setCurrentThreadId(threadId);
      const history = await apiService.getThreadHistory(threadId);
      if (latestChat.current.threadId === threadId) setMessages(toMessages(history)); // another may be open by now
    } catch (err) {
      if (latestChat.current.threadId !== threadId) return;
      if (remembered && err instanceof ApiError && err.status === 404) {
        setCurrentThreadId(null);
        return;
      }
      setError(errorMessage(err, 'Failed to load the thread history.'));
    } finally {
      setIsLoading(false);
    }
  };

  useEffect(() => {
    if (currentThreadId) handleSelectThread(currentThreadId, true);
  }, []);

  useEffect(() => {
    try {
      if (currentThreadId) localStorage.setItem(THREAD_KEY, currentThreadId);
      else localStorage.removeItem(THREAD_KEY);
    } catch {
      // storage blocked: the thread is not reopened after a reload
    }
  }, [currentThreadId]);

  // Other clients write to the same threads (Telegram channels, /v1): the menu and the open conversation follow them.
  // Nothing changes while an answer is arriving or a tool call waits for its result here.
  const chat = { threadId: currentThreadId, messages, busy: isLoading || messages[messages.length - 1]?.role === MessageRole.TOOL_CALL };
  const latestChat = useRef(chat);
  latestChat.current = chat;
  const syncedThread = useRef('');
  const followOtherClients = async () => {
    if (view !== 'chat' || chat.busy) return;
    try {
      const fresh: Thread[] = toThreads(await apiService.getThreadSummaries());
      setThreads(fresh);
      const open = fresh.find(t => t.conversation_id === chat.threadId);
      const state = open ? `${open.conversation_id}:${open.messageCount}` : '';
      if (!open || state === syncedThread.current) return;
      const history = toMessages(await apiService.getThreadHistory(open.conversation_id));
      const now = latestChat.current;
      if (now.busy || now.threadId !== chat.threadId || now.messages !== chat.messages) return; // next time
      syncedThread.current = state;
      setMessages(mergeHistory(now.messages, history));
    } catch (err) {
      console.error("Failed to refresh the conversation", err);
    }
  };
  useEffect(() => {
    if (!currentThreadId) {
      setThreadCost(null);
      return;
    }
    if (isLoading) return;
    let alive = true;
    apiService
      .getUsageCosts({ thread_id: currentThreadId })
      .then((costs) => alive && setThreadCost(costs.total))
      .catch(() => alive && setThreadCost(null));
    return () => {
      alive = false;
    };
  }, [currentThreadId, isLoading, messages.length]);

  useVisiblePolling(followOtherClients, 3000, `${view}:${currentThreadId}`);

  const handleDeleteThread = async (threadId: string) => {
    const title = threads.find((t) => t.conversation_id === threadId)?.title;
    if (!(await confirm.ask({
      title: 'Delete the thread?',
      message: <>{title ? <><strong className="text-gray-200">{title}</strong> and its</> : 'Its'} messages are deleted. This cannot be undone.</>,
      confirmLabel: 'Delete thread',
    }))) return;
    try {
      await apiService.deleteThread(threadId);
      setThreads(prev => prev.filter(t => t.conversation_id !== threadId));
      fetchThreads();
      if (currentThreadId === threadId) {
        stopStream();
        setCurrentThreadId(null);
        setMessages([]);
      }
    } catch (err) {
      console.error('Failed to delete thread:', err);
      setError(errorMessage(err, 'Failed to delete thread'));
    }
  };

  const handleViewHistory = async (threadId: string) => {
    try {
      setHistoryThreadId(threadId);
      setShowHistory(true);
      const history = await apiService.getThreadHistory(threadId);
      setHistoryMessages(history);
    } catch (err) {
      setError(errorMessage(err, 'Failed to load the full history.'));
    }
  };

  const handleRegisterTool = async (tool: ToolDefinition) => {
    try {
      const toolDef = {
        name: tool.name,
        description: tool.description,
        parameters: JSON.parse(tool.inputStructure),
        strict: false // Default to false or add to UI
      };
      await apiService.registerTool(toolDef);
      // Refresh tools list after registration
      await fetchTools();
      alert(`Tool ${tool.name} registered successfully!`);
    } catch (err) {
      setError(errorMessage(err, 'Failed to register the tool. Check the JSON.'));
    }
  };

  const handleDeleteTool = async (name: string) => {
    if (!(await confirm.ask({
      title: 'Delete the tool?',
      message: <>The tool <strong className="text-gray-200">{name}</strong> is deleted. This cannot be undone.</>,
      confirmLabel: 'Delete tool',
    }))) return;
    try {
      await apiService.deleteTool(name);

      setConfig(prev => ({
        ...prev,
        tools: prev.tools.filter(t => t.name !== name)
      }));

      alert(`Tool ${name} deleted successfully!`);
    } catch (err) {
      console.error('Failed to delete tool:', err);
      setError(errorMessage(err, 'Failed to delete tool'));
    }
  };

  // Sends a user message; false when it was not stored, so the message box gives it back
  const handleSendMessage = async (prompt: string, attachments: Attachment[]): Promise<boolean> => {
    // Without an open thread, the first message creates one
    const threadId = currentThreadId ?? await createThread();
    if (!threadId) return false;
    setError(null);

    const images = attachments.filter(a => a.kind === 'image').map(a => a.data);
    const extra = attachmentsBody(attachments, readingModels);
    const userMessage: Message = {
      id: Date.now().toString(),
      role: MessageRole.USER,
      content: prompt,
      images: images.length ? images : undefined,
      files: sentFiles(attachments),
      timestamp: Date.now()
    };

    setMessages(prev => [...prev, userMessage]);
    setIsLoading(true);

    try {
      // The selected assistant answers this message (null: the global settings)
      await answer(
        threadId,
        (onDelta, signal) => apiService.sendMessageStream(threadId, prompt, assistants.selectedId, onDelta, signal, extra),
        (signal) => apiService.sendMessage(threadId, prompt, assistants.selectedId, extra, signal),
        'The request failed. Check the backend.');
      return userMessage.files ? await settleFiles(threadId, userMessage) : true;
    } finally {
      setIsLoading(false);
      fetchThreads();
    }
  };

  /** Shows the files as the server stored them; a message it could not read was not stored and leaves the screen. */
  const settleFiles = async (threadId: string, sent: Message): Promise<boolean> => {
    try {
      const stored = storedMessage(toMessages(await apiService.getThreadHistory(threadId)), sent);
      setMessages(prev => (stored
        ? prev.map(m => (m.id === sent.id ? { ...m, files: stored.files } : m))
        : prev.filter(m => m.id !== sent.id)));
      return stored !== null;
    } catch (err) {
      console.error('Failed to refresh the files', err);
      return true;
    }
  };

  /** The Stop button: the answer ends on the server and arrives as it was. */
  const handleStop = async () => {
    const waiting = streamAbort.current;
    if (!waiting || !answeringThread.current || isStopping) return;
    const threadId = answeringThread.current;
    setIsStopping(true);
    await stopAnswer({
      stop: () => apiService.stopThread(threadId),
      ended: () => streamAbort.current !== waiting,
      abort: () => waiting.abort(),
    });
  };

  /**
   * Gets the answer streamed (text shown as it arrives) or whole, as the switch says. An error
   * after part of the text keeps that text and shows the error on the message itself.
   */
  const answer = async (
    threadId: string,
    streamed: (onDelta: (text: string) => void, signal: AbortSignal) => Promise<any>,
    whole: (signal: AbortSignal) => Promise<any>,
    fallback: string,
  ) => {
    const controller = new AbortController();
    stopStream();
    streamAbort.current = controller;
    answeringThread.current = threadId;
    setIsStopping(false);
    const finished = () => {
      if (streamAbort.current === controller) {
        streamAbort.current = null;
        setIsStopping(false);
      }
    };
    if (!streamResponses) {
      try {
        const reply = await whole(controller.signal);
        if (!controller.signal.aborted) handleApiResponse(reply);
      } catch (err: any) {
        if (err?.name !== 'AbortError') setError(errorMessage(err, fallback));
      } finally {
        finished();
      }
      return;
    }
    const id = `assistant-${Date.now()}`;
    setMessages(prev => [...prev, { id, role: MessageRole.ASSISTANT, content: '', timestamp: Date.now(), streaming: true }]);
    try {
      const reply = await streamed(text => setMessages(prev => applyDelta(prev, id, text)), controller.signal);
      setMessages(prev => finishStream(prev, id, reply));
      if (reply?.type === 'tool_call') {
        handleApiResponse(reply);
      }
    } catch (err: any) {
      if (err?.name === 'AbortError') {
        setMessages(prev => failStream(prev, id));
      } else if (err instanceof StreamError) {
        setMessages(prev => failStream(prev, id, err.message));
      } else {
        setMessages(prev => failStream(prev, id));
        setError(errorMessage(err, fallback));
      }
    } finally {
      finished();
    }
  };

  // Process response from backend (could be text or tool call)
  const handleApiResponse = (response: any) => {
    if (response.type === 'tool_call') {
      const toolCallMessage: Message = {
        id: `tool-${Date.now()}`,
        role: MessageRole.TOOL_CALL,
        content: `Calling tool: ${response.tool}`,
        timestamp: Date.now(),
        toolDetails: {
          toolName: response.tool,
          toolCallId: response.tool_call_id,
          toolInput: response.tool_input
        }
      };
      setMessages(prev => [...prev, toolCallMessage]);
    } else {
      const assistantMessage: Message = {
        id: `assistant-${Date.now()}`,
        role: MessageRole.ASSISTANT,
        content: response.content || response.text || (response.incomplete_reason ? '' : "No answer from the server."),
        incompleteReason: response.incomplete_reason ?? undefined,
        timestamp: Date.now(),
        metadata: response.metadata,
        images: replyImages(response)
      };
      setMessages(prev => [...prev, assistantMessage]);
    }
  };

  // Handle tool result submission
  const handleToolSubmit = async (toolName: string, output: string, toolCallId?: string) => {
    if (!currentThreadId) return;

    const resultMessage: Message = {
      id: `res-${Date.now()}`,
      role: MessageRole.TOOL_RESULT,
      content: `Result: ${output}`,
      timestamp: Date.now(),
      toolDetails: {
        toolName,
        toolCallId,
        toolOutput: output
      }
    };

    setMessages(prev => [...prev, resultMessage]);
    setIsLoading(true);

    try {
      await answer(
        currentThreadId,
        (onDelta, signal) => apiService.sendToolResultStream(currentThreadId, toolName, output, toolCallId, onDelta, signal),
        (signal) => apiService.sendToolResult(currentThreadId, toolName, output, toolCallId, signal),
        'Failed to send the tool result.');
    } finally {
      setIsLoading(false);
      fetchThreads();
    }
  };

  return (
    <div className="flex h-screen overflow-hidden bg-[#0b0b0b] relative">
      {confirm.dialog}
      {/* The chat stays mounted behind the channels, so the conversation and a streaming answer go on */}
      <div className={view === 'chat' ? 'contents' : 'hidden'}>
      {/* Sidebar - Config: slides out to the left; inert while closed so it is not tabbable */}
      <div
        className={`shrink-0 flex overflow-hidden transition-[width] duration-300 ease-in-out ${isSidebarOpen ? 'w-80' : 'w-0'}`}
        inert={!isSidebarOpen}
      >
      <Sidebar
        config={config}
        setConfig={setConfig}
        picker={
          <AssistantPicker
            models={availableModels}
            assistants={assistants.assistants}
            selectedId={assistants.selectedId}
            isLoading={assistants.isLoading}
            error={assistants.error}
            onSelect={handleSelectAssistant}
            onReload={assistants.reload}
            onSaved={assistants.saved}
            onEditInstructions={() => {
              setIsSidebarOpen(true);
              setOpenInstructions((n) => n + 1);
            }}
          />
        }
        assistant={assistants.assistant}
        flowTools={flowTools}
        onEditFlow={(flowId) => {
          if (!assistants.selectedId) return;
          setFlowTarget({ assistantId: assistants.selectedId, flowId });
          setView('channels');
        }}
        onUpdateAssistant={handleUpdateAssistant}
        openInstructions={openInstructions}
        onRegisterTool={handleRegisterTool}
        onUpdateTool={handleUpdateTool}
        onDeleteTool={handleDeleteTool}
        onSaveSystemPrompt={handleSaveSystemPrompt}
        streamResponses={streamResponses}
        onStreamResponsesChange={toggleStreamResponses}
        readingModels={readingModels}
        onReadingModelsChange={changeReadingModels}
        availableModels={availableModels}
        onModelChange={handleModelChange}
        onClose={() => setIsSidebarOpen(false)}
        menu={appMenu}
      />
      </div>

      {/* Main Content - Chat */}
      <div className="flex-1 min-w-0 flex flex-col relative">
        <ChatContainer
          messages={messages}
          onSendMessage={handleSendMessage}
          canTranscribe={readingModels.transcription.trim() !== ''}
          onChooseTranscription={() => {
            setIsSidebarOpen(true);
            setTimeout(() => document.getElementById('chat-transcription-model')?.focus(), 350); // after the panel slides in
          }}
          onToolSubmit={handleToolSubmit}
          isLoading={isLoading}
          isStopping={isStopping}
          onStop={handleStop}
          isVisible={view === 'chat'}
          currentThreadId={currentThreadId}
          isDebugMode={isDebugMode}
          onToggleDebug={() => setIsDebugMode(!isDebugMode)}
          threadMenu={
            <ThreadMenu
              threads={threads}
              assistants={assistants.assistants}
              selectedAssistantId={assistants.selectedId}
              currentThreadId={currentThreadId}
              onOpen={handleOpenThread}
              onNew={handleNewThread}
              onDelete={handleDeleteThread}
              onViewHistory={handleViewHistory}
              onRefresh={fetchThreads}
            />
          }
          onOpenSidebar={isSidebarOpen ? undefined : () => setIsSidebarOpen(true)}
          onOpenChannels={() => {
            setFlowTarget(null);
            setView('channels');
          }}
          onOpenCosts={() => setView('costs')}
          onOpenKnowledge={() => setView('knowledge')}
          onOpenMcp={mcpEnabled ? () => setView('mcp') : undefined}
          onOpenDatabases={assistantFlows.enabled ? () => setView('databases') : undefined}
          threadCost={threadCost}
        />
      </div>

      {/* History View Sidebar */}
      {showHistory && historyThreadId && (
        <HistoryView
          threadId={historyThreadId}
          history={historyMessages}
          onClose={() => setShowHistory(false)}
        />
      )}

      </div>

      {view === 'channels' && (
        <Suspense fallback={<p className="m-auto text-sm text-gray-500">Loading...</p>}>
          <ChannelsView
            openFlow={flowTarget}
            assistants={assistants.assistants}
            models={availableModels}
            onReloadAssistants={assistants.reload}
            onBack={() => setView('chat')}
            onOpenThread={handleOpenChannelThread}
            onError={setError}
          />
        </Suspense>
      )}

      {view === 'costs' && (
        <Suspense fallback={<p className="m-auto text-sm text-gray-500">Loading...</p>}>
          <CostsView
            assistants={assistants.assistants}
            threads={threads}
            onBack={() => setView('chat')}
            onOpenThread={handleOpenChannelThread}
            onError={setError}
          />
        </Suspense>
      )}

      {view === 'databases' && (
        <Suspense fallback={<p className="m-auto text-sm text-gray-500">Loading...</p>}>
          <DatabasesPage onBack={() => setView('chat')} onError={setError} />
        </Suspense>
      )}

      {view === 'knowledge' && (
        <Suspense fallback={<p className="m-auto text-sm text-gray-500">Loading...</p>}>
          <KnowledgeView onBack={() => setView('chat')} onError={setError} />
        </Suspense>
      )}
      {view === 'mcp' && (
        <Suspense fallback={<p className="m-auto text-sm text-gray-500">Loading...</p>}>
          <McpView onBack={() => setView('chat')} onError={setError} />
        </Suspense>
      )}

      <SettingsModal isOpen={isSettingsOpen} onClose={() => setIsSettingsOpen(false)} onProvidersChanged={loadModels} />

      {/* Error Toasts */}
      {error && <Toast message={error} onClose={() => setError(null)} />}
      {newChatFor && view === 'chat' && (
        <NewChatNotice assistantName={newChatFor} onClose={() => setNewChatFor(null)}
                       onNewChat={() => { setNewChatFor(null); handleNewThread(); }} />
      )}
    </div>
  );
};

export default App;
