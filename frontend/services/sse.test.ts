import { describe, expect, it } from 'vitest';
import { parseEvent, readSse, type SseEvent } from './sse';

/** A body delivered in exactly these network chunks. */
function body(...chunks: string[]): ReadableStream<Uint8Array> {
  const encoder = new TextEncoder();
  return new ReadableStream({
    start(controller) {
      chunks.forEach((chunk) => controller.enqueue(encoder.encode(chunk)));
      controller.close();
    },
  });
}

async function read(...chunks: string[]): Promise<SseEvent[]> {
  const events: SseEvent[] = [];
  await readSse(body(...chunks), (event) => events.push(event));
  return events;
}

describe('readSse', () => {
  it('reads events in order, with JSON data', async () => {
    expect(await read('event: delta\ndata: {"content":"Olá "}\n\nevent: delta\ndata: {"content":"mundo"}\n\n'
      + 'event: message\ndata: {"type":"message","content":"Olá mundo"}\n\n')).toEqual([
      { event: 'delta', data: { content: 'Olá ' } },
      { event: 'delta', data: { content: 'mundo' } },
      { event: 'message', data: { type: 'message', content: 'Olá mundo' } },
    ]);
  });

  it('joins an event cut anywhere by the network, even inside a multi-byte character', async () => {
    const whole = 'event: delta\ndata: {"content":"ação"}\n\n';
    const bytes = new TextEncoder().encode(whole);
    const cut = bytes.indexOf(0xc3) + 1; // inside "ç"
    const events: SseEvent[] = [];
    await readSse(new ReadableStream({
      start(controller) {
        controller.enqueue(bytes.slice(0, 5));
        controller.enqueue(bytes.slice(5, cut));
        controller.enqueue(bytes.slice(cut));
        controller.close();
      },
    }), (event) => events.push(event));

    expect(events).toEqual([{ event: 'delta', data: { content: 'ação' } }]);
  });

  it('handles several events in one chunk, CRLF line ends and a last event without blank line', async () => {
    expect(await read('event: delta\r\ndata: {"content":"a"}\r\n\r\nevent: delta\ndata: {"content":"b"}\n\nevent: error\ndata: {"code":"timeout"}'))
      .toEqual([
        { event: 'delta', data: { content: 'a' } },
        { event: 'delta', data: { content: 'b' } },
        { event: 'error', data: { code: 'timeout' } },
      ]);
  });

  it('parses one block, defaulting the event name and keeping non-JSON data as text', () => {
    expect(parseEvent('data: {"x":1}')).toEqual({ event: 'message', data: { x: 1 } });
    expect(parseEvent('event: note\ndata: line 1\ndata: line 2')).toEqual({ event: 'note', data: 'line 1\nline 2' });
    expect(parseEvent(': comment only')).toBeNull();
  });
});
