import { afterEach, describe, expect, it, vi } from 'vitest';
import { ApiError, StreamError, apiService, isLoginRequired, statusMessage } from './api';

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

  it('lists the API runs with the assistant, the key and the cursor', async () => {
    const fetchMock = answer(200, { data: [], last_id: null, has_more: false });
    vi.stubGlobal('fetch', fetchMock);

    await apiService.listApiRuns();
    await apiService.listApiRuns('asst_1', '3f9a0c2b7d41', 'run_9');

    expect(fetchMock.mock.calls[0][0]).toBe('/api/api-runs?limit=50');
    expect(fetchMock.mock.calls[1][0]).toBe('/api/api-runs?limit=50&assistant_id=asst_1&caller=3f9a0c2b7d41&before=run_9');
  });

  it('reads the calls of an API run', async () => {
    const fetchMock = answer(200, { data: [] });
    vi.stubGlobal('fetch', fetchMock);

    await apiService.listApiRunCalls('run_9');

    expect(fetchMock.mock.calls[0][0]).toBe('/api/api-runs/run_9/calls');
  });

  it('reads the timeline of an API run', async () => {
    const fetchMock = answer(200, { run_id: 'run_9', start: null, end: null, calls: [], server: [] });
    vi.stubGlobal('fetch', fetchMock);

    await apiService.getApiRunTimeline('run_9');

    expect(fetchMock.mock.calls[0][0]).toBe('/api/api-runs/run_9/timeline');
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
    const fetchMock = answer(200, [{ conversation_id: 'thread_1' }]);
    vi.stubGlobal('fetch', fetchMock);

    expect(await apiService.getThreadSummaries()).toEqual([{ conversation_id: 'thread_1' }]);
    expect(fetchMock.mock.calls[0][0]).toBe('/api/threads/summaries');
    expect(fetchMock.mock.calls[0][1]).toMatchObject({ method: 'GET', headers: undefined, body: undefined });
  });

  it('sends images only when the message has some', async () => {
    const fetchMock = answer(200, { type: 'message', content: 'ok' });
    vi.stubGlobal('fetch', fetchMock);

    await apiService.sendMessage('thread_1', 'o que é isto?', null, { images: ['data:image/png;base64,AAA'] });
    await apiService.sendMessage('thread_1', 'oi', null);

    expect(JSON.parse(fetchMock.mock.calls[0][1].body)).toEqual({
      conversation_id: 'thread_1', prompt: 'o que é isto?', images: ['data:image/png;base64,AAA'],
    });
    expect(JSON.parse(fetchMock.mock.calls[1][1].body)).toEqual({ conversation_id: 'thread_1', prompt: 'oi' });
  });

  it('sends the assistant of the message to /chat, and nothing when there is none', async () => {
    const fetchMock = answer(200, { type: 'message', content: 'oi' });
    vi.stubGlobal('fetch', fetchMock);

    await apiService.sendMessage('thread_1', 'hello', 'asst_1');
    await apiService.sendMessage('thread_1', 'hello', null);

    expect(JSON.parse(fetchMock.mock.calls[0][1].body)).toEqual({ conversation_id: 'thread_1', prompt: 'hello', assistant_id: 'asst_1' });
    expect(JSON.parse(fetchMock.mock.calls[1][1].body)).toEqual({ conversation_id: 'thread_1', prompt: 'hello' });
  });

  it('turns a backend error into an ApiError with its message', async () => {
    vi.stubGlobal('fetch', answer(404, { error: { message: "No thread found with id 'thread_x'.", code: 'not_found' } }));

    await expect(apiService.getThreadHistory('thread_x')).rejects.toEqual(new ApiError(404, "No thread found with id 'thread_x'."));
  });

  it('explains an error without a JSON body by its status', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response('<html>Bad gateway</html>', { status: 502 })));

    await expect(apiService.getTools()).rejects.toMatchObject({ status: 502, message: statusMessage(502) });
  });

  it('says the backend did not answer for an empty 5xx, and names the key for 401', () => {
    expect(statusMessage(500)).toBe('The backend did not answer (HTTP 500). Check that it is running and that the playground can reach it.');
    expect(statusMessage(504)).toContain('did not answer (HTTP 504)');
    expect(statusMessage(401)).toContain('AGENT_PLAYGROUND_KEY');
    expect(statusMessage(418)).toBe('The backend answered HTTP 418 without details.');
  });

  it('reports an unreachable backend', async () => {
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new TypeError('Failed to fetch')));

    await expect(apiService.listModels()).rejects.toMatchObject({ status: 0, message: 'Backend unreachable. Is it running?' });
  });

  it('lists the models of GET /v1/models', async () => {
    const model = { id: 'openrouter:google/gemini-3-flash-preview', object: 'model', created: 0, owned_by: 'openrouter',
      display_name: 'Gemini 3 Flash Preview', context_window: 1048576, favorite: false };
    const fetchMock = answer(200, { object: 'list', data: [model] });
    vi.stubGlobal('fetch', fetchMock);

    await expect(apiService.listModels()).resolves.toEqual([model]);
    expect(fetchMock.mock.calls[0][0]).toBe('/api/v1/models');
  });

  it('encodes path segments', async () => {
    const fetchMock = answer(200, { message: 'Tool deleted' });
    vi.stubGlobal('fetch', fetchMock);

    await apiService.deleteTool('get weather');

    expect(fetchMock.mock.calls[0][0]).toBe('/api/tools/get%20weather');
  });

  it('lists every assistant, following after while has_more', async () => {
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce(new Response(JSON.stringify({ object: 'list', data: [{ id: 'asst_3' }, { id: 'asst_2' }], first_id: 'asst_3', last_id: 'asst_2', has_more: true })))
      .mockResolvedValueOnce(new Response(JSON.stringify({ object: 'list', data: [{ id: 'asst_1' }], first_id: 'asst_1', last_id: 'asst_1', has_more: false })));
    vi.stubGlobal('fetch', fetchMock);

    const assistants = await apiService.listAssistants();

    expect(assistants.map((a) => a.id)).toEqual(['asst_3', 'asst_2', 'asst_1']);
    expect(fetchMock.mock.calls.map(([url]) => url)).toEqual([
      '/api/v1/assistants?limit=100&order=desc',
      '/api/v1/assistants?limit=100&order=desc&after=asst_2',
    ]);
  });

  it('stops listing when the cursor repeats', async () => {
    const fetchMock = vi.fn().mockImplementation(
      async () => new Response(JSON.stringify({ object: 'list', data: [{ id: 'asst_1' }], last_id: 'asst_1', has_more: true })),
    );
    vi.stubGlobal('fetch', fetchMock);

    await apiService.listAssistants();

    expect(fetchMock).toHaveBeenCalledTimes(2);
  });

  it('reads one assistant and reports a /v1 404 with its message', async () => {
    const fetchMock = answer(404, { error: { message: "No assistant found with id 'asst_x'.", type: 'invalid_request_error', param: null, code: null } });
    vi.stubGlobal('fetch', fetchMock);

    const error = await apiService.getAssistant('asst_x').catch((e) => e);

    expect(fetchMock.mock.calls[0][0]).toBe('/api/v1/assistants/asst_x');
    expect(error).toBeInstanceOf(ApiError);
    expect(error).toMatchObject({ status: 404, message: "No assistant found with id 'asst_x'." });
  });

  it('creates, updates and deletes assistants through /v1', async () => {
    const fetchMock = answer(200, { id: 'asst_1' });
    vi.stubGlobal('fetch', fetchMock);

    await apiService.createAssistant({ name: 'W', model: 'openai:gpt-5.4-mini' });
    await apiService.updateAssistant('asst_1', { instructions: 'new' });
    await apiService.deleteAssistant('asst_1');

    const calls = fetchMock.mock.calls.map(([url, init]) => [url, init.method, init.body && JSON.parse(init.body)]);
    expect(calls).toEqual([
      ['/api/v1/assistants', 'POST', { name: 'W', model: 'openai:gpt-5.4-mini' }],
      ['/api/v1/assistants/asst_1', 'POST', { instructions: 'new' }],
      ['/api/v1/assistants/asst_1', 'DELETE', undefined],
    ]);
  });

  it('asks the backend to generate a tool, leaving the model to it', async () => {
    const fetchMock = answer(200, { name: 'get_order_status', description: 'Status', parameters: { type: 'object' } });
    vi.stubGlobal('fetch', fetchMock);

    const tool = await apiService.generateTool('status do pedido');

    expect(tool.name).toBe('get_order_status');
    expect(fetchMock.mock.calls.map(([url, init]: any[]) => [url, init.method, JSON.parse(init.body)])).toEqual([
      ['/api/tools/generate', 'POST', { description: 'status do pedido' }],
    ]);
  });

  it('turns a failed generation into an ApiError with the backend message', async () => {
    vi.stubGlobal('fetch', answer(502, { error: { message: 'The model did not return a valid tool: x', code: 'server_error' } }));

    await expect(apiService.generateTool('x')).rejects.toThrow('The model did not return a valid tool: x');
  });

  describe('streaming', () => {
    function sse(...events: string[]) {
      return vi.fn().mockImplementation(async () => new Response(events.join(''), {
        status: 200, headers: { 'Content-Type': 'text/event-stream' },
      }));
    }

    it('sends stream: true and gives each piece, then resolves with the final message', async () => {
      const fetchMock = sse('event: delta\ndata: {"content":"Olá "}\n\n', 'event: delta\ndata: {"content":"mundo"}\n\n',
        'event: message\ndata: {"type":"message","content":"Olá mundo","metadata":{"ttft_ms":5}}\n\n');
      vi.stubGlobal('fetch', fetchMock);
      const pieces: string[] = [];

      const reply = await apiService.sendMessageStream('thread_1', 'oi', 'asst_1', (text) => pieces.push(text));

      expect(JSON.parse(fetchMock.mock.calls[0][1].body)).toEqual({
        conversation_id: 'thread_1', prompt: 'oi', assistant_id: 'asst_1', stream: true,
      });
      expect(pieces).toEqual(['Olá ', 'mundo']);
      expect(reply).toEqual({ type: 'message', content: 'Olá mundo', metadata: { ttft_ms: 5 } });
    });

    it('streams a message with images in the images field', async () => {
      const fetchMock = sse('event: message\ndata: {"type":"message","content":"Um gato."}\n\n');
      vi.stubGlobal('fetch', fetchMock);

      await apiService.sendMessageStream('thread_1', '', null, () => {}, undefined, { images: ['data:image/png;base64,AAA'] });

      expect(JSON.parse(fetchMock.mock.calls[0][1].body)).toEqual({
        conversation_id: 'thread_1', prompt: '', images: ['data:image/png;base64,AAA'], stream: true,
      });
    });

    it('resolves with a tool_call and streams the tool result too', async () => {
      vi.stubGlobal('fetch', sse('event: tool_call\ndata: {"type":"tool_call","tool":"t","tool_call_id":"call_1"}\n\n'));
      expect(await apiService.sendMessageStream('thread_1', 'oi', null, () => {})).toMatchObject({ type: 'tool_call', tool: 't' });

      const fetchMock = sse('event: message\ndata: {"type":"message","content":"ok"}\n\n');
      vi.stubGlobal('fetch', fetchMock);
      await apiService.sendToolResultStream('thread_1', 't', 'shipped', 'call_1', () => {});
      expect(fetchMock.mock.calls[0][0]).toBe('/api/tools/result');
      expect(JSON.parse(fetchMock.mock.calls[0][1].body)).toEqual({
        conversation_id: 'thread_1', tool_name: 't', tool_output: 'shipped', tool_call_id: 'call_1', stream: true,
      });
    });

    it('rejects with StreamError on an error event, after the pieces already given', async () => {
      vi.stubGlobal('fetch', sse('event: delta\ndata: {"content":"meio "}\n\n',
        'event: error\ndata: {"code":"timeout","message":"The model took too long."}\n\n'));
      const pieces: string[] = [];

      const failure = await apiService.sendMessageStream('thread_1', 'oi', null, (t) => pieces.push(t)).catch((e) => e);

      expect(pieces).toEqual(['meio ']);
      expect(failure).toBeInstanceOf(StreamError);
      expect(failure.code).toBe('timeout');
      expect(failure.message).toBe('The model took too long.');
    });

    it('an error before the stream is the usual ApiError', async () => {
      vi.stubGlobal('fetch', answer(404, { error: { message: 'No thread found', code: 'not_found' } }));

      const failure = await apiService.sendMessageStream('thread_x', 'oi', null, () => {}).catch((e) => e);

      expect(failure).toBeInstanceOf(ApiError);
      expect(failure).not.toBeInstanceOf(StreamError);
      expect(failure.status).toBe(404);
      expect(failure.message).toBe('No thread found');
    });

    it('passes the abort signal to fetch', async () => {
      const fetchMock = sse('event: message\ndata: {"type":"message","content":"ok"}\n\n');
      vi.stubGlobal('fetch', fetchMock);
      const controller = new AbortController();

      await apiService.sendMessageStream('thread_1', 'oi', null, () => {}, controller.signal);

      expect(fetchMock.mock.calls[0][1].signal).toBe(controller.signal);
    });
  });
});

describe('isLoginRequired', () => {
  it('is the 401 of nginx when the session of the login page ended', () => {
    expect(isLoginRequired(401, { error: { code: 'login_required' } })).toBe(true);
    expect(isLoginRequired(401, { error: { code: 'invalid_api_key' } })).toBe(false);
    expect(isLoginRequired(403, { error: { code: 'login_required' } })).toBe(false);
    expect(isLoginRequired(401, undefined)).toBe(false);
  });
  it('lists, saves and removes provider keys, sending the key only in the PUT body', async () => {
    const fetchMock = vi.fn()
      .mockResolvedValueOnce(new Response(JSON.stringify({ object: 'list', data: [{ id: 'openai', source: 'none', masked_key: null }] }), { status: 200 }))
      .mockResolvedValueOnce(new Response(JSON.stringify({ id: 'openai', source: 'stored', masked_key: 'sk-test…WXYZ' }), { status: 200 }))
      .mockResolvedValueOnce(new Response(JSON.stringify({ id: 'openai', source: 'none', masked_key: null }), { status: 200 }));
    vi.stubGlobal('fetch', fetchMock);

    expect(await apiService.listProviderKeys()).toEqual([{ id: 'openai', source: 'none', masked_key: null }]);
    expect((await apiService.saveProviderKey('openai', 'sk-test-key')).masked_key).toBe('sk-test…WXYZ');
    expect((await apiService.removeProviderKey('openai')).source).toBe('none');

    expect(fetchMock.mock.calls.map(([url, init]) => [init.method, url])).toEqual([
      ['GET', '/api/providers'],
      ['PUT', '/api/providers/openai/key'],
      ['DELETE', '/api/providers/openai/key'],
    ]);
    expect(JSON.parse(fetchMock.mock.calls[1][1].body)).toEqual({ api_key: 'sk-test-key' });
    expect(fetchMock.mock.calls[1][0]).not.toContain('sk-test-key');
  });

  it('reads the backend version', async () => {
    const fetchMock = vi.fn().mockResolvedValueOnce(
      new Response(JSON.stringify({ version: '0.1.0', built_at: '2026-12-22T18:40:00Z' }), { status: 200 }));
    vi.stubGlobal('fetch', fetchMock);

    expect(await apiService.getVersion()).toEqual({ version: '0.1.0', built_at: '2026-12-22T18:40:00Z' });
    expect(fetchMock.mock.calls[0][0]).toBe('/api/version');
  });

  it('turns a key set by an environment variable into a conflict error with its message', async () => {
    vi.stubGlobal('fetch', answer(409, { error: { message: "The key of 'openai' comes from an environment variable; change it there.", code: 'conflict' } }));

    await expect(apiService.saveProviderKey('openai', 'sk-test-key')).rejects.toThrow(/environment variable/);
  });
});
