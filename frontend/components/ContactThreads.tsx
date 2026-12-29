import React, { useState } from 'react';
import { Check, ChevronDown, ExternalLink, Plus, Search } from 'lucide-react';
import { AssistantSummary, ChannelContact } from '../types';
import { ContactThreadsState } from '../hooks/useContactThreads';
import { chosenThread, threadOptions } from '../services/contacts';
import { shortId, timeAgo } from '../services/mappers';

interface ContactThreadsProps {
  channelId: string;
  state: ContactThreadsState;
  assistants: AssistantSummary[];
  /** The assistant was changed in the form: saving it starts a new thread with everyone. */
  disabled: boolean;
  onOpenThread: (threadId: string) => void;
}

/** The thread of each contact, to go on with another one or to start a new one. */
const ContactThreads: React.FC<ContactThreadsProps> = ({ channelId, state, assistants, disabled, onOpenThread }) => {
  const { contacts, threads, choices } = state;
  const [openId, setOpenId] = useState<string | null>(null);

  const titleOf = (threadId: string | null) =>
    threadId === null ? 'New thread on the next message' : threads.find((t) => t.conversation_id === threadId)?.name ?? shortId(threadId);

  return (
    <section aria-label="Conversations">
      <h3 className="text-xs font-semibold text-gray-400 uppercase tracking-wider mb-1">Conversations</h3>
      <p className="text-xs text-gray-500 mb-2">
        The thread of each contact, from the next message on. The assistant knows only what is in it, not everything the contact sees in the app.
      </p>
      {disabled ? (
        <p className="text-xs text-amber-400">Each contact starts a new conversation with the new assistant. Save it before choosing threads.</p>
      ) : (
        <>
          {state.error && <p role="alert" className="text-xs text-red-400 mb-2">{state.error}</p>}
          {!contacts && !state.error && <p className="text-xs text-gray-500">Loading...</p>}
          {contacts?.length === 0 && <p className="text-xs text-gray-500">Nobody wrote to the channel yet. A contact shows up here after the first message.</p>}
          <ul className="space-y-2">
            {contacts?.map((contact) => {
              const chosen = chosenThread(choices, contact);
              const isOpen = openId === contact.id;
              return (
                <li key={contact.id} className="rounded-md border border-[#2d2d2d] bg-[#191919] p-2">
                  <div className="flex items-center gap-3">
                    <span className="w-32 shrink-0 min-w-0" title={`Contact id ${contact.id}`}>
                      <span className="block text-sm text-gray-200 truncate">{contact.name}</span>
                      <span className="block text-[10px] text-gray-500 truncate">{contact.id}</span>
                    </span>
                    <button
                      type="button"
                      aria-expanded={isOpen}
                      aria-label={`Thread of ${contact.name}: ${titleOf(chosen)}`}
                      onClick={() => setOpenId(isOpen ? null : contact.id)}
                      className={`flex-1 min-w-0 flex items-center gap-2 bg-[#212121] border rounded-md px-3 py-2 text-sm text-left ${contact.id in choices ? 'border-emerald-500/60' : 'border-[#2d2d2d]'}`}
                    >
                      <span className={`flex-1 truncate ${chosen === null ? 'text-gray-400 italic' : ''}`}>{titleOf(chosen)}</span>
                      <ChevronDown className={`w-4 h-4 shrink-0 text-gray-500 transition ${isOpen ? 'rotate-180' : ''}`} />
                    </button>
                    <button
                      type="button"
                      disabled={contact.thread_id === null}
                      onClick={() => onOpenThread(contact.thread_id!)}
                      title="Open the current thread in the chat"
                      aria-label={`Open the current thread of ${contact.name}`}
                      className="p-2 rounded-md text-gray-400 hover:text-white hover:bg-[#2d2d2d] disabled:opacity-30 disabled:pointer-events-none"
                    >
                      <ExternalLink className="w-4 h-4" />
                    </button>
                  </div>
                  {isOpen && (
                    <ThreadChoice
                      channelId={channelId}
                      state={state}
                      contact={contact}
                      assistants={assistants}
                      onClose={() => setOpenId(null)}
                    />
                  )}
                </li>
              );
            })}
          </ul>
          {state.hasMore && (
            <button type="button" onClick={state.loadMore} className="mt-2 text-xs text-emerald-400 hover:text-emerald-300">Load more contacts</button>
          )}
          {Object.values(choices).some((threadId) => threadId !== null) && (
            <p className="text-xs text-amber-400 mt-2">The contact can be told anything that is in the chosen thread, including its files.</p>
          )}
        </>
      )}
    </section>
  );
};

const ThreadChoice: React.FC<{
  channelId: string;
  state: ContactThreadsState;
  contact: ChannelContact;
  assistants: AssistantSummary[];
  onClose: () => void;
}> = ({ channelId, state, contact, assistants, onClose }) => {
  const [query, setQuery] = useState('');
  const options = threadOptions(state.threads, channelId, contact, state.contacts ?? [], state.choices, query);
  const chosen = chosenThread(state.choices, contact);
  const assistantName = (id: string | null) => (id === null ? 'No assistant' : assistants.find((a) => a.id === id)?.name ?? id);
  const pick = (threadId: string | null) => {
    state.choose(contact, threadId);
    onClose();
  };
  const row = 'w-full flex items-center gap-2 px-2 py-1.5 rounded-md text-sm text-left hover:bg-[#2a2a2a] disabled:opacity-40 disabled:pointer-events-none';

  return (
    <div
      className="mt-2 border-t border-[#2d2d2d] pt-2"
      onKeyDown={(e) => {
        if (e.key === 'Escape') {
          e.stopPropagation(); // closes only the list, not the form
          onClose();
        }
      }}
    >
      <div className="flex items-center gap-2 bg-[#212121] border border-[#2d2d2d] rounded-md px-2 mb-1">
        <Search className="w-4 h-4 text-gray-500 shrink-0" />
        <input
          autoFocus
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          onKeyDown={(e) => e.key === 'Enter' && e.preventDefault()}
          placeholder="Search by title or id"
          aria-label="Search threads"
          className="flex-1 bg-transparent py-1.5 text-sm outline-none"
        />
      </div>
      <div className="max-h-56 overflow-y-auto">
        <button type="button" onClick={() => pick(null)} aria-pressed={chosen === null} className={`${row} text-emerald-400`}>
          <Plus className="w-4 h-4 shrink-0" />
          <span className="flex-1">Start a new thread</span>
          {chosen === null && <Check className="w-4 h-4 shrink-0" />}
        </button>
        {options.map(({ thread, takenBy }) => (
          <button
            key={thread.conversation_id}
            type="button"
            disabled={takenBy !== null}
            aria-pressed={chosen === thread.conversation_id}
            title={thread.conversation_id}
            onClick={() => pick(thread.conversation_id)}
            className={`${row} text-gray-300`}
          >
            <span className="flex-1 min-w-0">
              <span className="block truncate">{thread.name}</span>
              <span className="block text-[11px] text-gray-500 truncate">
                {takenBy !== null ? `Used by ${takenBy}` : `${assistantName(thread.assistantId)} · ${timeAgo(thread.lastActivityAt)}`}
              </span>
            </span>
            {chosen === thread.conversation_id && <Check className="w-4 h-4 shrink-0 text-emerald-400" />}
          </button>
        ))}
        {options.length === 0 && <p className="text-xs text-gray-500 px-2 py-1.5">No threads match.</p>}
      </div>
    </div>
  );
};

export default ContactThreads;
