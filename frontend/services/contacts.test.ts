import { describe, expect, it } from 'vitest';
import { chooseThread, chosenThread, threadOptions } from './contacts';
import { toThreads } from './mappers';

const ana = { id: '7', name: 'Ana', thread_id: 'thread_a' };
const bia = { id: '8', name: 'Bia', thread_id: 'thread_b' };
const threads = toThreads([
  { conversation_id: 'thread_a', title: 'oi', last_activity_at: 1, contact: { channel_id: 'chn_1', id: '7', name: 'Ana' } },
  { conversation_id: 'thread_b', title: 'bom dia', last_activity_at: 3, contact: { channel_id: 'chn_1', id: '8', name: 'Bia' } },
  { conversation_id: 'thread_c', title: 'Nota fiscal', last_activity_at: 2, contact: null },
  { conversation_id: 'thread_d', title: null, last_activity_at: 4, contact: { channel_id: 'chn_2', id: '7', name: 'Ana' } },
]);
const options = (choices = {}, query = '') =>
  threadOptions(threads, 'chn_1', ana, [ana, bia], choices, query).map((o) => [o.thread.conversation_id, o.takenBy]);

describe('threads of a contact', () => {
  it('blocks the ones used by another contact, and by the same person in another channel', () => {
    expect(options()).toEqual([['thread_d', 'Ana'], ['thread_b', 'Bia'], ['thread_c', null], ['thread_a', null]]);
  });

  it('blocks the one just chosen for another contact', () => {
    expect(options({ 8: 'thread_c' })).toContainEqual(['thread_c', 'Bia']);
    expect(options({ 7: 'thread_c' })).toContainEqual(['thread_c', null]);
  });

  it('searches by title and id', () => {
    expect(options({}, 'NOTA')).toEqual([['thread_c', null]]);
    expect(options({}, 'thread_a')).toEqual([['thread_a', null]]);
  });

  it('keeps only real changes', () => {
    const changed = chooseThread({}, ana, 'thread_c');
    expect(changed).toEqual({ 7: 'thread_c' });
    expect(chosenThread(changed, ana)).toBe('thread_c');
    expect(chosenThread(chooseThread(changed, ana, null), ana)).toBeNull();
    expect(chooseThread(changed, ana, 'thread_a')).toEqual({});
    expect(chosenThread({}, ana)).toBe('thread_a');
  });
});
