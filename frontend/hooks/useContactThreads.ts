import { useEffect, useRef, useState } from 'react';
import { ChannelContact, Thread } from '../types';
import { apiService } from '../services/api';
import { ThreadChoices, chooseThread } from '../services/contacts';
import { toThreads } from '../services/mappers';

const textOf = (err: unknown, fallback: string) => (err instanceof Error && err.message ? err.message : fallback);

/** Contacts of a channel and the threads chosen for them, saved only with `save`. A null channel loads nothing. */
export function useContactThreads(channelId: string | null) {
  const [contacts, setContacts] = useState<ChannelContact[] | null>(null);
  const [threads, setThreads] = useState<Thread[]>([]);
  const [hasMore, setHasMore] = useState(false);
  const [choices, setChoices] = useState<ThreadChoices>({});
  const [error, setError] = useState<string | null>(null);
  const current = useRef(channelId);
  current.current = channelId;

  useEffect(() => {
    let left = false;
    setContacts(null);
    setHasMore(false);
    setChoices({});
    setError(null);
    if (!channelId) return;
    Promise.all([apiService.listChannelContacts(channelId), apiService.getThreadSummaries()])
      .then(([page, summaries]) => {
        if (left) return;
        setContacts(page.data);
        setHasMore(page.has_more);
        setThreads(toThreads(summaries));
      })
      .catch((err) => !left && setError(textOf(err, 'Failed to load the contacts.')));
    return () => {
      left = true;
    };
  }, [channelId]);

  const loadMore = async () => {
    if (!channelId || !contacts?.length) return;
    try {
      const page = await apiService.listChannelContacts(channelId, contacts[contacts.length - 1].id);
      if (current.current !== channelId) return;
      setContacts((prev) => [...(prev ?? []), ...page.data.filter((c) => !prev?.some((p) => p.id === c.id))]);
      setHasMore(page.has_more);
      setError(null);
    } catch (err) {
      if (current.current === channelId) setError(textOf(err, 'Failed to load the contacts.'));
    }
  };

  /** Stops at the first refusal, named after its contact; what was saved before it is kept. */
  const save = async () => {
    if (!channelId) return;
    for (const contact of contacts ?? []) {
      if (!(contact.id in choices)) continue;
      let saved: ChannelContact;
      try {
        saved = await apiService.setContactThread(channelId, contact.id, choices[contact.id]);
      } catch (err) {
        throw new Error(`${contact.name}: ${textOf(err, 'the thread could not be changed.')}`);
      }
      setContacts((prev) => prev?.map((c) => (c.id === saved.id ? saved : c)) ?? null);
      setChoices((prev) => chooseThread(prev, saved, saved.thread_id));
    }
  };

  return {
    contacts,
    threads,
    hasMore,
    choices,
    error,
    loadMore,
    save,
    choose: (contact: ChannelContact, threadId: string | null) => setChoices((prev) => chooseThread(prev, contact, threadId)),
  };
}

export type ContactThreadsState = ReturnType<typeof useContactThreads>;
