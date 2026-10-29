import { afterEach, describe, expect, it, vi } from 'vitest';
import { ApiError, apiService } from './api';

function answer(status: number, body?: unknown) {
  return vi.fn().mockImplementation(async () => new Response(body === undefined ? '' : JSON.stringify(body), { status }));
}

afterEach(() => vi.unstubAllGlobals());

describe('apiService', () => {
  it('calls the backend through /api on the same origin, without any API key', async () => {
    const fetchMock = answer(200, { type: 'message', content: 'oi' });
    vi.stubGlobal('fetch', fetchMock);

    await apiService.sendMessage('thread_1', 'hello');

    const [url, init] = fetchMock.mock.calls[0];
    expect(url).toBe('/api/chat');
    expect(init.method).toBe('POST');
    expect(init.headers).toEqual({ 'Content-Type': 'application/json' });
    expect(JSON.parse(init.body)).toEqual({ conversation_id: 'thread_1', prompt: 'hello' });
  });

  it('sends the tool_call_id with the tool result when it is known', async () => {
    const fetchMock = answer(200, { type: 'message', content: 'ok' });
    vi.stubGlobal('fetch', fetchMock);

    await apiService.sendToolResult('thread_1', 'get_order_status', 'shipped', 'call_1');
    await apiService.sendToolResult('thread_1', 'get_order_status', '');

    expect(JSON.parse(fetchMock.mock.calls[0][1].body)).toEqual({
      conversation_id: 'thread_1', tool_name: 'get_order_status', tool_output: 'shipped', tool_call_id: 'call_1',
    });
    expect(JSON.parse(fetchMock.mock.calls[1][1].body)).toEqual({
      conversation_id: 'thread_1', tool_name: 'get_order_status', tool_output: '',
    });
  });

  it('GET requests carry no body nor content type', async () => {
    const fetchMock = answer(200, ['thread_1']);
    vi.stubGlobal('fetch', fetchMock);

    expect(await apiService.getThreads()).toEqual(['thread_1']);
    expect(fetchMock.mock.calls[0][1]).toMatchObject({ method: 'GET', headers: undefined, body: undefined });
  });

  it('turns a backend error into an ApiError with its message', async () => {
    vi.stubGlobal('fetch', answer(404, { error: { message: "No thread found with id 'thread_x'.", code: 'not_found' } }));

    await expect(apiService.getThreadHistory('thread_x')).rejects.toEqual(new ApiError(404, "No thread found with id 'thread_x'."));
  });

  it('falls back to the HTTP status when the error has no JSON body', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response('<html>Bad gateway</html>', { status: 502 })));

    await expect(apiService.getTools()).rejects.toMatchObject({ status: 502, message: 'HTTP 502' });
  });

  it('reports an unreachable backend', async () => {
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new TypeError('Failed to fetch')));

    await expect(apiService.getModels()).rejects.toMatchObject({ status: 0, message: 'Backend unreachable. Is it running?' });
  });

  it('encodes path segments', async () => {
    const fetchMock = answer(200, { message: 'Tool deleted' });
    vi.stubGlobal('fetch', fetchMock);

    await apiService.deleteTool('get weather');

    expect(fetchMock.mock.calls[0][0]).toBe('/api/tools/get%20weather');
  });
});
