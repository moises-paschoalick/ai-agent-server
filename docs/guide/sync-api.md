<p align="right"><strong>ENG</strong> | <a href="sync-api.pt-BR.md">PT</a></p>

# Sync API

[← Back to the README](../../README.md)

## TL;DR

- **What it is:** one `POST /chat` and the answer comes in the response, or in pieces with `"stream": true`.
- **How:** `POST /threads` creates the conversation; `POST /chat` sends `conversation_id`, `prompt` and, optionally, `assistant_id`.
- **Client tools:** when the answer is a `tool_call`, send the result to `POST /tools/result`.
- **Use `/v1` instead** to reuse code written for OpenAI.

## Why a sync API

The OpenAI Assistants API has no `/chat`: it is an API of this server. The `/v1` routes copy OpenAI so that code written for it works by changing the address and the key; `/chat` exists for everyone else, who wants an answer and not a protocol.

| | `/chat` (sync API) | `/v1` (Assistants API) |
| --- | --- | --- |
| Calls per message | 1 (`POST /chat`), or 2 with a client tool (`POST /tools/result`) | 3 or more: add the message, create the run, poll its status until it ends, read the messages |
| The answer | comes in the response | read afterwards from `GET /v1/threads/{id}/messages` |
| Waiting | the request stays open until the answer; `"stream": true` sends the text as it is written | polling (`create_and_poll` in the SDK); no streaming |
| A client tool | the response is a `tool_call`; send the result to `/tools/result` | the run goes to `requires_action`; send `submit_tool_outputs` and poll again |
| Without an assistant | yes: the global prompt, model and tool catalog of the playground | no: `assistant_id` is required |
| Files and images | in the request (`images`, and `files` with PDF and audio) | images as `image_url` parts with a base64 data URL; no files (`attachments` is refused) |
| Who uses it | the playground itself, n8n or Make with one HTTP node, a chat widget, a WhatsApp or ERP integration, `curl` | the OpenAI SDKs, code and flows written for OpenAI |

Both APIs work on the same conversations and assistants: `conversation_id` in the sync API and `thread_id` in `/v1` are the same id of the same thread. A conversation started by `/chat` can go on with a `/v1` run and the other way round, and both are runs in the run log. Use `/chat` for a new integration that just needs answers; use `/v1` to reuse code or flows made for OpenAI.

## Endpoints

Full reference with request and response examples: [`docs/collection/`](../collection/), with an OpenAPI file (`openapi.yaml`, for Theneo, Swagger UI and similar tools) and a Postman collection you can run end to end.

| Method | Path | Description |
| --- | --- | --- |
| `GET` | `/health` | open liveness check → `{"status":"UP"}` (no key needed) |
| `POST` | `/threads` | create a conversation → `{"conversation_id":"thread_..."}` |
| `GET` | `/threads` | list conversation ids |
| `GET` | `/threads/summaries` | every conversation, latest activity first: `conversation_id`, `created_at`, `assistant_id` (the last assistant that answered), `title` (first user message, 80 chars), `message_count`, `last_activity_at`, `contact` (the channel contact using it now: `channel_id`, `id`, `name`; or null) |
| `GET` | `/threads/{id}/history` | messages of a conversation (404 if unknown) |
| `POST` | `/threads/{id}/stop` | stop the answer being given in the conversation (see [Stopping an answer](#stopping-an-answer)) |
| `DELETE` | `/threads/{id}` | delete → `{"message":"Thread deleted"}` (404 if unknown) |
| `POST` | `/chat` | `{"conversation_id","prompt","assistant_id"?,"images"?,"files"?}` ([files](#files-in-the-chat)) → `message` or `tool_call` (see below); 404 if the conversation or the assistant does not exist; 429/502/504 on LLM errors |
| `POST` | `/tools/result` | `{"conversation_id","tool_name","tool_output","tool_call_id"?}` → next `tool_call` or the resumed answer |
| `GET` | `/playground/messages` | the runs of `/chat` made with the playground key, newest first: input, status, tools called (and how many failed), start of the answer; `assistant_id` (or `none`), `limit` (default 50, up to 100), `before` |
| `GET` | `/api-runs` | the runs of programs (`/chat` with a key of `AGENT_API_KEYS`, and every `/v1` run), newest first: the same fields, plus `entry` (`chat` or `v1`), `caller` (the hash of the key) and `playground_key`; filters `assistant_id`, `caller`, `limit`, `before` ([guide](telegram.md#api)) |
| `GET` / `PUT` | `/system-prompt` | `{"system_prompt"}` used by `/chat` without `assistant_id` (in memory; `""` = none) |
| `GET` / `PUT` | `/model` | `{"model"}` used by `/chat` without `assistant_id` (in memory; `""` = `AGENT_LLM_DEFAULT`) |
| `GET` | `/models` | models to pick from: the default, the aliases, then `AGENT_<PROVIDER>_MODELS` of every active provider (e.g. `["openai:gpt-5.4-mini","fast","openai:gpt-5.4"]`) |
| `GET` | `/tools` | every tool the model can call, each with `kind` `dynamic` or `system` |
| `GET` | `/tools/{name}` | one tool (404 if unknown) |
| `POST` | `/tools` | create a dynamic tool → 201 |
| `PUT` | `/tools/{name}` | replace a dynamic tool (name cannot change) |
| `DELETE` | `/tools/{name}` | delete a dynamic tool → `{"message":"Tool deleted"}` |
| `POST` | `/tools/generate` | `{"description","model"?}` → a tool suggested by the model, `{"name","description","parameters"}`; nothing is saved |
| `GET` / `POST` | `/channels` | list or create channels: [Telegram](telegram.md), [WhatsApp](whatsapp.md) or [web chat](web-channel.md) (only the start and end of the tokens are returned) |
| `GET` / `POST` / `DELETE` | `/channels/{id}` | get, change (only the fields sent) or delete a channel |
| `POST` | `/channels/{id}/activate`, `/channels/{id}/deactivate` | start or stop receiving; on Telegram, 409 if the bot has a webhook, unless `{"replace_webhook":true}` |
| `GET` | `/channels/{id}/contacts` | who wrote to the channel, the latest first, with the `thread_id` of each one; `limit` and `after` |
| `POST` | `/channels/{id}/contacts/{id}` | `{"thread_id"}`: the thread of the contact's next messages, or null to start a new one; 409 if it has the conversation of another contact |
| `GET` | `/channels/{id}/messages` | messages received, newest first, with the state of `message`, `run` and `output`; `limit` and `after` |
| `POST` | `/channels/{id}/messages/{id}/cancel`, `.../retry` | cancel a message or try it again; 409 when not possible |
| `GET` | `/audit/events` | audit trail, newest first; filters `thread_id`, `run_id`, `assistant_id`, `type`, `since` (ISO-8601) and `limit` (1–500, default 50); see [Audit trail](configuration.md#audit-trail) |

```bash
ID=$(curl -s -H "Authorization: Bearer $KEY" -X POST http://localhost:8947/threads | sed 's/.*"conversation_id":"\([^"]*\)".*/\1/')
curl -s -H "Authorization: Bearer $KEY" -X POST http://localhost:8947/chat \
  -H "Content-Type: application/json" \
  -d "{\"conversation_id\":\"$ID\",\"prompt\":\"hello\"}"
curl -s -H "Authorization: Bearer $KEY" http://localhost:8947/threads/$ID/history
```

Responses of `/chat` and `/tools/result`:

```json
{"type":"message","content":"...","metadata":{"latency_ms":812,"ttft_ms":812,"total_tokens":143,"model":"gpt-5.4-mini-..."}}
{"type":"tool_call","tool":"get_order_status","tool_input":{"order_id":"A-1001"},"tool_call_id":"call_..."}
```

`ttft_ms` is the time to the first piece of text; without streaming it equals `latency_ms`.

#### Streaming

With `"stream": true` in the body of `/chat` or `/tools/result`, the answer is `text/event-stream` (server-sent events): a `delta` for each piece of text as the model writes it, then exactly one `message`, `tool_call` or `error`. `message` and `tool_call` are the same objects as above, and the `delta` pieces add up to the final `content`. When the model calls a system tool in the middle, the text of the next call keeps coming in the same stream.

```bash
curl -N -H "Authorization: Bearer $KEY" -X POST http://localhost:8947/chat -H "Content-Type: application/json" \
  -d "{\"conversation_id\":\"$ID\",\"prompt\":\"tell me a short story\",\"stream\":true}"
# event: delta
# data: {"content":"Once "}
#
# event: delta
# data: {"content":"upon a time"}
# ...
# event: message
# data: {"type":"message","content":"Once upon a time...","metadata":{"latency_ms":1830,"ttft_ms":410,...}}
```

- **Errors before the first event** are the usual JSON with its HTTP status: invalid body (400), unknown thread or assistant (404), active run (400), and also a model error before any text (429, 502, 504). Nothing is sent until the first event.
- **Errors after it** are an `error` event, `{"code","message"}` with the codes above (`timeout`, `rate_limit_exceeded`, `server_error`), and the stream ends.
- A client that disconnects stops the generation and frees the thread for the next message; the text so far is saved as a stopped answer (see [below](#stopping-an-answer)).
- Behind a proxy, turn off response buffering for these routes; the server sends `X-Accel-Buffering: no` and `Cache-Control: no-cache`, and the frontend's nginx is already set up.
- `/v1` runs do not stream (see below).
- Client examples (curl, JavaScript with `fetch`, Python) and the details: [`docs/streaming-sse.md`](../streaming-sse.md).

### Stopping an answer

`POST /threads/{id}/stop` stops the answer being given to a `/chat` or `/tools/result`, with or without streaming. It answers at once with `{"run_id","stopped"}`; `stopped` is `false` when there was nothing to stop.

- **The stopped request** ends with 200 and a `message`: the text written so far in `content` and `incomplete_reason` `run_cancelled`.
- **The text** stays in the history with the same `incomplete_reason`, but the model does not get it in the next messages. A client that closes a stream has the same effect.
- **Token limit:** an answer that reaches `AGENT_LLM_MAX_TOKENS` ends with `incomplete_reason` `max_completion_tokens`.
- **Costs:** the provider does not report the tokens of a stopped call, so Costs shows less than was spent.

Client tool cycle:

```bash
curl -s -H "Authorization: Bearer $KEY" -X POST http://localhost:8947/chat -H "Content-Type: application/json" \
  -d "{\"conversation_id\":\"$ID\",\"prompt\":\"What is the status of order A-1001?\"}"
# -> {"type":"tool_call","tool":"get_order_status","tool_input":{"order_id":"A-1001"},"tool_call_id":"call_..."}
curl -s -H "Authorization: Bearer $KEY" -X POST http://localhost:8947/tools/result -H "Content-Type: application/json" \
  -d "{\"conversation_id\":\"$ID\",\"tool_name\":\"get_order_status\",\"tool_output\":\"shipped\"}"
# -> {"type":"message","content":"Your order A-1001 has been shipped.", ...}
```

### Files in the chat

`files` sends audio (MP3, M4A, OGG, WAV, WebM or FLAC) and PDF in a `/chat` message, with or without `prompt` and streaming. Each file becomes text before the assistant is called, so the assistant needs no special model, and the text stays in the conversation for the next questions.

```bash
curl -s -H "Authorization: Bearer $KEY" -X POST http://localhost:8947/chat -H "Content-Type: application/json" -d @- <<EOF
{"conversation_id": "$THREAD", "prompt": "What is the total?",
 "files": [{"name": "invoice.pdf", "data": "data:application/pdf;base64,$(base64 -w0 invoice.pdf)"}]}
EOF
```

| File | Read by | Limits |
| --- | --- | --- |
| Audio | `transcription_model`, required: `openai:...`, for example `openai:gpt-4o-mini-transcribe` | 20 MB |
| PDF page with text | the server, without a model | 10 MB and 100 pages per PDF; the text is cut at 100,000 characters |
| Scanned PDF page | `image_model`, any `provider:model` that reads images; without it, the page is marked as not read | 10 scanned pages per PDF, one paid call each |

- **Limits of a message:** 4 files, and 20 MB counting the images.
- **Failure:** when a file cannot be read, the answer is an error with its name and the reason, and nothing is stored.
- **Storage:** the original is kept with the thread and deleted with it. `GET /threads/{id}/history` lists each file with its `/media/{id}` path and the text taken from it. On `/v1`, the message has that text as its content.
- **In the playground:** attach, drop or record a file in the message box, and choose the models under **Files in the chat**, in the left panel. Recording needs HTTPS or `localhost`.

### How `/chat` works

1. A pending client tool call from the previous turn is closed with `Tool call not executed.`
2. The user message is stored and the history + every catalog tool go to the default model.
3. System tools (e.g. `get_current_datetime`, `calculate`) run on the server and the model is called again, up to `AGENT_MAX_TOOL_ROUNDS` rounds.
4. A text answer comes back as `message`. A client tool comes back as `tool_call`; send its output to `/tools/result` (`tool_output` may be `""`; without `tool_call_id` the oldest pending call is used).
5. Several client tools in one turn are handed out one per response; the model is called again only when all have results.

Rules of `/tools/result`: missing `tool_output` or `tool_name` → 400; `tool_name` different from the pending call → 400; no pending call or `tool_call_id` not pending → 409. Tool rounds count from the last user message, including resumed turns.

`/threads/{id}/history` lists only user messages and text answers; tool calls stay internal.

**Every message is a run.** Each accepted `/chat` is recorded as a run of the thread with `metadata.source` `playground` (and `metadata.user_message_id`, the message that started it): `completed`, `incomplete`, `failed` (the error answer is the same as before), `cancelled` (the client of a stream left) or `requires_action` (a client tool), with the usage of its model calls. `/tools/result` goes on with the same run. Read it like any run: `GET /v1/threads/{id}/runs` and `/v1/threads/{id}/runs/{run_id}/steps` (the tools, with arguments, result, kind and time). A playground run never blocks the thread and never expires: a new `/chat`, or a `/v1` message or run, ends one waiting for a client tool as `cancelled`. The run also records the hash of the key that sent it: the Channels screen lists those of the playground key under **Playground** ([guide](telegram.md#playground)) and those of other keys under **API** ([guide](telegram.md#api)). Every run keeps `metadata.source` `playground`, whatever the key.

As in OpenAI, a thread belongs to no assistant: it only keeps the conversation. A `/chat` with `assistant_id` works like a `/v1` run: that message uses the assistant's model, instructions, tools, `temperature` and `top_p`, read on every call, instead of the global prompt, model and `/tools` catalog, and the answer is recorded with that `assistant_id`. `/tools/result` goes on with the assistant of the turn that asked for the tool (404 if it was deleted meanwhile). The assistant's function tools are client tools, as in a run. Different assistants can answer in the same thread; the model always gets the whole history.

### Tools

Dynamic tools are executed by the client; system tools (see below) run on the server and cannot be changed or removed (409). `parameters` is a JSON Schema object and is stored exactly as sent; `enum`, nested objects, arrays and nullable types (`["string","null"]`) are supported.

```bash
curl -s -H "Authorization: Bearer $KEY" -X POST http://localhost:8947/tools -H "Content-Type: application/json" -d '{
  "name": "get_invoice",
  "description": "Get a fictitious invoice",
  "parameters": {
    "type": "object",
    "properties": {
      "invoice_id": {"type": "string"},
      "currency": {"type": ["string", "null"], "enum": ["BRL", "USD", null]}
    },
    "required": ["invoice_id"]
  }
}'
curl -s -H "Authorization: Bearer $KEY" http://localhost:8947/tools/get_invoice
curl -s -H "Authorization: Bearer $KEY" -X DELETE http://localhost:8947/tools/get_invoice
```

Names: 1–64 letters, digits, `_` or `-`, unique across dynamic and system tools (409 otherwise).

The catalog is saved in `data/tools.json` (atomic writes). On the first start it is created from a fictitious seed (`get_weather`, `get_order_status`, `list_orders`). To start over, stop the app and delete `data/tools.json`. An unreadable file is kept as `tools.json.invalid-<epoch>` on the next write.

#### Generating a tool with the model

`POST /tools/generate` turns a plain description into a tool definition, using `model` or, when empty, the [recommended model](configuration.md#recommended-models) of the default provider. Nothing is saved: the client reviews the result and creates it with `POST /tools` or puts it in an assistant.

```bash
curl -s -H "Authorization: Bearer $KEY" -X POST http://localhost:8947/tools/generate -H "Content-Type: application/json" \
  -d '{"description":"looks up the status of an order by its number"}'
# {"name":"get_order_status","description":"...","parameters":{"type":"object","properties":{"order_id":{...}},"required":["order_id"]}}
```

The reply is checked with the catalog rules (name, not a system tool name, `parameters` schema with an `object` root). An invalid reply gets one more attempt with the reason; a second invalid reply answers 502 `server_error` with that reason. A blank `description`, one over 2,000 characters, or a model of an inactive provider answers 400 without calling the model. Each generation costs one or two model calls.

#### System tools

They run on the server, are deterministic and never reach other systems (anything that calls an external API stays a client tool, e.g. in a Node-RED flow). A failure goes back to the model as `Error: <reason>`, so it can correct the call.

| Tool | Arguments | Example → result |
| --- | --- | --- |
| `get_current_datetime` | none | `2026-10-27T15:00:00-03:00` (in `AGENT_TIMEZONE`) |
| `calculate` | `expression`: `+ - * / ^`, parentheses, `round(x[, n])`, `floor`, `ceil`, `abs`, `sqrt`, `min`, `max` | `round((1250*0.15)+32, 2)` → `219.5`; exact decimals (`0.1+0.2` → `0.3`), no `eval` |
| `date_calc` | `operation` `add` (`date`, `amount`, `unit`) or `diff` (`start`, `end`, `unit`); `unit` days, weeks, months, years (add only), business_days; `holidays` `BR` (default) or `none` | `add` 5 `business_days` from `2026-12-18` → `{"result":"2026-12-28","weekday":"monday"}` (skips Christmas) |
| `convert_timezone` | `to` (IANA), `datetime` (empty = now), `from` (default `AGENT_TIMEZONE`, ignored when `datetime` has an offset) | `2026-10-27T15:00:00` from `America/Sao_Paulo` to `Europe/Lisbon` → `2026-10-27T18:00:00Z` |

Business days skip weekends and the national holidays of Brazil (1/1, Good Friday, 21/4, 1/5, 7/9, 12/10, 2/11, 15/11, 20/11, 25/12); Carnival and Corpus Christi are optional days off and count as business days.

An assistant declares a system tool as a function tool with its name, e.g. `{"type":"function","function":{"name":"calculate"}}` (description and parameters are optional and ignored: the server's definition is sent to the model, and the call never becomes `requires_action`). With `AGENT_SYSTEM_TOOLS_MODE=all` (default) every execution gets every system tool, as before. With `declared`, a run or a `/chat` with `assistant_id` gets only the declared ones; `/chat` without an assistant always gets all. To switch an existing setup to `declared`, first declare the tools each assistant needs (the frontend editor has a checkbox per system tool), then change the variable, or those assistants lose `get_current_datetime`.

### Errors

Every error is JSON, never HTML. Sync routes:

```json
{"error":{"message":"No thread found with id 'thread_x'.","code":"not_found"}}
```

Routes under `/v1/` use the OpenAI format (`type`: `invalid_request_error`, `rate_limit_error` or `server_error`; `param` names the offending field or is `null`):

```json
{"error":{"message":"model is required","type":"invalid_request_error","param":"model","code":"invalid_request"}}
```

| Status | `code` |
| --- | --- |
| 400 | `invalid_request` |
| 400 | `tools_not_supported` |
| 401 | `invalid_api_key` |
| 404 | `not_found` |
| 405 | `method_not_allowed` |
| 409 | `conflict` |
| 429 | `rate_limit_exceeded` |
| 500 | `server_error` |
| 502 | `server_error` |
| 504 | `timeout` |
