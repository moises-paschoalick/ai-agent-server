import React from 'react';
import { MessageSquarePlus, X } from 'lucide-react';

interface NewChatNoticeProps {
  assistantName: string;
  onNewChat: () => void;
  onClose: () => void;
}

/**
 * After the instructions of an assistant change: the model also follows the conversation it gets, so a long thread with
 * answers in the old style can keep that style. Testing in a new conversation shows what the instructions do.
 */
const NewChatNotice: React.FC<NewChatNoticeProps> = ({ assistantName, onNewChat, onClose }) => (
  <div role="status" className="fixed bottom-4 right-4 z-50 max-w-md rounded-lg border border-amber-500/40 bg-[#1c1708] px-4 py-3 shadow-2xl shadow-black/50">
    <div className="flex items-start gap-3">
      <div className="flex-1 text-sm text-amber-100">
        <p className="font-medium">Instructions of {assistantName} saved</p>
        <p className="mt-1 text-xs text-amber-200/80">
          They apply from the next message, but the model also follows this conversation: answers given in the old way can keep
          coming back. Test the change in a new chat. Channel contacts keep their threads; start a new one in a channel's 2. Run.
        </p>
        <button onClick={onNewChat}
                className="mt-2 inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium rounded-md border border-amber-500/60 bg-amber-500/15 text-amber-100 hover:bg-amber-500/25">
          <MessageSquarePlus className="w-3.5 h-3.5" />New chat
        </button>
      </div>
      <button onClick={onClose} aria-label="Close message" className="text-amber-300/70 hover:text-white"><X className="w-4 h-4" /></button>
    </div>
  </div>
);

export default NewChatNotice;
