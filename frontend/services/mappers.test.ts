import { describe, expect, it } from 'vitest';
import {
  appendTool,
  paramOptions,
  TEMPERATURE_VALUES,
  checkImage,
  applyDelta,
  declaredSystemTools,
  fromAssistantForm,
  groupThreads,
  filterModels,
  formatContext,
  mediaSrc,
  mergeHistory,
  replyImages,
  declaresClientTools,
  drawsImages,
  noToolsNotice,
  takesNoTools,
  refusesSampling,
  inCategory,
  modelCategories,
  modelPage,
  modelSections,
  providerSite,
  sortModels,
  formatPrice,
  embeddingUse,
  formatCost,
  formatTokens,
  startOfToday,
  isFree,
  modelFromId,
  modelOptions,
  shortId,
  timeAgo,
  toAssistantDetail,
  toAssistantForm,
  toAssistantSummary,
  toAssistantTool,
  toAssistantToolDefinitions,
  toThreads,
  toTools,
  failStream,
  finishStream,
  incompleteLabel,
  toMessages,
  toggleSystemTool,
} from './mappers';
import { Message, MessageRole, Thread } from '../types';

describe('mappers', () => {
  it('thread summaries: seconds become ms and the name falls back to the short id', () => {
    expect(
      toThreads([
        { conversation_id: 'thread_abcdefghijklmnopqrstuvwx', created_at: 10, assistant_id: 'asst_1', title: 'oi', message_count: 2, last_activity_at: 20, contact: { channel_id: 'chn_1', id: '7', name: 'Ana' } },
        { conversation_id: 'thread_b', created_at: 5, assistant_id: null, title: null, message_count: 0, last_activity_at: 5 },
      ]),
    ).toEqual([
      { conversation_id: 'thread_abcdefghijklmnopqrstuvwx', name: 'oi', title: 'oi', assistantId: 'asst_1', messageCount: 2, createdAt: 10000, lastActivityAt: 20000, contact: { channel_id: 'chn_1', id: '7', name: 'Ana' } },
      { conversation_id: 'thread_b', name: 'b', title: null, assistantId: null, messageCount: 0, createdAt: 5000, lastActivityAt: 5000, contact: null },
    ]);
    expect(shortId('thread_abcdefghijklmnopqrstuvwx')).toBe('abcd…uvwx');
  });

  const thread = (id: string, assistantId: string | null, title: string | null, at: number): Thread => ({
    conversation_id: id, name: title ?? id, title, assistantId, messageCount: 1, createdAt: 0, lastActivityAt: at, contact: null,
  });

  it('groups threads: selected assistant first, then by recent activity, no assistant last', () => {
    const threads = [
      thread('thread_1', null, 'solta', 900),
      thread('thread_2', 'asst_w', 'qual o tempo em Campinas?', 500),
      thread('thread_3', 'asst_t', 'teste', 100),
      thread('thread_4', 'asst_w', 'e amanhã?', 800),
      thread('thread_5', 'asst_gone', 'antiga', 50),
    ];
    const assistants = [{ id: 'asst_w', name: 'Weather' }, { id: 'asst_t', name: 'Teste' }];

    const groups = groupThreads(threads, assistants, 'asst_t');
    expect(groups.map((g) => g.label)).toEqual(['Teste', 'Weather', 'asst_gone', 'No assistant']);
    expect(groups[1].threads.map((t) => t.conversation_id)).toEqual(['thread_4', 'thread_2']);

    expect(groupThreads(threads, assistants, null).map((g) => g.label)).toEqual(['Weather', 'Teste', 'asst_gone', 'No assistant']);
  });

  it('searches title and id ignoring case and drops empty groups', () => {
    const threads = [thread('thread_2', 'asst_w', 'Qual o tempo em CAMPINAS?', 500), thread('thread_xyz', null, null, 10)];
    const assistants = [{ id: 'asst_w', name: 'Weather' }];

    expect(groupThreads(threads, assistants, null, 'campinas').map((g) => g.label)).toEqual(['Weather']);
    expect(groupThreads(threads, assistants, null, 'XYZ').map((g) => g.label)).toEqual(['No assistant']);
    expect(groupThreads(threads, assistants, null, 'nada')).toEqual([]);
  });

  it('time since the last activity', () => {
    const now = 10 * 24 * 3600_000;
    expect(timeAgo(now - 30_000, now)).toBe('now');
    expect(timeAgo(now - 5 * 60_000, now)).toBe('5 min');
    expect(timeAgo(now - 3 * 3600_000, now)).toBe('3 h');
    expect(timeAgo(now - 2 * 24 * 3600_000, now)).toBe('2 d');
  });

  it('system tools are recognized by kind', () => {
    const tools = toTools([
      { name: 'get_current_datetime', description: 'Now', parameters: { type: 'object' }, strict: false, kind: 'system' },
      { name: 'get_order_status', description: null, parameters: null, strict: false, kind: 'dynamic' },
    ]);

    expect(tools[0]).toMatchObject({ id: 'get_current_datetime', is_system: true });
    expect(JSON.parse(tools[0].inputStructure)).toEqual({ type: 'object' });
    expect(tools[1]).toMatchObject({ name: 'get_order_status', description: '', is_system: false, inputStructure: '{}' });
  });

  const model = (id: string, owned_by: string, favorite = false, display_name: string | null = null) =>
    ({ id, owned_by, display_name, context_window: null, favorite });
  const mini = model('openai:gpt-5.4-mini', 'openai', true);
  const fast = model('fast', 'alias', true, 'openrouter:google/gemini-3-flash-preview');
  const gemini = model('openrouter:google/gemini-3-flash-preview', 'openrouter', false, 'Google: Gemini 3 Flash Preview');
  const llama = model('openrouter:meta-llama/llama-3.3-70b-instruct:free', 'openrouter');
  const gpt55 = model('openai:gpt-5.5', 'openai');

  it('the current model is offered even when it is not listed', () => {
    expect(modelOptions([mini, fast], 'fast')).toEqual([mini, fast]);
    expect(modelOptions([mini], 'stub:other')).toEqual([modelFromId('stub:other'), mini]);
    expect(modelOptions([mini], '')).toEqual([mini]);
    expect(modelFromId('stub:other')).toEqual(model('stub:other', 'stub'));
    expect(modelFromId('plain')).toMatchObject({ owned_by: 'other', favorite: false });
  });

  it('filters models by id or display name, ignoring case', () => {
    const all = [mini, fast, gemini, llama];
    expect(filterModels(all, 'GEMINI-3')).toEqual([fast, gemini]);
    expect(filterModels(all, 'flash preview')).toEqual([gemini]);
    expect(filterModels(all, '  ')).toEqual(all);
    expect(filterModels(all, 'nothing')).toEqual([]);
  });

  it('sorts text-only models first, then by price from the cheapest, unknown price last', () => {
    const priced = (id: string, input: number, output: number) => ({ ...model(id, 'openrouter'), pricing: { input, output } });
    const cheap = priced('openrouter:a/cheap', 0.1, 0.4);
    const dear = priced('openrouter:a/dear', 0.3, 2.5);
    const unpriced = model('openrouter:a/unpriced', 'openrouter');
    const drawsCheap = { ...priced('openrouter:a/draws', 0.01, 0.01), output_modalities: ['text', 'image'] };
    expect(sortModels([drawsCheap, unpriced, dear, cheap, fast])).toEqual([fast, cheap, dear, unpriced, drawsCheap]);
  });

  it('sorts by value, quality and popularity, unknown last', () => {
    const scored = (id: string, intelligence: number | null, popularity: number | null, input: number, output: number) => ({
      ...model(id, 'openrouter'),
      pricing: { input, output },
      scores: { intelligence, popularity },
    });
    const smartDear = scored('openrouter:a/smart-dear', 70, 3, 4, 12); // blended 6, 70/6 = 11.7
    const okCheap = scored('openrouter:a/ok-cheap', 50, 1, 0.5, 2); // blended 0.875, 50/0.875 = 57
    const unscored = scored('openrouter:a/unscored', null, null, 0.1, 0.1);
    const ids = (sort: 'value' | 'quality' | 'popular' | 'price') =>
      sortModels([unscored, smartDear, okCheap], sort).map((m) => m.id.slice(13));
    expect(ids('value')).toEqual(['ok-cheap', 'smart-dear', 'unscored']);
    expect(ids('quality')).toEqual(['smart-dear', 'ok-cheap', 'unscored']);
    expect(ids('popular')).toEqual(['ok-cheap', 'smart-dear', 'unscored']);
    expect(ids('price')).toEqual(['unscored', 'ok-cheap', 'smart-dear']);
  });

  it('tells free models apart', () => {
    expect(isFree({ ...llama, pricing: { input: 0, output: 0 } })).toBe(true);
    expect(isFree({ ...llama, pricing: { input: 0, output: 1 } })).toBe(false);
    expect(isFree(llama)).toBe(false);
  });

  it('formats a cost in dollars, unknown as "no price"', () => {
    expect(formatCost(0.0011)).toBe('$0.0011');
    expect(formatCost(0.0000019)).toBe('$0.0000019');
    expect(formatCost(0.0123456)).toBe('$0.01');
    expect(formatCost(12.5)).toBe('$12.50');
    expect(formatCost(0)).toBe('$0');
    expect(formatCost(null)).toBe('no price');
    expect(formatCost(undefined)).toBe('no price');
    expect(formatTokens(12345)).toBe('12,345');
  });

  it('starts today at local midnight', () => {
    const start = new Date(startOfToday(new Date(2026, 11, 10, 15, 30)));
    expect([start.getFullYear(), start.getMonth(), start.getDate(), start.getHours(), start.getMinutes()]).toEqual([2026, 11, 10, 0, 0]);
  });

  it('formats the price per 1M tokens', () => {
    expect(formatPrice({ input: 0.3, output: 2.5 })).toBe('$0.3 / $2.5');
    expect(formatPrice({ input: 0.075, output: 0.0123 })).toBe('$0.075 / $0.012');
    expect(formatPrice({ input: 0, output: 0 })).toBe('Free');
    expect(formatPrice(null)).toBeNull();
  });

  it('sorts favorites in their order, then the newest, then by id', () => {
    const old = { ...model('openai:gpt-4o', 'openai'), created: 100 };
    const recent = { ...model('openai:gpt-5.5', 'openai'), created: 900 };
    const undated = model('openai:a-model', 'openai');
    expect(sortModels([undated, old, mini, recent])).toEqual([mini, recent, old, undated]);
  });

  it('one section per provider, aliases first', () => {
    expect(modelSections([mini, gemini, fast, gpt55, llama]).map((s) => [s.provider, s.models.map((m) => m.id)])).toEqual([
      ['alias', ['fast']],
      ['openai', ['openai:gpt-5.4-mini', 'openai:gpt-5.5']],
      ['openrouter', ['openrouter:google/gemini-3-flash-preview', 'openrouter:meta-llama/llama-3.3-70b-instruct:free']],
    ]);
  });

  it('warns only for models that also return images', () => {
    expect(drawsImages({ ...llama, output_modalities: ['text', 'image'] })).toBe(true);
    expect(drawsImages({ ...llama, output_modalities: ['text'] })).toBe(false);
    expect(drawsImages({ ...llama, output_modalities: null })).toBe(false);
    expect(drawsImages(llama)).toBe(false);
    expect(drawsImages(null)).toBe(false);
  });

  it('warns only when the model refuses temperature and top P', () => {
    expect(refusesSampling({ ...llama, supports_sampling: false })).toBe(true);
    expect(refusesSampling({ ...llama, supports_sampling: true })).toBe(false);
    expect(refusesSampling(llama)).toBe(false);
    expect(refusesSampling(undefined)).toBe(false);
  });

  it('warns about models that take no tools, asking to remove declared tools', () => {
    const noTools = { ...llama, supports_tools: false };
    expect(takesNoTools(noTools)).toBe(true);
    expect(takesNoTools({ ...llama, supports_tools: null })).toBe(false);
    expect(takesNoTools(llama)).toBe(false);
    expect(noToolsNotice(noTools, false)).toBe('This model does not support tools, so the system tools are left out.');
    expect(noToolsNotice(noTools, true)).toBe("This model does not support tools. Remove the assistant's tools or choose another model.");
    expect(noToolsNotice({ ...llama, supports_tools: true }, true)).toBeNull();
  });

  it('tells declared client tools from system tools in the editor JSON', () => {
    const fn = (name: string) => ({ type: 'function', function: { name } });
    expect(declaresClientTools(JSON.stringify([fn('get_current_datetime')]), ['get_current_datetime'])).toBe(false);
    expect(declaresClientTools(JSON.stringify([fn('get_order_status')]), ['get_current_datetime'])).toBe(true);
    expect(declaresClientTools('[]', [])).toBe(false);
    expect(declaresClientTools('not json', [])).toBe(false);
  });

  it('tells text, image and OCR models apart by their inputs and family', () => {
    const vision = (id: string) => ({ ...model(id, 'openrouter'), input_modalities: ['text', 'image'] });
    expect(modelCategories(llama)).toEqual(['text']);
    expect(modelCategories({ ...llama, input_modalities: ['text'] })).toEqual(['text']);
    expect(modelCategories(vision('openrouter:meta-llama/llama-4-scout'))).toEqual(['text', 'image']);
    expect(modelCategories(vision('openrouter:google/gemini-3-flash-preview'))).toEqual(['text', 'image', 'ocr']);
    expect(modelCategories(vision('openrouter:qwen/qwen2.5-vl-72b-instruct'))).toEqual(['text', 'image', 'ocr']);
    expect(modelCategories({ ...vision('openrouter:google/gemini-3-pro-image'), output_modalities: ['text', 'image'] })).toEqual([
      'image',
      'ocr',
    ]);
    expect(modelCategories(model('openrouter:mistralai/mistral-ocr', 'openrouter'))).toEqual(['text', 'ocr']);
    expect(inCategory(llama, 'all')).toBe(true);
    expect(inCategory(llama, 'image')).toBe(false);
    expect(inCategory(vision('anthropic:claude-sonnet-5'), 'text')).toBe(true);
  });

  it('links each model to its page on the provider site', () => {
    expect(modelPage(gemini)).toBe('https://openrouter.ai/google/gemini-3-flash-preview');
    expect(modelPage(mini)).toBe('https://platform.openai.com/docs/models/gpt-5.4-mini');
    expect(modelPage(model('anthropic:claude-sonnet-4-5', 'anthropic'))).toBe(providerSite('anthropic'));
    expect(modelPage(fast)).toBeNull();
    expect(modelPage(model('stub:x', 'stub'))).toBeNull();
  });

  it('history images from the media store go through the /api proxy', () => {
    expect(mediaSrc('/media/med_x')).toBe('/api/media/med_x');
    expect(mediaSrc('data:image/png;base64,iVBORw0KGgo=')).toBe('data:image/png;base64,iVBORw0KGgo=');
  });

  it('images of a reply go through the /api proxy, and a reply without images has none', () => {
    expect(replyImages({ type: 'message', content: 'x', images: ['/media/med_a'] })).toEqual(['/api/media/med_a']);
    expect(replyImages({ type: 'message', content: 'x' })).toBeUndefined();
    expect(replyImages({ type: 'message', content: 'x', images: [] })).toBeUndefined();
  });

  it('formats context windows', () => {
    expect(formatContext(1048576)).toBe('1M');
    expect(formatContext(2000000)).toBe('2M');
    expect(formatContext(200000)).toBe('200K');
    expect(formatContext(null)).toBeNull();
  });

  const weather = {
    id: 'asst_ZQYWS6tVL0ER9bZb3naEKnLP',
    object: 'assistant',
    created_at: 1793113091,
    name: 'Weather',
    description: 'Answers about the weather',
    model: 'openai:gpt-5.4-mini',
    instructions: 'Use get_weather.',
    tools: [
      {
        type: 'function',
        function: {
          name: 'get_weather',
          description: 'Current weather in a city',
          parameters: { type: 'object', properties: { city: { type: 'string' } }, required: ['city'] },
          strict: null,
        },
      },
    ],
    tool_resources: {},
    metadata: { suite: 'e2e' },
    temperature: 0.2,
    top_p: 0.9,
    response_format: { type: 'text' },
  };

  it('assistant summary counts tools and turns seconds into ms', () => {
    expect(toAssistantSummary(weather)).toEqual({
      id: 'asst_ZQYWS6tVL0ER9bZb3naEKnLP',
      name: 'Weather',
      model: 'openai:gpt-5.4-mini',
      toolCount: 1,
      createdAt: 1793113091000,
    });
  });

  it('assistant detail keeps every field and the JSON as received', () => {
    const detail = toAssistantDetail(weather);

    expect(detail).toMatchObject({
      description: 'Answers about the weather',
      instructions: 'Use get_weather.',
      metadata: { suite: 'e2e' },
      temperature: 0.2,
      topP: 0.9,
      responseFormat: { type: 'text' },
    });
    expect(detail.tools).toEqual([
      {
        name: 'get_weather',
        description: 'Current weather in a city',
        parameters: { type: 'object', properties: { city: { type: 'string' } }, required: ['city'] },
      },
    ]);
    expect(detail.raw).toBe(weather);
  });

  it('assistant without name, tool description or optional fields', () => {
    const detail = toAssistantDetail({
      id: 'asst_x', created_at: 1, name: null, description: null, model: 'stub:m', instructions: null,
      tools: [{ type: 'function', function: { name: 'ping', description: null, parameters: null } }],
      metadata: {}, temperature: null, top_p: null, response_format: null,
    });

    expect(detail).toMatchObject({ name: null, instructions: null, temperature: null, topP: null, responseFormat: null });
    expect(detail.tools).toEqual([{ name: 'ping', description: undefined, parameters: undefined }]);
  });

  it('assistant form goes back to the same /v1 fields, without the instructions (edited in the System prompt)', () => {
    const result = fromAssistantForm(toAssistantForm(weather));

    expect(result).toEqual({
      ok: true,
      body: {
        name: 'Weather',
        description: 'Answers about the weather',
        model: 'openai:gpt-5.4-mini',
        temperature: 0.2,
        top_p: 0.9,
        parallel_tool_calls: true,
        tools: weather.tools,
        metadata: { suite: 'e2e' },
      },
    });
  });

  it('parallel tool calls are on unless the assistant turned them off', () => {
    expect(toAssistantForm(null, 'm').parallelToolCalls).toBe(true);
    expect(toAssistantForm({ ...weather, parallel_tool_calls: false }).parallelToolCalls).toBe(false);
    expect(toAssistantDetail({ ...weather, parallel_tool_calls: false }).parallelToolCalls).toBe(false);
    const off = fromAssistantForm({ ...toAssistantForm(weather), parallelToolCalls: false });
    expect(off.ok && off.body.parallel_tool_calls).toBe(false);
  });

  it('new assistant form starts empty with the default model, and empty fields become null', () => {
    const form = toAssistantForm(null, 'openai:gpt-5.4-mini');

    expect(form).toMatchObject({ name: '', model: 'openai:gpt-5.4-mini', tools: '[]', metadata: '{}', temperature: '' });
    expect(fromAssistantForm(form)).toEqual({
      ok: true,
      body: { name: null, description: null, model: 'openai:gpt-5.4-mini', temperature: null, top_p: null, parallel_tool_calls: true, tools: [], metadata: {} },
    });
  });

  it('assistant form rejects invalid JSON and wrong shapes before sending', () => {
    const form = toAssistantForm(null, 'm');

    expect(fromAssistantForm({ ...form, tools: '[{' })).toMatchObject({ ok: false, field: 'tools' });
    expect(fromAssistantForm({ ...form, tools: '{}' })).toMatchObject({ ok: false, field: 'tools', message: 'tools must be a JSON array' });
    expect(fromAssistantForm({ ...form, metadata: '[]' })).toMatchObject({ ok: false, field: 'metadata' });
    expect(fromAssistantForm({ ...form, temperature: 'abc' })).toMatchObject({ ok: false, field: 'temperature' });
  });

  it('tools of an assistant in the sidebar and back to the OpenAI format', () => {
    const params = { type: 'object', properties: { city: { type: 'string' } } };
    expect(
      toAssistantToolDefinitions([
        { type: 'function', function: { name: 'get_weather', description: 'Weather', parameters: params } },
        { type: 'function', function: { name: 'ping' } },
        { type: 'code_interpreter' },
      ]),
    ).toEqual([
      { id: 'get_weather', name: 'get_weather', description: 'Weather', inputStructure: JSON.stringify(params, null, 2), is_system: false },
      { id: 'ping', name: 'ping', description: '', inputStructure: JSON.stringify({ type: 'object', properties: {} }, null, 2), is_system: false },
    ]);
    expect(toAssistantTool('get_weather', 'Weather', params)).toEqual({
      type: 'function', function: { name: 'get_weather', description: 'Weather', parameters: params },
    });
  });
  it('system tools are declared and removed in the tools JSON, keeping the client tools', () => {
    const weather = { type: 'function', function: { name: 'get_weather', parameters: { type: 'object' } } };
    const system = ['calculate', 'date_calc'];
    const on = toggleSystemTool(JSON.stringify([weather]), 'calculate', true);

    expect(JSON.parse(on)).toEqual([weather, { type: 'function', function: { name: 'calculate' } }]);
    expect(declaredSystemTools(on, system)).toEqual(['calculate']);
    expect(JSON.parse(toggleSystemTool(on, 'calculate', false))).toEqual([weather]);
    expect(JSON.parse(toggleSystemTool(on, 'calculate', true))).toHaveLength(2); // no duplicate
    expect(toggleSystemTool('[{', 'calculate', true)).toBe('[{');
    expect(declaredSystemTools('[{', system)).toEqual([]);
    expect(toAssistantToolDefinitions(JSON.parse(on), system).map((t) => t.is_system)).toEqual([false, true]);
  });

  it('appends a generated tool to the tools JSON of the editor', () => {
    const weather = '[{"type":"function","function":{"name":"get_weather"}}]';
    const order = JSON.stringify(toAssistantTool('get_order_status', 'Status', { type: 'object', properties: {} }));

    const added = appendTool(weather, order);
    expect('tools' in added && JSON.parse(added.tools).map((t: any) => t.function.name)).toEqual(['get_weather', 'get_order_status']);
    expect(appendTool('', order)).toEqual({ tools: JSON.stringify([JSON.parse(order)], null, 2) });
  });

  it('refuses to append with the reason and leaves the tools JSON alone', () => {
    const order = JSON.stringify(toAssistantTool('get_order_status', 'Status', {}));

    expect(appendTool('[{', order)).toEqual({ error: 'Fix the tools JSON before adding a tool.' });
    expect(appendTool('{}', order)).toEqual({ error: 'The tools JSON must be an array.' });
    expect(appendTool('[]', '{"type":')).toEqual({ error: 'The generated tool is not valid JSON.' });
    expect(appendTool('[]', '{"type":"function","function":{}}')).toHaveProperty('error');
    expect(appendTool(`[${order}]`, order)).toEqual({ error: 'A tool named "get_order_status" already exists.' });
  });
});

describe('streamed answers', () => {
  const user = { id: 'u1', role: MessageRole.USER, content: 'oi', timestamp: 1 };
  const draft = { id: 'a1', role: MessageRole.ASSISTANT, content: '', timestamp: 2, streaming: true };

  it('appends pieces to the streaming message only', () => {
    const after = applyDelta(applyDelta([user, draft], 'a1', 'Olá '), 'a1', 'mundo');
    expect(after[0]).toEqual(user);
    expect(after[1]).toMatchObject({ content: 'Olá mundo', streaming: true });
  });

  it('ends with the final message and its metadata', () => {
    const after = finishStream([user, { ...draft, content: 'Olá mun' }], 'a1',
      { type: 'message', content: 'Olá mundo', metadata: { ttft_ms: 410, latency_ms: 1830 } });
    expect(after[1]).toMatchObject({ content: 'Olá mundo', streaming: false, metadata: { ttft_ms: 410 } });
  });

  it('the final message brings the generated images', () => {
    const after = finishStream([user, draft], 'a1', { type: 'message', content: 'Pronto.', images: ['/media/med_x'] });
    expect(after[1]).toMatchObject({ content: 'Pronto.', images: ['/api/media/med_x'] });
  });

  it('a stopped or cut answer is marked, also when the conversation is opened again', () => {
    const stopped = finishStream([user, { ...draft, content: 'Era uma' }], 'a1', { type: 'message', content: 'Era uma', incomplete_reason: 'run_cancelled' });
    expect(stopped[1]).toMatchObject({ content: 'Era uma', streaming: false, incompleteReason: 'run_cancelled' });
    expect(finishStream([user, draft], 'a1', { type: 'message', content: '', incomplete_reason: 'run_cancelled' })).toHaveLength(2);
    const [, cut, whole] = toMessages([{ role: 'user', content: 'oi' }, { role: 'assistant', content: 'Um', incomplete_reason: 'max_completion_tokens' },
      { role: 'assistant', content: 'ok', incomplete_reason: null }]);
    expect(incompleteLabel(cut.incompleteReason)).toContain('token limit');
    expect(incompleteLabel('run_cancelled')).toBe('Stopped');
    expect(incompleteLabel(whole.incompleteReason)).toBeNull();
  });

  it('a tool call drops the empty draft, or keeps the text that came before it', () => {
    expect(finishStream([user, draft], 'a1', { type: 'tool_call', tool: 't' })).toEqual([user]);
    expect(finishStream([user, { ...draft, content: 'Vou consultar.' }], 'a1', { type: 'tool_call' })[1])
      .toMatchObject({ content: 'Vou consultar.', streaming: false });
  });

  it('an error keeps the text so far; an abort drops an empty draft', () => {
    expect(failStream([user, { ...draft, content: 'meio ' }], 'a1', 'The model took too long.')[1])
      .toMatchObject({ content: 'meio ', streaming: false, error: 'The model took too long.' });
    expect(failStream([user, draft], 'a1')).toEqual([user]);
  });

  it('checks the type, size and count of an image before attaching it', () => {
    expect(checkImage({ type: 'image/png', size: 1000 }, 0)).toBeNull();
    expect(checkImage({ type: 'image/gif', size: 5 * 1024 * 1024 }, 3)).toBeNull();
    expect(checkImage({ type: 'image/bmp', size: 1000 }, 0)).toBe('Only PNG, JPEG, WebP and GIF images can be attached.');
    expect(checkImage({ type: 'image/jpeg', size: 6 * 1024 * 1024 }, 0)).toBe('Each image must be at most 5 MB.');
    expect(checkImage({ type: 'image/png', size: 1000 }, 4)).toBe('At most 4 images per message.');
  });

  it('history written by another client is added without losing what is on the screen', () => {
    const msg = (id: string, role: MessageRole, content: string, extra: Partial<Message> = {}): Message => ({ id, role, content, timestamp: 0, ...extra });
    const { USER, ASSISTANT, TOOL_CALL, TOOL_RESULT } = MessageRole;
    const shown = [
      msg('1', USER, 'oi'), msg('2', TOOL_CALL, 'Calling'), msg('3', TOOL_RESULT, 'Result'), msg('4', ASSISTANT, 'olá', { metadata: { latency_ms: 1 } }),
    ];
    const history = [msg('hist-0', USER, 'oi'), msg('hist-1', ASSISTANT, 'olá')];

    expect(mergeHistory(shown, history)).toBe(shown);
    const more = [...history, msg('hist-2', USER, 'oi'), msg('hist-3', ASSISTANT, 'olá')];
    expect(mergeHistory(shown, more).map((m) => m.id)).toEqual(['1', '2', '3', '4', 'hist-2', 'hist-3']);
    // An answer that failed here was never stored: it stays
    const failed = [msg('1', USER, 'oi'), msg('2', ASSISTANT, 'ol', { error: 'x' })];
    expect(mergeHistory(failed, [history[0], msg('hist-1', USER, 'e aí')]).map((m) => m.id)).toEqual(['1', '2', 'hist-1']);
    expect(mergeHistory([msg('1', USER, 'outra')], history)).toBe(history);
    expect(mergeHistory([], history)).toEqual(history);
  });
});

describe('paramOptions', () => {
  const values = ['0', '0.5', '1'];

  it('starts with Default, then the ready values', () => {
    expect(paramOptions(values, '')).toEqual([
      { value: '', label: 'Default' },
      { value: '0', label: '0' },
      { value: '0.5', label: '0.5' },
      { value: '1', label: '1' },
    ]);
  });

  it('keeps the text of a current value equal to a ready one as a number', () => {
    const options = paramOptions(values, '0.50');
    expect(options).toHaveLength(4);
    expect(options[2]).toEqual({ value: '0.50', label: '0.5' });
  });

  it('adds a current value that is not in the list, in numeric order', () => {
    expect(paramOptions(values, '0.33').map((o) => o.value)).toEqual(['', '0', '0.33', '0.5', '1']);
  });

  it('adds a value that is not a number at the end, as typed', () => {
    expect(paramOptions(values, 'abc').map((o) => o.value)).toEqual(['', '0', '0.5', '1', 'abc']);
  });

  it('has the temperature values of the editor', () => {
    expect(paramOptions(TEMPERATURE_VALUES, '').map((o) => o.label)).toEqual(['Default', '0', '0.2', '0.5', '0.7', '1', '1.5', '2']);
  });
});

describe('embeddingUse', () => {
  it('names what the embedding calls were for, and keeps an unknown one', () => {
    expect(embeddingUse('index')).toBe('Indexing documents');
    expect(embeddingUse('search')).toBe('Searches');
    expect(embeddingUse('check')).toContain('Model check');
    expect(embeddingUse('rerank')).toBe('rerank');
    expect(embeddingUse(null)).toBe('Other');
  });
});
