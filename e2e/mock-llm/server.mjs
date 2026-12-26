// Deterministic OpenAI-compatible chat completions mock for the E2E suite.
// The answer depends only on the conversation it receives, never on call order:
//   user asks about an order (e.g. "A-1001")    -> tool call get_order_status {"order_id"}
//   user asks about the weather in a city      -> tool call get_weather {"city","unit"}
//   last message is a tool result              -> text that quotes the result
//   anything else                              -> "Hello from the mock."
// With "stream": true the same answer goes as server-sent events, as the OpenAI API does.
// Any API key is accepted. No dependencies: node mock-llm/server.mjs
import http from 'node:http';
import { randomBytes } from 'node:crypto';

const PORT = Number(process.env.PORT ?? 4010);
const ALPHANUM = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789';

function randomId(prefix) {
  const bytes = randomBytes(24);
  return prefix + Array.from(bytes, (b) => ALPHANUM[b % ALPHANUM.length]).join('');
}

function text(content) {
  if (typeof content === 'string') return content;
  if (Array.isArray(content)) return content.map((part) => part.text ?? '').join('');
  return '';
}

function offered(request, name) {
  return (request.tools ?? []).some((tool) => tool.function?.name === name);
}

function toolCall(name, args) {
  return { id: randomId('call_'), type: 'function', function: { name, arguments: JSON.stringify(args) } };
}

function findCall(messages, toolCallId) {
  for (const message of messages) {
    for (const call of message.tool_calls ?? []) {
      if (call.id === toolCallId) return call;
    }
  }
  return null;
}

function answer(request) {
  const messages = request.messages ?? [];
  const last = messages.at(-1) ?? {};

  if (last.role === 'tool') {
    const call = findCall(messages, last.tool_call_id);
    const args = call ? JSON.parse(call.function.arguments || '{}') : {};
    const result = text(last.content);
    if (call?.function.name === 'get_order_status') return { content: `Order ${args.order_id} status: ${result}.` };
    if (call?.function.name === 'get_weather') return { content: `Weather in ${args.city}: ${result}.` };
    return { content: `Tool ${call?.function.name ?? 'unknown'} returned: ${result}.` };
  }

  const prompt = text(last.content);
  const order = prompt.match(/\b([A-Z]-\d+)\b/);
  if (/order/i.test(prompt) && order && offered(request, 'get_order_status')) {
    return { tool_calls: [toolCall('get_order_status', { order_id: order[1] })] };
  }
  const city = prompt.match(/\bin ([A-Z][a-zA-Z]+(?: [A-Z][a-zA-Z]+)*)/);
  if (/weather/i.test(prompt) && city && offered(request, 'get_weather')) {
    const unit = /fahrenheit/i.test(prompt) ? 'fahrenheit' : 'celsius';
    return { tool_calls: [toolCall('get_weather', { city: city[1], unit })] };
  }
  return { content: 'Hello from the mock.' };
}

function completion(request) {
  const reply = answer(request);
  const promptTokens = Math.ceil(JSON.stringify(request.messages ?? []).length / 4);
  const completionTokens = Math.ceil(JSON.stringify(reply).length / 4);
  return {
    id: randomId('chatcmpl-'),
    object: 'chat.completion',
    created: Math.floor(Date.now() / 1000),
    model: request.model ?? 'mock-model',
    choices: [{
      index: 0,
      message: { role: 'assistant', content: reply.content ?? null, ...(reply.tool_calls ? { tool_calls: reply.tool_calls } : {}) },
      finish_reason: reply.tool_calls ? 'tool_calls' : 'stop',
    }],
    usage: { prompt_tokens: promptTokens, completion_tokens: completionTokens, total_tokens: promptTokens + completionTokens },
  };
}

function send(res, status, body) {
  res.writeHead(status, { 'Content-Type': 'application/json' });
  res.end(JSON.stringify(body));
}

// Text in two pieces; a tool call as its name first, then its arguments
function deltas(message) {
  if (message.tool_calls) {
    return message.tool_calls.flatMap((call, index) => [
      { tool_calls: [{ index, id: call.id, type: call.type, function: { name: call.function.name, arguments: '' } }] },
      { tool_calls: [{ index, function: { arguments: call.function.arguments } }] },
    ]);
  }
  const middle = Math.ceil(message.content.length / 2);
  return [{ content: message.content.slice(0, middle) }, { content: message.content.slice(middle) }];
}

function sendStream(res, request, body) {
  const { message, finish_reason } = body.choices[0];
  const event = (fields) => res.write(`data: ${JSON.stringify({
    id: body.id, object: 'chat.completion.chunk', created: body.created, model: body.model, ...fields,
  })}\n\n`);
  const choice = (delta, reason = null) => event({ choices: [{ index: 0, delta, finish_reason: reason }] });

  res.writeHead(200, { 'Content-Type': 'text/event-stream' });
  choice({ role: 'assistant' });
  deltas(message).forEach((delta) => choice(delta));
  choice({}, finish_reason);
  if (request.stream_options?.include_usage) event({ choices: [], usage: body.usage });
  res.end('data: [DONE]\n\n');
}

http.createServer((req, res) => {
  if (req.method === 'GET' && req.url === '/health') return send(res, 200, { status: 'UP' });
  if (req.method !== 'POST' || !req.url.endsWith('/chat/completions')) {
    return send(res, 404, { error: { message: `No route ${req.method} ${req.url}`, type: 'invalid_request_error' } });
  }
  let raw = '';
  req.on('data', (chunk) => { raw += chunk; });
  req.on('end', () => {
    try {
      const request = JSON.parse(raw || '{}');
      const body = completion(request);
      const message = body.choices[0].message;
      console.log(`chat.completions -> ${message.tool_calls ? 'tool_calls ' + message.tool_calls.map((c) => c.function.name).join(',') : 'text'}`);
      if (request.stream) sendStream(res, request, body);
      else send(res, 200, body);
    } catch (error) {
      send(res, 400, { error: { message: String(error.message), type: 'invalid_request_error' } });
    }
  });
}).listen(PORT, () => console.log(`mock LLM listening on ${PORT}`));
