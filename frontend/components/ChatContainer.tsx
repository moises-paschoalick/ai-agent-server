
import React, { useState, useRef, useEffect } from 'react';
import { CostTotals, Message, MessageRole } from '../types';
import { formatCost, formatTokens } from '../services/mappers';
import MessageItem from './MessageItem';
import { BookOpen, Plug, CircleDollarSign, Database, Send, Terminal, Loader2, PanelLeftOpen, Code, FileText, Mic, Paperclip, Square, Trash2, X } from 'lucide-react';
import { useRecorder } from '../hooks/useRecorder';
import { ACCEPTED, Attachment, checkFile, formatDuration, formatSize, kindOf } from '../services/files';
import AudioPlayer from './AudioPlayer';

/** Windows and open menus, which Esc closes. */
const OVERLAYS = '[role="dialog"], [aria-haspopup][aria-expanded="true"]';

interface ChatContainerProps {
  messages: Message[];
  /** False when the message was not stored: its text and attachments come back to the box. */
  onSendMessage: (text: string, attachments: Attachment[]) => Promise<boolean>;
  /** Whether there is a model to transcribe audio. */
  canTranscribe: boolean;
  onChooseTranscription: () => void;
  onToolSubmit: (toolName: string, output: string, toolCallId?: string) => void;
  isLoading: boolean;
  /** Stop was asked for and the answer has not ended yet. */
  isStopping: boolean;
  onStop: () => void;
  /** False while another screen covers the chat, which stays mounted. */
  isVisible: boolean;
  currentThreadId: string | null;
  isDebugMode: boolean;
  onToggleDebug: () => void;
  /** The thread menu, shown in the header. */
  threadMenu: React.ReactNode;
  /** Set while the left panel is closed: shows the button that opens it. */
  onOpenSidebar?: () => void;
  onOpenChannels: () => void;
  /** Absent when the flows are off: the connections and the table viewer belong to them. */
  onOpenDatabases?: () => void;
  onOpenKnowledge: () => void;
  /** Absent when MCP is off. */
  onOpenMcp?: () => void;
  onOpenCosts: () => void;
  /** Costs of the open thread (GET /usage/costs?thread_id=); null while unknown. */
  threadCost: CostTotals | null;
}

const ChatContainer: React.FC<ChatContainerProps> = ({ 
  messages, 
  onSendMessage, 
  canTranscribe,
  onChooseTranscription,
  onToolSubmit, 
  isLoading, 
  isStopping,
  onStop,
  isVisible,
  currentThreadId,
  isDebugMode,
  onToggleDebug,
  threadMenu,
  onOpenSidebar,
  onOpenChannels,
  onOpenDatabases,
  onOpenKnowledge,
  onOpenMcp,
  onOpenCosts,
  threadCost
}) => {
  const [inputValue, setInputValue] = useState('');
  const [attachments, setAttachments] = useState<Attachment[]>([]);
  const [isDragging, setIsDragging] = useState(false);
  const [attachError, setAttachError] = useState<string | null>(null);
  const scrollRef = useRef<HTMLDivElement>(null);
  const fileInputRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    if (scrollRef.current) {
      scrollRef.current.scrollTop = scrollRef.current.scrollHeight;
    }
  }, [messages, isLoading]);

  // Esc stops the answer, unless something is open over the chat: then it only closes that
  useEffect(() => {
    if (!isLoading || isStopping || !isVisible) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape' && !document.querySelector(OVERLAYS)) onStop();
    };
    // Captured, so the look comes before the window closes itself with the same key
    window.addEventListener('keydown', onKey, true);
    return () => window.removeEventListener('keydown', onKey, true);
  }, [isLoading, isStopping, isVisible, onStop]);

  const readAsDataUrl = (file: File) =>
    new Promise<string>((resolve, reject) => {
      const reader = new FileReader();
      reader.onload = () => resolve(reader.result as string);
      reader.onerror = () => reject(reader.error);
      reader.readAsDataURL(file);
    });

  /** Attaches what fits; the first refused file says why, and what was attached or typed stays. */
  const addFiles = async (files: File[]) => {
    let refusal: string | null = null;
    const added: Attachment[] = [];
    for (const file of files) {
      const reason = checkFile(file, [...attachments, ...added]);
      if (reason) {
        refusal ??= reason;
        continue;
      }
      try {
        added.push({ id: `${Date.now()}-${Math.random()}`, kind: kindOf(file)!, name: file.name, size: file.size, data: await readAsDataUrl(file) });
      } catch {
        refusal ??= `Could not read ${file.name}.`;
      }
    }
    setAttachError(refusal);
    if (added.length) setAttachments((prev) => [...prev, ...added]);
  };

  const recorder = useRecorder((file) => addFiles([file]), setAttachError);
  const isRecording = recorder.seconds !== null;

  const handlePaste = (e: React.ClipboardEvent<HTMLInputElement>) => {
    const files = Array.from(e.clipboardData.files as FileList).filter((f: File) => kindOf(f));
    if (files.length) {
      e.preventDefault();
      addFiles(files);
    }
  };

  const hasFiles = (e: React.DragEvent) => Array.from(e.dataTransfer.types).includes('Files');
  const handleDrop = (e: React.DragEvent) => {
    if (!hasFiles(e)) return;
    e.preventDefault();
    setIsDragging(false);
    if (!isLoading) addFiles(Array.from(e.dataTransfer.files as FileList));
  };

  const removeAttachment = (id: string) => {
    setAttachments((prev) => prev.filter((a) => a.id !== id));
    setAttachError(null);
  };

  const needsTranscription = !canTranscribe && attachments.some((a) => a.kind === 'audio');
  const canSend = (inputValue.trim() !== '' || attachments.length > 0) && !isLoading && !isRecording && !needsTranscription;

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!canSend) return;
    const text = inputValue;
    const sent = attachments;
    setInputValue('');
    setAttachments([]);
    setAttachError(null);
    if (!await onSendMessage(text, sent)) {
      setInputValue((current) => current || text);
      setAttachments((current) => (current.length ? current : sent));
    }
  };

  return (
    <div className="flex-1 flex flex-col h-full bg-[#0b0b0b]">
      {/* Header */}
      <div className="h-14 border-b border-[#2d2d2d] flex items-center px-6 justify-between bg-[#111]">
        <div className="flex items-center space-x-3 min-w-0 mr-3">
          {onOpenSidebar && (
            <button onClick={onOpenSidebar} title="Open panel" className="p-1.5 -ml-2 rounded transition text-gray-400 hover:bg-[#2d2d2d] hover:text-white">
              <PanelLeftOpen className="w-4 h-4" />
            </button>
          )}
          <Terminal className="w-5 h-5 text-emerald-500 shrink-0" />
          {threadMenu}
        </div>
        <div className="flex items-center space-x-3 shrink-0">
          {isLoading && (
            <div className="flex items-center space-x-2 text-emerald-500 text-xs font-medium animate-pulse">
              <Loader2 className="w-3.5 h-3.5 animate-spin" />
              <span>Processando...</span>
            </div>
          )}
          {currentThreadId && threadCost && threadCost.calls > 0 && (
            <span
              className="hidden md:inline text-xs font-mono text-gray-400"
              title={
                threadCost.unpriced_calls > 0
                  ? `Partial: ${threadCost.unpriced_calls} of ${threadCost.calls} model calls had no known price`
                  : `This thread: ${threadCost.calls} model calls, estimated at public prices`
              }
            >
              {threadCost.unpriced_calls > 0 ? '~' : ''}
              {formatCost(threadCost.cost_usd)} · {formatTokens(threadCost.prompt_tokens + threadCost.completion_tokens)} tokens
            </span>
          )}
          <button
            onClick={onOpenCosts}
            title="Costs: what the model calls cost"
            className="flex items-center gap-2 pl-2.5 pr-3 py-1.5 rounded-full border border-amber-500/40 bg-amber-500/10 text-xs font-medium text-amber-300 hover:bg-amber-500/20 hover:border-amber-400 hover:text-white transition"
          >
            <CircleDollarSign className="w-3.5 h-3.5" />
            Costs
          </button>
          <button
            onClick={onOpenChannels}
            title="Channels: answer on Telegram and WhatsApp"
            className="flex items-center gap-2 pl-2.5 pr-3 py-1.5 rounded-full border border-sky-500/40 bg-sky-500/10 text-xs font-medium text-sky-300 hover:bg-sky-500/20 hover:border-sky-400 hover:text-white transition"
          >
            <Send className="w-3.5 h-3.5" />
            Channels
          </button>
          <button
            onClick={onOpenKnowledge}
            title="Knowledge: documents your assistants search before answering"
            className="flex items-center gap-2 pl-2.5 pr-3 py-1.5 rounded-full border border-emerald-500/40 bg-emerald-500/10 text-xs font-medium text-emerald-300 hover:bg-emerald-500/20 hover:border-emerald-400 hover:text-white transition"
          >
            <BookOpen className="w-3.5 h-3.5" />
            Knowledge
          </button>
          {onOpenMcp && (
            <button
              onClick={onOpenMcp}
              title="MCP: tools of other services, such as web search, for your assistants"
              className="flex items-center gap-2 pl-2.5 pr-3 py-1.5 rounded-full border border-teal-500/40 bg-teal-500/10 text-xs font-medium text-teal-300 hover:bg-teal-500/20 hover:border-teal-400 hover:text-white transition"
            >
              <Plug className="w-3.5 h-3.5" />
              MCP
            </button>
          )}
          {onOpenDatabases && (
            <button
              onClick={onOpenDatabases}
              title="Databases: the Postgres connections of the flows and their tables, read only"
              className="flex items-center gap-2 pl-2.5 pr-3 py-1.5 rounded-full border border-violet-500/40 bg-violet-500/10 text-xs font-medium text-violet-300 hover:bg-violet-500/20 hover:border-violet-400 hover:text-white transition"
            >
              <Database className="w-3.5 h-3.5" />
              Databases
            </button>
          )}
          <button
            onClick={onToggleDebug}
            title="Toggle Debug Mode"
            className={`p-1.5 rounded transition ${isDebugMode ? 'bg-emerald-500/20 text-emerald-400' : 'text-gray-400 hover:bg-[#2d2d2d]'}`}
          >
            <Code className="w-4 h-4" />
          </button>
        </div>
      </div>

      {/* Messages */}
      <div 
        ref={scrollRef}
        className="flex-1 overflow-y-auto p-4 space-y-4 max-w-4xl mx-auto w-full"
      >
        {messages.length === 0 && !isLoading && (
          <div className="h-full flex flex-col items-center justify-center text-gray-600 space-y-4">
            <div className="w-16 h-16 rounded-full bg-[#171717] flex items-center justify-center border border-[#2d2d2d]">
              <MessageRoleIcon role={MessageRole.ASSISTANT} />
            </div>
            <p className="text-lg font-light italic">Send a message to start the conversation.</p>
          </div>
        )}
        
        {messages.map((msg) => (
          <MessageItem 
            key={msg.id} 
            message={msg} 
            onToolSubmit={onToolSubmit} 
            isDebugMode={isDebugMode}
          />
        ))}

        {isLoading && messages[messages.length - 1]?.role !== MessageRole.TOOL_CALL && !messages[messages.length - 1]?.streaming && (
          <div className="flex justify-start">
            <div className="bg-[#171717] border border-[#2d2d2d] p-4 rounded-xl shadow-lg flex items-center space-x-2">
              <div className="w-2 h-2 bg-emerald-500 rounded-full animate-bounce [animation-delay:-0.3s]"></div>
              <div className="w-2 h-2 bg-emerald-500 rounded-full animate-bounce [animation-delay:-0.15s]"></div>
              <div className="w-2 h-2 bg-emerald-500 rounded-full animate-bounce"></div>
            </div>
          </div>
        )}
      </div>

      {/* Input */}
      <div
        onDragOver={(e) => { if (hasFiles(e)) { e.preventDefault(); setIsDragging(true); } }}
        onDragLeave={(e) => { if (!e.currentTarget.contains(e.relatedTarget as globalThis.Node | null)) setIsDragging(false); }}
        onDrop={handleDrop}
        className={`p-4 border-t ${isDragging ? 'border-emerald-500 bg-emerald-500/10' : 'border-[#2d2d2d] bg-[#111]'}`}
      >
        {(attachments.length > 0 || attachError) && (
          <div className="max-w-4xl mx-auto mb-2 space-y-1">
            {attachments.length > 0 && (
              <div className="flex flex-wrap gap-2">
                {attachments.map((a) => (
                  <div key={a.id} className="relative">
                    {a.kind === 'image' ? (
                      <img src={a.data} alt={a.name} className="h-16 w-16 object-cover rounded-md border border-[#2d2d2d]" />
                    ) : (
                      <div className="h-16 max-w-sm px-3 flex items-center gap-2.5 rounded-md border border-[#2d2d2d] bg-[#1a1a1a]">
                        {a.kind === 'audio' ? <Mic className="w-4 h-4 shrink-0 text-violet-300" aria-hidden /> : <FileText className="w-4 h-4 shrink-0 text-red-300" aria-hidden />}
                        <span className="min-w-0 text-xs">
                          <span className="block truncate text-gray-200" title={a.name}>{a.name}</span>
                          <span className="block text-gray-500">{formatSize(a.size)}</span>
                        </span>
                        {a.kind === 'audio' && <AudioPlayer src={a.data} />}
                      </div>
                    )}
                    <button
                      type="button"
                      onClick={() => removeAttachment(a.id)}
                      title={`Remove ${a.name}`}
                      className="absolute -top-1.5 -right-1.5 bg-[#2d2d2d] hover:bg-red-600 text-white rounded-full p-0.5 shadow"
                    >
                      <X className="w-3 h-3" />
                    </button>
                  </div>
                ))}
              </div>
            )}
            {attachError && <p role="alert" className="text-[11px] text-red-400">{attachError}</p>}
            {needsTranscription && (
              <p className="text-[11px] text-amber-400">
                Audio needs a transcription model.{' '}
                <button type="button" onClick={onChooseTranscription} className="underline hover:text-white">Choose one in the panel</button>
              </p>
            )}
          </div>
        )}
        <form 
          onSubmit={handleSubmit}
          className="max-w-4xl mx-auto flex items-center bg-[#212121] border border-[#2d2d2d] rounded-xl focus-within:border-emerald-500/50 focus-within:ring-1 focus-within:ring-emerald-500/20 transition group"
        >
          <input
            ref={fileInputRef}
            type="file"
            accept={ACCEPTED}
            multiple
            className="hidden"
            onChange={(e) => {
              addFiles(e.target.files ? Array.from(e.target.files as FileList) : []);
              e.target.value = '';
            }}
          />
          <button
            type="button"
            onClick={() => fileInputRef.current?.click()}
            disabled={isLoading || isRecording}
            title="Attach images, PDF or audio (or drop them here)"
            className="ml-2 p-2 rounded-lg text-gray-400 hover:text-white hover:bg-[#2d2d2d] disabled:opacity-50 transition"
          >
            <Paperclip className="w-5 h-5" />
          </button>
          {isRecording ? (
            <div className="flex items-center gap-1 text-red-400" role="status">
              <button type="button" onClick={recorder.stop} title="Stop recording" className="p-2 rounded-lg hover:bg-[#2d2d2d] hover:text-white transition">
                <Square className="w-4 h-4 fill-current" />
              </button>
              <span className="text-xs font-mono tabular-nums animate-pulse">{formatDuration(recorder.seconds!)}</span>
              <button type="button" onClick={recorder.discard} title="Discard recording" className="p-2 rounded-lg text-gray-400 hover:bg-[#2d2d2d] hover:text-white transition">
                <Trash2 className="w-4 h-4" />
              </button>
            </div>
          ) : (
            <button
              type="button"
              onClick={() => { setAttachError(null); recorder.start(); }}
              disabled={isLoading}
              title="Record audio"
              className="p-2 rounded-lg text-gray-400 hover:text-white hover:bg-[#2d2d2d] disabled:opacity-50 transition"
            >
              <Mic className="w-5 h-5" />
            </button>
          )}
          <input 
            type="text" 
            onPaste={handlePaste}
            value={inputValue}
            onChange={(e) => setInputValue(e.target.value)}
            disabled={isLoading}
            placeholder={!currentThreadId ? "Type to start a new thread..." : "Enter your message..."}
            className="flex-1 bg-transparent px-3 py-4 outline-none text-sm placeholder-gray-500 disabled:opacity-50"
          />
          {isLoading ? (
            <button
              type="button"
              onClick={onStop}
              disabled={isStopping}
              title="Stop the answer (Esc)"
              className="px-5 py-2 mr-2 bg-red-600 hover:bg-red-500 disabled:bg-[#2d2d2d] disabled:text-gray-400 rounded-lg text-white font-semibold flex items-center space-x-2 transition-all active:scale-95 shadow-lg"
            >
              <span>{isStopping ? 'Stopping…' : 'Stop'}</span>
              <Square className="w-4 h-4 fill-current" />
            </button>
          ) : (
          <button 
            type="submit"
            disabled={!canSend}
            className="px-5 py-2 mr-2 bg-emerald-600 hover:bg-emerald-500 disabled:bg-[#2d2d2d] disabled:text-gray-600 rounded-lg text-white font-semibold flex items-center space-x-2 transition-all active:scale-95 shadow-lg"
          >
            <span>Run</span>
            <Send className="w-4 h-4" />
          </button>
          )}
        </form>
        <p className="mt-2 text-center text-[10px] text-gray-500">
          Assistant responses are generated by the model specified in config.
        </p>
      </div>
    </div>
  );
};

const MessageRoleIcon = ({ role }: { role: MessageRole }) => {
  switch (role) {
    case MessageRole.USER: return <div className="w-4 h-4 rounded-full bg-blue-500" />;
    case MessageRole.ASSISTANT: return <div className="w-4 h-4 rounded-full bg-emerald-500" />;
    default: return <Terminal className="w-4 h-4 text-orange-500" />;
  }
};

export default ChatContainer;
