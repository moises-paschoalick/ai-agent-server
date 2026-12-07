import { ChannelContact, Thread } from '../types';

/** Threads chosen in the form and not saved yet, by contact id; null starts a new one. */
export type ThreadChoices = Record<string, string | null>;

export interface ThreadOption {
  thread: Thread;
  /** Name of the other contact that uses the thread, which cannot be chosen; null when it can. */
  takenBy: string | null;
}

/** Choosing the thread the contact already has is no change. */
export function chooseThread(choices: ThreadChoices, contact: ChannelContact, threadId: string | null): ThreadChoices {
  const { [contact.id]: _, ...others } = choices;
  return threadId === contact.thread_id ? others : { ...others, [contact.id]: threadId };
}

export const chosenThread = (choices: ThreadChoices, contact: ChannelContact): string | null =>
  contact.id in choices ? choices[contact.id] : contact.thread_id;

/** Threads for a contact, latest activity first. The query matches the title or the id, ignoring case. */
export function threadOptions(
  threads: Thread[],
  channelId: string,
  contact: ChannelContact,
  contacts: ChannelContact[],
  choices: ThreadChoices,
  query = '',
): ThreadOption[] {
  const q = query.trim().toLowerCase();
  const takenBy = (t: Thread) => {
    const { contact: user } = t;
    if (user && !(user.channel_id === channelId && user.id === contact.id)) return user.name;
    return contacts.find((c) => c.id !== contact.id && choices[c.id] === t.conversation_id)?.name ?? null;
  };
  return threads
    .filter((t) => !q || t.conversation_id.toLowerCase().includes(q) || (t.title ?? '').toLowerCase().includes(q))
    .sort((a, b) => b.lastActivityAt - a.lastActivityAt)
    .map((thread) => ({ thread, takenBy: takenBy(thread) }));
}
