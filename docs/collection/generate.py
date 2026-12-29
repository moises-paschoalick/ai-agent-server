#!/usr/bin/env python3
"""
Generates the API reference of the Agent Server from one source:

  openapi.yaml                          OpenAPI 3.0 (import into Theneo, Swagger UI, Redoc...)
  agent-server.postman_collection.json  Postman collection v2.1 (import into Postman or Theneo)
  agent-server.postman_environment.json Postman environment template (the API key stays empty)
  api-reference.md                      the same reference and the usage instructions in one Markdown file

Run from anywhere:  python3 docs/collection/generate.py
Edit ENDPOINTS below when a route changes, then run it again. Never put a real key in this file.
"""
import json
import re
import uuid
from pathlib import Path

import yaml

HERE = Path(__file__).resolve().parent
PROD_URL = "https://your-app.up.railway.app"
LOCAL_URL = "http://localhost:8947"
NODE_RED_URL = "http://localhost:1880"

INTRO = """\
Agent server in Java/Spring with LangChain4j. It exposes two APIs over the same conversations, in two
parts of this reference:

* **Agent Server API**, made for this server: the sync chat (`/threads`, `/chat`), one call per user
  message, where the answer is either a message or a **client tool call** that you execute and send back
  with `POST /tools/result`, with optional streaming (`"stream": true`); plus its settings, tools,
  Telegram channels, tool flows, knowledge bases, MCP servers and audit trail.
* **OpenAI Assistants API (`/v1`, legacy)**: assistants, threads, messages and runs with polling, in the
  format of the OpenAI Assistants API, for code and flows written for it. Function tools pause the run in
  `requires_action` until you call `submit_tool_outputs`.

`conversation_id` in the sync chat and `thread_id` in `/v1` are the same id: a conversation can go on in
either API.

## Authentication

Every route except `GET /health` needs an API key: one of the server's `AGENT_API_KEYS`, or the playground's own key, which the playground shows under **Configuration → API key**:

```
Authorization: Bearer <your-api-key>
```

A missing or wrong key answers `401` with `code: invalid_api_key`. On the hosted single image, a
non-`/v1` route called **without** the header falls through to the playground and answers an HTML
`401` from nginx, so always send the header.

## Errors

Outside `/v1` errors are `{"error": {"message", "code"}}`; under `/v1` they follow OpenAI:
`{"error": {"message", "type", "param", "code"}}`.

| Status | code | When |
|---|---|---|
| 400 | `invalid_request` | missing or invalid field (`param` names it under `/v1`) |
| 400 | `tools_not_supported` | the model takes no tools and the assistant (or the global settings) declares some |
| 401 | `invalid_api_key` | missing or wrong API key |
| 404 | `not_found` | unknown thread, run, assistant, message, tool or route |
| 405 | `method_not_allowed` | wrong HTTP method |
| 409 | `conflict` | name already taken, system tool changed, or no pending tool call |
| 429 | `rate_limit_exceeded` | the model provider's rate limit |
| 502 | `server_error` | the model provider failed |
| 503 | `service_unavailable` | the database is unreachable (`AGENT_STORE=postgres`) |
| 504 | `timeout` | the model call timed out |

## Models

A `model` value is an alias, `provider:model` (`openai:gpt-5.4-mini`, `anthropic:...`, `gemini:...`,
`openrouter:...`, `xai:...`) or a plain name sent to the default provider. `GET /v1/models` lists the
favorites configured on the server (default model, aliases, `AGENT_<PROVIDER>_MODELS`) followed by the
models each active provider publishes, discovered from its own API and cached for an hour
(`AGENT_LLM_DISCOVERY=false` turns discovery off). `GET /models` lists only the configured ones.
"""

# ---------------------------------------------------------------- examples (synthetic, never real data)

THREAD_ID = "thread_8fK2mQ1xZr7LpA3sVb9nCd4E"
ASST_ID = "asst_3Hq9TzLw2XkP7mRc5Vn1YbGs"
RUN_ID = "run_Po2cKgF1BotHLiThX1gkBi1w"
MSG_ID = "msg_5izGudaDxQEqVUiHeEYHMLqi"
CALL_ID = "call_SUpexq2oXWtvquUeqz0JkquK"
T0 = 1794524506

WEATHER_SCHEMA = {
    "type": "object",
    "properties": {
        "city": {"type": "string", "description": "City name, e.g. Campinas"},
        "unit": {"type": "string", "description": "Temperature unit", "enum": ["celsius", "fahrenheit"]},
    },
    "required": ["city"],
}
WEATHER_FN = {"type": "function", "function": {
    "name": "get_weather", "description": "Get the current weather for a city",
    "parameters": WEATHER_SCHEMA, "strict": None}}

ASSISTANT = {
    "id": ASST_ID, "object": "assistant", "created_at": T0, "name": "Weather helper",
    "description": "Answers weather questions", "model": "openai:gpt-5.4-mini",
    "instructions": "Use get_weather when asked about the weather. Be brief.",
    "tools": [WEATHER_FN], "tool_resources": {}, "metadata": {"team": "docs"},
    "temperature": 0.3, "top_p": None, "response_format": None, "parallel_tool_calls": True,
}
THREAD = {"id": THREAD_ID, "object": "thread", "created_at": T0, "metadata": {"source": "docs"}, "tool_resources": {}}


def message(mid, role, text, run_id=None, asst=None, at=T0):
    return {"id": mid, "object": "thread.message", "created_at": at, "thread_id": THREAD_ID,
            "status": "completed", "incomplete_details": None, "completed_at": at, "incomplete_at": None,
            "role": role, "content": [{"type": "text", "text": {"value": text, "annotations": []}}],
            "assistant_id": asst, "run_id": run_id, "attachments": [], "metadata": {}}


USER_MSG = message("msg_mWTbzza2ChzlLISCNJRb8Vrr", "user", "How is the weather in Campinas?")
ASST_MSG = message(MSG_ID, "assistant", "It is **27°C and sunny** in Campinas.", RUN_ID, ASST_ID, T0 + 4)


def run(status, **extra):
    r = {"id": RUN_ID, "object": "thread.run", "created_at": T0, "thread_id": THREAD_ID,
         "assistant_id": ASST_ID, "status": status, "required_action": None, "last_error": None,
         "expires_at": T0 + 600, "started_at": None, "cancelled_at": None, "failed_at": None,
         "completed_at": None, "incomplete_details": None, "model": "openai:gpt-5.4-mini",
         "instructions": ASSISTANT["instructions"], "tools": [WEATHER_FN], "metadata": {}, "usage": None,
         "temperature": None, "top_p": None, "max_prompt_tokens": None, "max_completion_tokens": None,
         "truncation_strategy": {"type": "auto", "last_messages": None}, "response_format": "auto",
         "tool_choice": "auto", "parallel_tool_calls": True}
    r.update(extra)
    return r


RUN_QUEUED = run("queued")
RUN_ACTION = run("requires_action", started_at=T0, required_action={
    "type": "submit_tool_outputs", "submit_tool_outputs": {"tool_calls": [
        {"id": CALL_ID, "type": "function", "function": {"name": "get_weather", "arguments": "{\"city\":\"Campinas\"}"}}]}})
RUN_DONE = run("completed", started_at=T0, completed_at=T0 + 4,
               usage={"prompt_tokens": 412, "completion_tokens": 18, "total_tokens": 430})
RUN_CANCELLED = run("cancelled", started_at=T0, cancelled_at=T0 + 2,
                    usage={"prompt_tokens": 0, "completion_tokens": 0, "total_tokens": 0})


def v1_list(items):
    return {"object": "list", "data": items, "first_id": items[0]["id"] if items else None,
            "last_id": items[-1]["id"] if items else None, "has_more": False}


def err(message, code, v1=False, param=None, type_="invalid_request_error"):
    e = {"message": message}
    if v1:
        e.update(type=type_, param=param)
    e["code"] = code
    return {"error": e}


REPLY_MESSAGE = {"type": "message", "content": "17 × 23 = 391",
                 "metadata": {"latency_ms": 2431, "ttft_ms": 2431, "total_tokens": 1643, "model": "gpt-5.4-mini-2026-03-17",
                              "prompt_tokens": 1600, "completion_tokens": 43, "cost_usd": 0.000589}}
REPLY_TOOL = {"type": "tool_call", "tool": "get_weather", "tool_input": {"city": "Campinas", "unit": "celsius"},
              "tool_call_id": "call_wDZtDWxOyUCPK7K6AAyz7SCw"}
SSE_EXAMPLE = (
    'event: delta\ndata: {"content":"Hi"}\n\n'
    'event: delta\ndata: {"content":", how are you"}\n\n'
    'event: delta\ndata: {"content":"?"}\n\n'
    'event: message\ndata: {"type":"message","content":"Hi, how are you?",'
    '"metadata":{"latency_ms":1083,"ttft_ms":1004,"total_tokens":851,"model":"gpt-5.4-mini-2026-03-17"}}\n\n'
)
TOOL_WEATHER = {"name": "get_weather", "description": "Get the current weather for a city",
                "parameters": WEATHER_SCHEMA, "strict": False, "kind": "dynamic"}
TOOL_CALC = {"name": "calculate", "description": "Evaluates an arithmetic expression",
             "parameters": {"type": "object", "properties": {"expression": {"type": "string"}}, "required": ["expression"]},
             "strict": False, "kind": "system"}
TOOL_DOCS = {"name": "get_loyalty_points", "description": "Returns the loyalty points balance of a customer by CPF",
             "parameters": {"type": "object", "properties": {"cpf": {"type": "string", "description": "Customer CPF, with or without punctuation"}},
                            "required": ["cpf"]}, "strict": False}
AUDIT_EVENT = {"id": 136, "at": "2026-11-12T18:04:44.145Z", "type": "llm_call", "thread_id": THREAD_ID,
               "run_id": None, "assistant_id": ASST_ID, "api_key_hash": "77a5efc608e0",
               "model": "openai:gpt-5.4-mini-2026-03-17", "latency_ms": 2465, "ttft_ms": 2266,
               "prompt_tokens": 1547, "completion_tokens": 30, "total_tokens": 1577, "tool_name": None,
               "outcome": "message", "error_code": None, "detail": {},
               "cost_usd": 0.0004318, "input_cost_usd": 0.00038675, "output_cost_usd": 0.000045}
DB_QUERY_EVENT = {"id": 141, "at": "2026-11-12T18:06:02.311Z", "type": "db_query", "thread_id": None, "run_id": None,
                  "assistant_id": None, "api_key_hash": "77a5efc608e0", "model": None, "latency_ms": 4, "ttft_ms": None,
                  "prompt_tokens": None, "completion_tokens": None, "total_tokens": None, "tool_name": None,
                  "outcome": "success", "error_code": None,
                  "detail": {"connection_id": "fconn_4Rt8WqLz2MnXk7PbYc5VdJ1s", "kind": "rows", "schema": "public",
                             "table": "orders", "rows": 50},
                  "cost_usd": None, "input_cost_usd": None, "output_cost_usd": None}

# 1x1 PNG, the smallest valid image for the examples
MEDIA_ID = "med_4fGh7KlPq2RtVwXy9ZaBc3De"
BASE_ID = "vs_8Kd3LmQp5RtWxYz2BnVc7HjF"
FILE_ID = "file-6Yh2JkMn9PqRsTv4WxZb8CdG"
BATCH_ID = "vsfb_3Fg5HjKl7MnPqRt9VwXy2ZaB"
TINY_PNG = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNkYAAAAAYAAjCB0C8AAAAASUVORK5CYII="

# ---------------------------------------------------------------- schemas (OpenAPI components)

S = lambda name: {"$ref": f"#/components/schemas/{name}"}
STR, INT, NUM, BOOL = {"type": "string"}, {"type": "integer"}, {"type": "number"}, {"type": "boolean"}
NSTR = {"type": "string", "nullable": True}
INCOMPLETE_REASON = {"type": "string", "nullable": True, "enum": ["run_cancelled", "max_completion_tokens", None],
                     "description": "Why the answer is not whole: stopped (`run_cancelled`) or cut by the token limit "
                                    "(`max_completion_tokens`, see `AGENT_LLM_MAX_TOKENS`); null when it is whole."}
METADATA = {"type": "object", "additionalProperties": {"type": "string"},
            "description": "Up to 16 keys; keys up to 64 characters, values up to 512."}
JSON_SCHEMA = {"type": "object", "additionalProperties": True, "description": "JSON Schema of the arguments (type: object)."}


def obj(props, required=None, desc=None):
    o = {"type": "object", "properties": props}
    if required:
        o["required"] = required
    if desc:
        o["description"] = desc
    return o


SCHEMAS = {
    "Error": obj({"error": obj({"message": STR, "code": STR}, ["message", "code"])}, ["error"],
                 "Error of the sync API (outside /v1)."),
    "V1Error": obj({"error": obj({"message": STR, "type": STR, "param": NSTR, "code": STR},
                                 ["message", "type", "code"])}, ["error"], "Error of the /v1 API (OpenAI format)."),
    "ChatRequest": obj({
        "conversation_id": {**STR, "description": "Thread id from POST /threads (or /v1/threads)."},
        "prompt": {**STR, "description": "The user's message. Optional with at least one image or file."},
        "images": {"type": "array", "maxItems": 4, "items": {**STR, "description": "data:image/png|jpeg|webp|gif;base64,..."},
                   "description": "Optional images of the message, as base64 data URLs: PNG, JPEG, WebP or GIF, up to 5 MB "
                                  "each and 4 per message. Sent to the model on this and every later turn; external URLs are refused."},
        "files": {"type": "array", "maxItems": 4, "items": obj({
            "name": STR, "data": {**STR, "description": "data:application/pdf;base64,... or data:audio/...;base64,..."}}, ["name", "data"]),
                  "description": "Optional audio (MP3, M4A, OGG, WAV, WebM or FLAC, up to 20 MB) and PDF (up to 10 MB and 100 pages), "
                                 "20 MB in total with the images. The assistant gets the text of each file, not the file."},
        "transcription_model": {**STR, "description": "Required to send audio: turns it into text, as `openai:model`."},
        "image_model": {**STR, "description": "Reads the scanned pages of the PDFs (up to 10 each), as `provider:model`. Without it, they are marked as not read."},
        "assistant_id": {**STR, "description": "Optional. Answers with this assistant's model, instructions and tools; without it, the global model, system prompt and tool catalog are used."},
        "stream": {**BOOL, "default": False, "description": "true answers with server-sent events."},
    }, ["conversation_id"]),
    "ChatMetadata": obj({"latency_ms": INT, "ttft_ms": {**INT, "description": "Time to the first piece of text."},
                         "total_tokens": INT, "model": STR,
                         "prompt_tokens": {**INT, "description": "Input tokens of every model call of the turn."},
                         "completion_tokens": {**INT, "description": "Output tokens of every model call of the turn."},
                         "cost_usd": {**NUM, "nullable": True,
                                      "description": "US$ of every model call of the turn, at the model's public price "
                                                     "when it was made; null when one call had no known price."}}),
    "MessageReply": obj({"type": {"type": "string", "enum": ["message"]}, "content": STR, "metadata": S("ChatMetadata"),
                         "images": {"type": "array", "items": STR,
                                    "description": "`/media/{id}` paths of the images of the answer (generated by "
                                                   "`generate_image`); left out when the answer has none."},
                         "incomplete_reason": INCOMPLETE_REASON},
                        ["type", "content"]),
    "ToolCallReply": obj({"type": {"type": "string", "enum": ["tool_call"]}, "tool": STR,
                          "tool_input": {"description": "Arguments as a JSON object (or the raw string when not valid JSON)."},
                          "tool_call_id": STR}, ["type", "tool", "tool_call_id"],
                         "The model wants a dynamic tool: run it on your side and send the result to POST /tools/result."),
    "ChatReply": {"oneOf": [S("MessageReply"), S("ToolCallReply")], "discriminator": {"propertyName": "type"}},
    "ToolResultRequest": obj({
        "conversation_id": STR,
        "tool_name": {**STR, "description": "Must match the pending tool call."},
        "tool_output": {**STR, "description": "The tool's result as text (JSON as a string works well); \"\" for an empty result."},
        "tool_call_id": {**STR, "description": "Optional; the oldest pending call is used when omitted."},
        "stream": {**BOOL, "default": False},
    }, ["conversation_id", "tool_name", "tool_output"]),
    "ConversationId": obj({"conversation_id": STR}, ["conversation_id"]),
    "HistoryItem": obj({"role": {"type": "string", "enum": ["user", "assistant"]}, "content": STR,
                        "images": {"type": "array", "items": STR, "description": "Images of the message (empty when none): "
                                   "`/media/{id}` paths (GET them with the API key), or data URLs for images stored "
                                   "before the media store."},
                        "files": {"type": "array", "description": "Audio and PDF of the message (empty when none).", "items": obj({
                            "name": STR, "type": {"type": "string", "enum": ["audio", "document"]},
                            "url": {**STR, "description": "`/media/{id}` path of the original."},
                            "text": {**STR, "description": "What the assistant got from the file."}})},
                        "incomplete_reason": INCOMPLETE_REASON}),
    "ThreadSummary": obj({"conversation_id": STR, "created_at": INT, "assistant_id": NSTR,
                          "title": {**NSTR, "description": "Start of the first user message."},
                          "message_count": INT, "last_activity_at": INT,
                          "contact": {"anyOf": [obj({"channel_id": STR, "id": STR, "name": STR}), {"type": "null"}],
                                      "description": "The channel contact talking in the thread now; null when none."}}),
    "ProviderKey": obj({
        "id": STR,
        "source": {"type": "string", "enum": ["env", "stored", "none"],
                   "description": "env: an environment variable (read only here); stored: saved from the playground, encrypted; none: no key."},
        "masked_key": {"type": ["string", "null"], "description": "First 7 and last 4 characters; null without a key."},
    }, ["id", "source", "masked_key"]),
    "PlaygroundMessage": obj({
        "run_id": STR, "thread_id": STR, "assistant_id": NSTR,
        "status": {**STR, "description": "Status of the run, as in `/v1` runs."},
        "model": NSTR, "created_at": INT, "completed_at": {"type": "integer", "nullable": True, "description": "When it completed, failed or was cancelled."},
        "usage": obj({"prompt_tokens": INT, "completion_tokens": INT, "total_tokens": INT}),
        "last_error": {"anyOf": [obj({"code": STR, "message": STR}), {"type": "null"}]},
        "incomplete_reason": NSTR,
        "input": {"anyOf": [obj({"message_id": {**STR, "description": "The user message; the earlier ones are in `GET /v1/threads/{thread_id}/messages?order=desc&after={message_id}`."},
                                 "text": {**STR, "description": "Up to 2000 characters."},
                                 "input_truncated": {"type": "boolean", "nullable": True}, "images": INT, "files": INT,
                                 "earlier_messages": {**INT, "description": "User messages before this one that the run also answered (a `/v1` run after several messages); 0 for `/chat`."}}),
                            {"type": "null"}], "description": "The user message that started the run; null when the thread was deleted."},
        "tools": obj({"count": INT, "failed": {**INT, "description": "Flows that ended in error, system tools that answered an error and tools never run."},
                      "names": {"type": "array", "items": STR}}),
        "answer": {**NSTR, "description": "Start of the answer (up to 300 characters)."}}),
    "ApiRun": {"allOf": [S("PlaygroundMessage"), obj({
        "entry": {"type": "string", "enum": ["chat", "v1"], "description": "`chat`: created by `POST /chat`; `v1`: by the `/v1` runs."},
        "caller": {**STR, "description": "First 12 hex characters of the SHA-256 of the key that created the run, as in the audit trail. "
                                         "Never the key: compute it with `printf %s '<key>' | sha256sum | cut -c1-12`."},
        "playground_key": {**BOOL, "description": "Whether that key is the playground key (a script using the key shown under Configuration → API key)."}})]},
    "ApiCall": obj({
        "at": {"type": "string", "format": "date-time", "description": "When the call started; of a group, its first read."},
        "method": STR,
        "route": {**STR, "description": "The route's pattern, without its values, e.g. `/v1/threads/{thread_id}/runs/{run_id}`."},
        "status": {**INT, "description": "HTTP status of the answer (of a group, the last one)."},
        "latency_ms": {**INT, "nullable": True},
        "count": {**INT, "description": "Reads in a row of the same route grouped here (a client polling the run); 1 for a single call."},
        "last_at": {**NSTR, "description": "Of a group, when its last read was."},
        "run_status": {**NSTR, "description": "Of a read of the run, the status it answered (of a group, the last)."}}),
    "ApiRunServerItem": obj({
        "kind": {"type": "string", "enum": ["model", "tool"]},
        "start": {"type": "string", "format": "date-time", "description": "When it began."},
        "latency_ms": {**INT, "nullable": True, "description": "How long it took; of a client tool, until the program sent the result (null while `waiting`)."},
        "ttft_ms": {**INT, "nullable": True, "description": "Of a model call, the time to its first piece of text."},
        "model": NSTR,
        "prompt_tokens": {**INT, "nullable": True},
        "completion_tokens": {**INT, "nullable": True},
        "outcome": {**NSTR, "description": "Of a model call: `tool_call`, `message` or the error."},
        "name": {**NSTR, "description": "Of a tool, its name."},
        "tool_kind": {**NSTR, "description": "Of a tool: `system`, `internal`, `flow`, `client` or `unknown`."},
        "waiting": {"type": "boolean", "nullable": True, "description": "Of a tool: true while the program has not sent its result."}}),
    "ApiRunTimeline": obj({
        "object": {"type": "string", "enum": ["api_run.timeline"]},
        "run_id": STR,
        "start": {"type": "string", "format": "date-time", "nullable": True, "description": "The earliest start of all items."},
        "end": {"type": "string", "format": "date-time", "nullable": True, "description": "The latest end of all items."},
        "calls": {"type": "array", "items": S("ApiCall"), "description": "The same as `GET /api-runs/{run_id}/calls`."},
        "server": {"type": "array", "items": S("ApiRunServerItem"), "description": "What the server did in the run, by start."}}),
    "MessageText": obj({"message": STR}),
    "ModelValue": obj({"model": STR}, ["model"]),
    "Model": obj({
        "id": {**STR, "description": "Value for `model`: `provider:model` or an alias."},
        "object": {"type": "string", "enum": ["model"]},
        "created": {**INT, "description": "Unix seconds; 0 when unknown."},
        "owned_by": {**STR, "description": "Provider id, or `alias`."},
        "display_name": {**NSTR, "description": "Name given by the provider (for an alias, its target)."},
        "context_window": {**INT, "nullable": True, "description": "Input tokens, when the provider says."},
        "favorite": {**BOOL, "description": "Default model, alias or model declared in the configuration."},
        "input_modalities": {"type": "array", "items": STR, "nullable": True,
                             "description": "What the model reads (`text`, `image`, `file`, ...): from the provider "
                                            "when it says (OpenRouter), else from the model family; null when unknown."},
        "output_modalities": {"type": "array", "items": STR, "nullable": True,
                              "description": "What the model returns (`text`, `image`, ...); null when unknown. "
                                             "Models that return no text are not listed; for one that also "
                                             "returns images, only the text reply is used."},
        "supports_tools": {**BOOL, "nullable": True,
                           "description": "Whether the model takes tools (from OpenRouter's `supported_parameters`); "
                                          "null when unknown. Without tools, runs leave the system tools out, and a "
                                          "run with declared tools fails with `tools_not_supported`."},
        "pricing": {"nullable": True, **obj({"input": {"type": "number", "description": "US$ per 1M input (prompt) tokens."},
                        "output": {"type": "number", "description": "US$ per 1M output (reply) tokens."}},
                       ["input", "output"],
                       "Price from the provider (OpenRouter); null when unknown or variable.")},
        "scores": {"nullable": True, **obj({
            "intelligence": {**INT, "nullable": True,
                             "description": "Artificial Analysis Intelligence Index (0-100), as OpenRouter's model list gives it."},
            "popularity": {**INT, "nullable": True,
                           "description": "Position in OpenRouter's weekly top (1 = most used)."}},
            ["intelligence", "popularity"],
            "How the model ranks, read live from OpenRouter (for OpenAI, Anthropic, Gemini and xAI models, from the "
            "same model on OpenRouter's public list unless `AGENT_MODEL_SCORES=off`); null when unknown.")},
        "supports_sampling": {**BOOL,
                              "description": "False when the model refuses `temperature` and `top_p` (Anthropic models "
                                             "after the 4.6 generation: Opus 4.7 and later, Sonnet 5, Haiku 5.5, Fable). "
                                             "The server then leaves them out of the call, and the model uses its own defaults."},
    }, ["id", "object", "created", "owned_by", "display_name", "context_window", "favorite", "input_modalities",
        "output_modalities", "supports_tools", "pricing", "scores", "supports_sampling"]),
    "ModelList": obj({"object": {"type": "string", "enum": ["list"]}, "data": {"type": "array", "items": S("Model")},
                      "scores_info": {"nullable": True, **obj({"sources": {"type": "array", "items": obj(
                          {"name": STR, "url": STR}, ["name", "url"])}}, ["sources"],
                          "Sources of `scores`, to credit them; null when no model has scores.")}},
                     ["object", "data", "scores_info"], "Not paginated, like OpenAI's list of models."),
    "AudioModel": obj({"id": STR, "recommended": BOOL, "note": STR}, ["id", "recommended", "note"]),
    "AudioModels": obj({"transcription": {"type": "array", "items": S("AudioModel")},
                        "speech": {"type": "array", "items": S("AudioModel")}}, ["transcription", "speech"],
                       "Curated by the project, recommended first."),
    "SystemPrompt": obj({"system_prompt": STR}, ["system_prompt"]),
    "JokeRequest": obj({"adjective": {**STR, "maxLength": 100}, "content": {**STR, "maxLength": 100}},
                       desc="Both optional; a random term is picked when missing."),
    "JokeResponse": obj({"adjective": STR, "content": STR, "joke": STR, "provider": STR, "model": STR, "latency_ms": INT}),
    "ToolRequest": obj({"name": {**STR, "description": "1 to 64 letters, digits, '_' or '-'. Optional on PUT, where it must match the path."},
                        "description": STR, "parameters": JSON_SCHEMA, "strict": {**BOOL, "default": False}}),
    "Tool": obj({"name": STR, "description": STR, "parameters": JSON_SCHEMA, "strict": BOOL,
                 "kind": {"type": "string", "enum": ["dynamic", "system", "internal", "flow"],
                          "description": "system tools run on the server; dynamic tools are executed by the client; "
                                         "internal tools (`generate_image`) run on the server and call a paid provider. "
                                         "They are listed only when configured (`AGENT_IMAGE_MODEL`), and assistants get "
                                         "them only when they declare a function with that name. flow tools are published "
                                         "tool flows (`/flows`): the server runs them for assistants that declare them, and "
                                         "they are changed only through `/flows`."},
                 "flow_id": {**STR, "description": "Only for kind flow: the flow behind the tool."},
                 "flow_version": {**INT, "description": "Only for kind flow: the published version the model runs."}}),
    "GenerateToolRequest": obj({"description": {**STR, "description": "What the tool should do, in plain language."},
                                "model": {**STR, "description": "Optional model for the generation."}}, ["description"]),
    "GeneratedTool": obj({"name": STR, "description": STR, "parameters": JSON_SCHEMA}),
    "GenerateAssistantRequest": obj({"name": {**STR, "description": "Name of the new assistant, up to 256 characters."},
                                     "description": {**STR, "description": "What the assistant will do, in plain language, up to 2,000 characters."},
                                     "model": {**STR, "description": "Optional model for the generation; default the model recommended for the default provider."}},
                                    ["name", "description"]),
    "AssistantProposal": obj({"instructions": {**STR, "description": "Instructions in the language of the description; new tools are in English."},
                              "tools": {"type": "array", "items": S("AssistantTool"),
                                        "description": "Published flows (with their definition), system tools (by name only) and new "
                                                       "client tools; possibly empty."}}),
    "AssistantTool": obj({"type": {"type": "string", "enum": ["function"]},
                          "function": obj({"name": STR, "description": STR, "parameters": JSON_SCHEMA,
                                           "strict": {**BOOL, "nullable": True}}, ["name"])}, ["type", "function"]),
    "FileSearchTool": obj({"type": {"type": "string", "enum": ["file_search"]},
                           "file_search": obj({
                               "max_num_results": {**INT, "description": "1 to 50; default 5."},
                               "ranking_options": obj({
                                   "score_threshold": {**NUM, "description": "0 to 1; default 0. Chunks below it are left out."},
                                   "ranker": {**STR, "description": "Accepted, with no effect."}})})},
                          ["type"], "Searches the knowledge bases linked in `tool_resources`. At most one per assistant."),
    "McpItem": obj({"type": {"type": "string", "enum": ["mcp"]},
                    "server_label": {**STR, "description": "1 to 24 of a-z, 0-9 and '-', unique in the assistant: the model sees the tool as `label__tool`."},
                    "server_id": {**STR, "description": "A server of `/mcp-servers`."},
                    "allowed_tools": {"type": "array", "items": STR, "description": "The tools the model may call. Absent or empty: none."}},
                   ["type", "server_label", "server_id"], "Tools of an MCP server, run by this server. Not in the OpenAI Assistants API."),
    "ToolResources": obj({"file_search": obj({"vector_store_ids": {
        "type": "array", "items": STR, "description": "Up to 10 knowledge bases (vector stores) of this server, with the same embedding model. "
                                                        "An empty list unlinks them."}})}),
    "AssistantRequest": obj({
        "model": {**STR, "description": "Required on create."}, "name": NSTR, "description": NSTR,
        "instructions": NSTR, "tools": {"type": "array", "items": {"oneOf": [S("AssistantTool"), S("FileSearchTool"), S("McpItem")]}},
        "tool_resources": S("ToolResources"),
        "metadata": METADATA, "temperature": {**NUM, "nullable": True}, "top_p": {**NUM, "nullable": True},
        "response_format": {"description": "Kept as sent and ignored."},
        "parallel_tool_calls": {**BOOL, "nullable": True, "description": "Default true. The model may ask for several tools in one answer; default of the runs, `/chat` and channels of this assistant. Not in the OpenAI assistant object."},
    }),
    "Assistant": obj({
        "id": STR, "object": {"type": "string", "enum": ["assistant"]}, "created_at": INT, "name": NSTR,
        "description": NSTR, "model": STR, "instructions": NSTR, "tools": {"type": "array", "items": {"oneOf": [S("AssistantTool"), S("FileSearchTool"), S("McpItem")]}},
        "tool_resources": S("ToolResources"), "metadata": METADATA, "temperature": {**NUM, "nullable": True},
        "top_p": {**NUM, "nullable": True}, "response_format": {"nullable": True},
        "parallel_tool_calls": {**BOOL, "description": "The model may ask for several tools in one answer; default of the runs, `/chat` and channels of this assistant. Not in the OpenAI assistant object."},
    }),
    "MessageInput": obj({
        "role": {"type": "string", "enum": ["user", "assistant"]},
        "content": {"description": "A string, or a list of text parts `{\"type\":\"text\",\"text\":\"...\"}` and, in user "
                                   "messages, image parts `{\"type\":\"image_url\",\"image_url\":{\"url\":\"data:image/png;base64,...\"}}` "
                                   "(PNG, JPEG, WebP or GIF, up to 5 MB each and 4 per message; `detail` is accepted and ignored).",
                    "oneOf": [STR, {"type": "array", "items": {"oneOf": [
                        obj({"type": {"type": "string", "enum": ["text"]}, "text": STR}, ["type", "text"]),
                        obj({"type": {"type": "string", "enum": ["image_url"]},
                             "image_url": obj({"url": STR, "detail": STR}, ["url"])}, ["type", "image_url"])]}}]},
        "metadata": METADATA,
    }, ["role", "content"], "Attachments, image files and external image URLs are not supported."),
    "ThreadRequest": obj({"messages": {"type": "array", "items": S("MessageInput")}, "metadata": METADATA}),
    "Thread": obj({"id": STR, "object": {"type": "string", "enum": ["thread"]}, "created_at": INT,
                   "metadata": METADATA, "tool_resources": {"type": "object"}}),
    "Message": obj({
        "id": STR, "object": {"type": "string", "enum": ["thread.message"]}, "created_at": INT, "thread_id": STR,
        "status": {"type": "string", "enum": ["completed", "incomplete"]},
        "incomplete_details": {**obj({"reason": {"type": "string", "enum": ["run_cancelled", "max_tokens"]}}), "nullable": True,
                               "description": "Why an answer is not whole: stopped, or cut by the token limit."},
        "completed_at": {**INT, "nullable": True}, "incomplete_at": {**INT, "nullable": True},
        "role": {"type": "string", "enum": ["user", "assistant"]},
        "content": {"type": "array", "description": "A text part (when the message has text), then one `image_url` part per image.",
                    "items": obj({"type": {"type": "string", "enum": ["text", "image_url"]},
                                  "text": obj({"value": STR, "annotations": {"type": "array", "items": {}}}),
                                  "image_url": obj({"url": STR, "detail": STR})}, ["type"])},
        "assistant_id": NSTR, "run_id": NSTR, "attachments": {"type": "array", "items": {}}, "metadata": METADATA,
    }),
    "RunRequest": obj({
        "assistant_id": {**STR, "description": "Required: the assistant that answers."},
        "model": {**STR, "description": "Overrides the assistant's model."},
        "instructions": {**STR, "description": "Replaces the assistant's instructions."},
        "additional_instructions": {**STR, "description": "Appended to the instructions."},
        "additional_messages": {"type": "array", "items": S("MessageInput")},
        "tools": {"type": "array", "items": {"oneOf": [S("AssistantTool"), S("FileSearchTool"), S("McpItem")]}, "description": "Replaces the assistant's tools; without `file_search`, the run does not search its knowledge bases."},
        "tool_choice": {"description": "auto | none | required | {type:function,function:{name}}"},
        "parallel_tool_calls": {**BOOL, "description": "Default: the assistant's (on). Off asks for one tool per answer."}, "temperature": NUM, "top_p": NUM, "metadata": METADATA,
        "stream": {**BOOL, "description": "Not supported: true answers 400. Poll the run instead."},
    }, ["assistant_id"]),
    "CreateThreadAndRunRequest": {"allOf": [S("RunRequest"), obj({"thread": S("ThreadRequest")})]},
    "ToolCall": obj({"id": STR, "type": {"type": "string", "enum": ["function"]},
                     "function": obj({"name": STR, "arguments": {**STR, "description": "JSON string sent by the model."}})}),
    "Run": obj({
        "id": STR, "object": {"type": "string", "enum": ["thread.run"]}, "created_at": INT, "thread_id": STR,
        "assistant_id": STR,
        "status": {"type": "string", "enum": ["queued", "in_progress", "requires_action", "cancelling",
                                              "cancelled", "failed", "completed", "incomplete", "expired"]},
        "required_action": {"nullable": True, **obj({"type": {"type": "string", "enum": ["submit_tool_outputs"]},
                                                      "submit_tool_outputs": obj({"tool_calls": {"type": "array", "items": S("ToolCall")}})})},
        "last_error": {"nullable": True, **obj({"code": STR, "message": STR})},
        "expires_at": {**INT, "nullable": True}, "started_at": {**INT, "nullable": True},
        "cancelled_at": {**INT, "nullable": True}, "failed_at": {**INT, "nullable": True},
        "completed_at": {**INT, "nullable": True}, "incomplete_details": {"nullable": True, **obj({"reason": STR})},
        "model": STR, "instructions": NSTR, "tools": {"type": "array", "items": {"oneOf": [S("AssistantTool"), S("FileSearchTool"), S("McpItem")]}},
        "metadata": METADATA,
        "usage": {"nullable": True, "description": "null until the run is terminal.",
                  **obj({"prompt_tokens": INT, "completion_tokens": INT, "total_tokens": INT})},
        "temperature": {**NUM, "nullable": True}, "top_p": {**NUM, "nullable": True},
        "max_prompt_tokens": {**INT, "nullable": True}, "max_completion_tokens": {**INT, "nullable": True},
        "truncation_strategy": obj({"type": STR, "last_messages": {**INT, "nullable": True}}),
        "response_format": STR, "tool_choice": {},
        "parallel_tool_calls": {**BOOL, "nullable": True, "description": "Used: the run's, else the assistant's, else true. Off asks for one tool per answer."},
    }),
    "SubmitToolOutputsRequest": obj({"tool_outputs": {"type": "array", "items": obj(
        {"tool_call_id": STR, "output": {**STR, "description": "The tool's result (objects are sent as JSON text)."}},
        ["tool_call_id", "output"])}}, ["tool_outputs"],
        "One output for every tool call listed in required_action."),
    "McpServerRequest": obj({
        "name": {**STR, "maxLength": 100, "description": "Unique."},
        "url": {**STR, "description": "`https` address that speaks Streamable HTTP; `http` only for the hosts of `AGENT_MCP_ALLOWED_HOSTS`. A key in it is refused."},
        "auth": obj({"type": {"type": "string", "enum": ["none", "bearer", "header"], "default": "none"},
                     "header_name": {**STR, "description": "Only for `header`."},
                     "secret": {**STR, "description": "Never returned. On PUT, absent keeps the stored one, unless the address goes to another host."}}),
        "digest": {**STR, "description": "Only on PUT, after a 409 `mcp_tools_changed`: accepts those changes."}}, ["name", "url"]),
    "McpTool": obj({"name": STR, "description": STR, "parameters": JSON_SCHEMA,
                    "read_only": {**BOOL, "description": "What the service says; it is not a guarantee."},
                    "available": {**BOOL, "description": "False when the models do not take its name or schema."}, "reason": STR}),
    "McpServer": obj({"id": STR, "object": {"type": "string", "enum": ["mcp_server"]}, "name": STR, "url": STR,
                      "auth": obj({"type": STR, "header_name": STR, "secret_set": BOOL}),
                      "tools": {"type": "array", "items": S("McpTool"), "description": "The accepted list: the models get this one."},
                      "tools_updated_at": INT, "assistants": {"type": "array", "items": obj({"id": STR, "name": NSTR})},
                      "created_at": INT, "updated_at": INT}),
    "McpChanges": obj({"digest": {**STR, "description": "Identifies the list of the service: send it to accept."},
                       "added": {"type": "array", "items": S("McpTool")},
                       "changed": {"type": "array", "items": obj({"name": STR, "before": S("McpTool"), "after": S("McpTool")})},
                       "removed": {"type": "array", "items": S("McpTool")}}),
    "KnowledgeBaseRequest": obj({
        "name": {**STR, "description": "Required on create, up to 100 characters, unique."},
        "description": {**STR, "description": "Up to 500 characters. The model reads it to know when to search. Empty removes it."},
        "embedding_model": {**STR, "description": "`provider:model`, only on create: it never changes. Default: `AGENT_EMBEDDING_MODEL`, or the suggested model of the first of OpenAI and Gemini with a key."}}),
    "KnowledgeBase": obj({
        "id": STR, "name": STR, "description": NSTR, "embedding_model": STR, "created_at": INT,
        "documents": obj({"total": INT, "completed": INT, "in_progress": INT, "failed": INT}),
        "chunks": {**INT, "description": "Chunks of the completed documents."},
        "assistants": {"type": "array", "description": "The assistants that use the base.", "items": obj({
            "id": STR, "name": NSTR, "chunks": {**INT, "description": "Chunks of every base of the assistant."},
            "over_limit": {**BOOL, "description": "Over `max_chunks_per_assistant`: everything is still searched, but it may be slow."}})}}),
    "KnowledgeDocument": obj({
        "id": {**STR, "description": "The id of the file, also in `/v1/files`."}, "name": STR, "mime_type": STR, "size": INT,
        "status": {"type": "string", "enum": ["in_progress", "completed", "failed"]},
        "error_code": {**NSTR, "description": "Such as `invalid_file`, `rate_limit_exceeded` or, in a video without captions, `transcript_unavailable`."},
        "error": {**NSTR, "description": "Why it failed."},
        "source_url": {**NSTR, "description": "The YouTube video it comes from. Its `size` is 0 until the captions come."},
        "skipped_pages": {**INT, "description": "Pages of a PDF that are only images, left out of the index."},
        "skipped_page_numbers": {"type": "array", "items": INT, "description": "Which ones, from 1. Empty in a document indexed before the server kept them."},
        "chunks": INT, "tokens": INT, "created_at": INT}),
    "File": obj({"id": STR, "object": {"type": "string", "enum": ["file"]}, "bytes": INT, "created_at": INT, "filename": STR,
                 "purpose": {"type": "string", "enum": ["assistants"]}, "status": {"type": "string", "enum": ["uploaded", "processed"], "description": "`uploaded` while the captions of a video did not come."}}),
    "ChunkingStrategy": obj({"type": {"type": "string", "enum": ["auto", "static"]},
                             "static": obj({"max_chunk_size_tokens": {**INT, "description": "100 to 4096."},
                                            "chunk_overlap_tokens": {**INT, "description": "Up to half of the size."}})},
                            ["type"], "Default `auto`: 600 tokens, 100 of them repeated from the chunk before."),
    "FileCounts": obj({"in_progress": INT, "completed": INT, "failed": INT, "cancelled": INT, "total": INT}),
    "VectorStoreRequest": obj({
        "name": {**STR, "description": "Default: the id. May be repeated."}, "metadata": METADATA,
        "file_ids": {"type": "array", "items": STR, "description": "Only on create, up to 100."},
        "chunking_strategy": S("ChunkingStrategy")}),
    "VectorStore": obj({
        "id": STR, "object": {"type": "string", "enum": ["vector_store"]}, "created_at": INT, "name": STR, "usage_bytes": INT,
        "file_counts": S("FileCounts"), "status": {"type": "string", "enum": ["in_progress", "completed"]},
        "expires_after": {**NSTR, "description": "Always null: vector stores do not expire."}, "expires_at": {"type": "integer", "nullable": True},
        "last_active_at": INT, "metadata": METADATA}),
    "VectorStoreFileRequest": obj({"file_id": STR, "chunking_strategy": S("ChunkingStrategy")}, ["file_id"]),
    "VectorStoreFile": obj({
        "id": STR, "object": {"type": "string", "enum": ["vector_store.file"]}, "usage_bytes": INT, "created_at": INT, "vector_store_id": STR,
        "status": {"type": "string", "enum": ["in_progress", "completed", "failed"]},
        "last_error": {"type": "object", "nullable": True, "properties": {
            "code": {"type": "string", "enum": ["unsupported_file", "invalid_file", "server_error", "rate_limit_exceeded"]}, "message": STR}},
        "chunking_strategy": S("ChunkingStrategy"), "attributes": {"type": "object"}}),
    "FileBatchRequest": obj({"file_ids": {"type": "array", "items": STR, "description": "Up to 100."},
                             "files": {"type": "array", "items": S("VectorStoreFileRequest"), "description": "Instead of `file_ids`, with a split for each file."},
                             "chunking_strategy": S("ChunkingStrategy")}),
    "FileBatch": obj({"id": STR, "object": {"type": "string", "enum": ["vector_store.file_batch"]}, "created_at": INT, "vector_store_id": STR,
                      "status": {"type": "string", "enum": ["in_progress", "completed"]}, "file_counts": S("FileCounts")}),
    "VectorStoreSearchRequest": obj({
        "query": {"oneOf": [STR, {"type": "array", "items": STR}], "description": "A text or a list of texts."},
        "max_num_results": {**INT, "description": "1 to 50; default 10."},
        "ranking_options": obj({"score_threshold": {**NUM, "description": "0 to 1; default 0."}})}, ["query"]),
    "VectorStoreSearchPage": obj({
        "object": {"type": "string", "enum": ["vector_store.search_results.page"]}, "search_query": {"type": "array", "items": STR},
        "data": {"type": "array", "items": obj({
            "file_id": STR, "filename": STR, "score": {**NUM, "description": "0 to 1, best first."},
            "attributes": {"type": "object", "description": "`page` in PDFs."},
            "content": {"type": "array", "items": obj({"type": {"type": "string", "enum": ["text"]}, "text": STR})}})},
        "has_more": BOOL, "next_page": NSTR}),
    "Deleted": obj({"id": STR, "object": {**STR, "example": "thread.deleted"}, "deleted": BOOL}),
    "AuditEvent": obj({
        "id": INT, "at": {"type": "string", "format": "date-time"},
        "type": {**STR, "description": "e.g. llm_call, tool_call, media_call, embedding_call, run_status, api_call, thread_created, assistant_created..."},
        "thread_id": NSTR, "run_id": NSTR, "assistant_id": NSTR,
        "api_key_hash": {**STR, "description": "Hash of the caller's key (never the key)."},
        "model": NSTR, "latency_ms": {**INT, "nullable": True}, "ttft_ms": {**INT, "nullable": True},
        "prompt_tokens": {**INT, "nullable": True}, "completion_tokens": {**INT, "nullable": True},
        "total_tokens": {**INT, "nullable": True}, "tool_name": NSTR, "outcome": NSTR, "error_code": NSTR,
        "detail": {"type": "object"},
        "cost_usd": {**NUM, "nullable": True,
                     "description": "US$ of an llm_call, priced when it was made; null when unknown or for other types."},
        "input_cost_usd": {**NUM, "nullable": True}, "output_cost_usd": {**NUM, "nullable": True},
    }, desc="Never carries message text, tool arguments or results, instructions or keys."),
    "CostTotals": obj({
        "cost_usd": {**NUM, "description": "US$ of the calls with a known price."},
        "input_cost_usd": NUM, "output_cost_usd": NUM, "prompt_tokens": INT, "completion_tokens": INT,
        "calls": {**INT, "description": "Model calls that got an answer."},
        "unpriced_calls": {**INT, "description": "Calls whose model had no known price: tokens counted, cost not."},
        "cost_per_million_tokens": {**NUM, "nullable": True,
                                    "description": "Average US$ of 1M tokens, over the calls with a known price."},
    }, ["cost_usd", "input_cost_usd", "output_cost_usd", "prompt_tokens", "completion_tokens", "calls",
        "unpriced_calls", "cost_per_million_tokens"]),
    "CostGroup": {"allOf": [obj({"id": {**NSTR, "description": "Model, thread or assistant; null for calls without "
                                                              "an assistant."}}, ["id"]), S("CostTotals")]},
    "UsageCosts": obj({
        "total": S("CostTotals"),
        "by_model": {"type": "array", "items": S("CostGroup")},
        "by_thread": {"type": "array", "items": S("CostGroup")},
        "by_assistant": {"type": "array", "items": S("CostGroup")},
        "embeddings": {**obj({"total": S("CostTotals"), "by_operation": {"type": "array", "items": S("CostGroup")}},
                             ["total", "by_operation"]),
                       "description": "Only the embedding calls of the knowledge bases, also in the sums above. The id of each "
                                      "group is index (documents), search or check (the test of the model of a new base)."},
        "store": {**STR, "enum": ["memory", "postgres"],
                  "description": "memory: the totals cover only the last 1,000 audit events."},
    }, ["total", "by_model", "by_thread", "by_assistant", "embeddings", "store"],
        "Groups come most expensive first. Estimated at public prices; transcription, speech and images not counted."),
}


def list_of(item_schema):
    """A list whose items are the named schema, or the schema given (S(...) or obj(...))."""
    items = item_schema if isinstance(item_schema, dict) else S(item_schema)
    return obj({"object": {"type": "string", "enum": ["list"]}, "data": {"type": "array", "items": items},
                "first_id": NSTR, "last_id": NSTR, "has_more": BOOL})


# ---------------------------------------------------------------- endpoints

CHANNEL = {"id": "chn_7Yd2KsWq9LmX4vBn8RtZ1cHj", "object": "channel", "type": "telegram", "created_at": T0, "name": "Support",
           "bot": {"id": 123456789, "username": "example_support_bot"}, "bot_token_set": True, "bot_token_hint": "123456…WXYZ", "assistant_id": ASST_ID,
           "required_group_id": None, "refusal_text": "You do not have access to this service.",
           "failure_text": "Sorry, I could not answer now. Please try again.", "send_failure_text": True, "typing": True,
           "transcription_model": "openai:gpt-4o-mini-transcribe", "image_model": None, "audio_reply": "never", "speech_model": None,
           "speech_voice": None, "read_pdf": False, "keep_files": False, "active": False,
           "connection": {"status": "inactive", "error": None}}
CHANNEL.update({"welcome_text": None, "starter_prompts": [], "quick_replies": False, "allowed_origins": [], "block_bots": False,
                "messages_per_minute_per_ip": None, "messages_per_hour_per_visitor": None, "messages_per_day": None, "whatsapp": None})
WHATSAPP_CHANNEL = {**CHANNEL, "id": "chn_4Hj8TnPw2QxCv6Bm9LkRs3Zd", "type": "whatsapp", "name": "Store", "bot": None, "bot_token_set": False, "bot_token_hint": None,
                    "whatsapp": {"phone_number_id": "106540352242922", "display_phone": "+55 11 90000-0000", "verified_name": "Example Store",
                                 "access_token_hint": "EAAG…WXYZ", "app_secret_hint": "0a1b…e8f9", "allowed_numbers": [],
                                 "webhook_path": "/public/whatsapp/chn_4Hj8TnPw2QxCv6Bm9LkRs3Zd/webhook",
                                 "verify_token": "ExampleVerifyToken0000000000000A", "verified_at": None, "last_event_at": None}}
CHANNEL_ON = {**CHANNEL, "active": True, "connection": {"status": "connected", "error": None}}
CHANNEL_MSG = {"id": "chm_2Wn8PqLs5TzXv3KbRm9YcD7F", "object": "channel.message", "created_at": T0,
               "contact": {"id": "987654321", "name": "Ana Lima"}, "text": "How is the weather in Campinas?",
               "media": {"type": "audio", "duration": 4, "name": None, "url": None}, "thread_id": THREAD_ID,
               "message": {"status": "accepted", "error": None},
               "run": {"id": RUN_ID, "status": "completed", "error": None, "tool_calls": []},
               "output": {"status": "sent", "error": None}, "audio": None, "can_cancel": False, "can_retry": False}
CHANNEL_CONTACT = {"id": "987654321", "name": "Ana Lima", "thread_id": THREAD_ID}
CHANNEL_MSG_RUNNING = {**CHANNEL_MSG, "run": {**CHANNEL_MSG["run"], "status": "in_progress"},
                       "output": {"status": "pending", "error": None}, "can_cancel": True}


def e409(example):
    return {"status": "409", "desc": "Conflict", "schema": S("Error"), "example": example}


_step = lambda *values: obj({"status": {"type": "string", "enum": list(values)}, "error": NSTR})
WEB_FIELDS = ("welcome_text", "starter_prompts", "quick_replies", "allowed_origins", "block_bots",
              "messages_per_minute_per_ip", "messages_per_hour_per_visitor", "messages_per_day")
CHANNEL_FIELDS = {
    "type": {"type": "string", "enum": ["telegram", "whatsapp", "web"], "description": "Default telegram. Cannot be changed later."},
    "phone_number_id": {"type": "string", "description": "WhatsApp only, required: id of the number in Meta's panel (not the phone number). One number belongs to one channel."},
    "access_token": {"type": "string", "description": "WhatsApp only, required: Meta's access token. Write only; in an update, missing or empty keeps the current one."},
    "app_secret": {"type": "string", "description": "WhatsApp only, required: secret of the Meta app, which signs the notifications. Write only; in an update, missing or empty keeps the current one."},
    "allowed_numbers": {"type": "array", "items": STR, "description": "WhatsApp only: who is answered, as international numbers with only digits. Empty answers anyone."},
    "name": {"type": "string", "description": "Up to 100 characters."},
    "bot_token": {"type": "string", "description": "Token given by @BotFather. Write only: stored encrypted, never returned. "
                                                   "In an update, missing or empty keeps the current one."},
    "assistant_id": STR,
    "required_group_id": {**NSTR, "description": "Telegram group id (or @name): only its members are answered. null answers anyone. "
                                                 "The bot should be an administrator of the group."},
    "refusal_text": {"type": "string", "description": "Sent to who is not in the required group."},
    "typing": {"type": "boolean", "description": "Shows the bot typing while the assistant answers. Default true."},
    "failure_text": {"type": "string", "description": "Sent when there is no answer (run failed, cancelled, expired...)."},
    "send_failure_text": {"type": "boolean", "description": "Whether the contact gets failure_text when there is no answer. Default true."},
    "transcription_model": {**NSTR, "description": "Turns received audio into text, as `openai:model` (only the `openai` provider). null ignores audio."},
    "image_model": {**NSTR, "description": "Turns received images into text, as `provider:model`; it must read images. null ignores images."},
    "audio_reply": {"type": "string", "enum": ["never", "on_audio", "always"],
                    "description": "When the answer also goes as a voice message: never (default), only to who sent audio, or always. "
                                   "The text is always sent."},
    "speech_model": {**NSTR, "description": "Turns the answer into voice, as `openai:model`. Required unless audio_reply is never."},
    "speech_voice": {**NSTR, "description": "Voice of the speech model, such as alloy. Required unless audio_reply is never."},
    "read_pdf": {"type": "boolean", "description": "Reads received PDFs, up to 10 MB; scanned pages need image_model. Default false (PDFs are ignored)."},
    "keep_files": {"type": "boolean", "description": "Stores the files received until their message is deleted. Default false (only the text is kept)."},
    "welcome_text": {**NSTR, "description": "Web only: first message the visitor sees, up to 1,000 characters."},
    "starter_prompts": {"type": "array", "items": STR, "description": "Web only: up to 6 buttons shown before the first message, 120 characters each."},
    "quick_replies": {"type": "boolean", "description": "Web only: the assistant may end an answer with a menu of options. Default false."},
    "allowed_origins": {"type": "array", "items": STR, "description": "Web only: sites that may embed the chat, such as `https://shop.example.com` or `https://*.example.com`, up to 20. Empty refuses every site; the chat page of the server always works."},
    "block_bots": {"type": "boolean", "description": "Web only: refuses requests without a browser User-Agent. Default false."},
    "messages_per_minute_per_ip": {"type": "integer", "nullable": True, "description": "Web only: null uses the default of the server."},
    "messages_per_hour_per_visitor": {"type": "integer", "nullable": True, "description": "Web only: null uses the default of the server."},
    "messages_per_day": {"type": "integer", "nullable": True, "description": "Web only, for the whole channel: null uses the default of the server."},
}
SCHEMAS.update({
    "ChannelRequest": obj(CHANNEL_FIELDS),
    "Channel": obj({"id": STR, "object": STR, "type": {"type": "string", "enum": ["telegram", "whatsapp", "web"]}, "created_at": {"type": "integer"},
                    "name": STR, "bot": {"anyOf": [obj({"id": {"type": "integer"}, "username": STR}), {"type": "null"}], "description": "Only in Telegram channels."}, "bot_token_set": BOOL,
                    "bot_token_hint": {**NSTR, "description": "Start and last 4 characters of the token, to recognize it."},
                    "assistant_id": STR, "required_group_id": NSTR, "refusal_text": STR, "failure_text": STR, "send_failure_text": BOOL, "typing": BOOL,
                    **{f: CHANNEL_FIELDS[f] for f in ("transcription_model", "image_model", "audio_reply", "speech_model", "speech_voice", "read_pdf", "keep_files",
                                                         *WEB_FIELDS)},
                    "active": BOOL,
                    "connection": _step("inactive", "connecting", "connected", "error"),
                    "whatsapp": {"anyOf": [obj({"phone_number_id": STR, "display_phone": STR, "verified_name": STR, "access_token_hint": NSTR, "app_secret_hint": NSTR,
                                                "allowed_numbers": {"type": "array", "items": STR},
                                                "webhook_path": {**STR, "description": "Goes after the public address of the server, in Meta's panel."},
                                                "verify_token": STR, "verified_at": {"type": ["integer", "null"]}, "last_event_at": {"type": ["integer", "null"]}}), {"type": "null"}],
                                 "description": "null in Telegram channels. The times are null until Meta calls the webhook."}}),
    "ChannelContact": obj({"id": {**STR, "description": "Telegram user id, WhatsApp number, or Meta's id of who hides the number."}, "name": STR,
                           "thread_id": {**NSTR, "description": "null: the next message starts a new thread."}}),
    "ChannelContactRequest": obj({"thread_id": {**NSTR, "description": "An existing thread, or null to start a new one."}}, ["thread_id"]),
    "ChannelMessage": obj({
        "id": STR, "object": STR, "created_at": {"type": "integer"}, "contact": obj({"id": STR, "name": STR}),
        "text": {"type": "string", "description": "What the assistant gets. For files, the caption until they are read."},
        "media": {"anyOf": [obj({"type": {"type": "string", "enum": ["audio", "image", "document"]}, "duration": {"type": ["integer", "null"]},
                                "name": NSTR, "url": {**NSTR, "description": "`/media/{id}` path of the file; null unless keep_files was on."}}), {"type": "null"}],
                  "description": "What was sent instead of a text; `duration` in seconds, for audio; `name` for documents. null for a text."},
        "thread_id": NSTR, "message": _step("queued", "reading", "accepted", "rejected", "failed", "cancelled"),
        "run": obj({"id": NSTR, "status": {**NSTR, "description": "Status of the /v1 run; null without a run."}, "error": NSTR,
                    "tool_calls": {"type": "array", "description": "Calls to answer with submit_tool_outputs, in requires_action.",
                                   "items": obj({"id": STR, "name": STR, "arguments": STR})}}),
        "output": _step("pending", "sending", "sent", "notice_sent", "notice_skipped", "failed"),
        "audio": {"anyOf": [_step("pending", "sent", "failed", "skipped"), {"type": "null"}],
                  "description": "The voice message sent after the text; a failure here does not fail `output`. null when not asked for."},
        "can_cancel": BOOL, "can_retry": BOOL}),
})

FLOW_ID = "flow_jzcFQaX7O9GctsgYIevCnAOW"
FCONN_ID = "fconn_YZl7nd1EhfFu5PUNZjqHM1al"
FEXEC_ID = "fexec_rj1ZDSUVnTlOlVjBcqMOYn6i"
FLOW_TRIGGER = {"name": "get_order", "description": "Looks up an order by its code and returns its status. Use it when the customer asks about an order.",
                "parameters": {"type": "object", "properties": {"order_id": {"type": "string", "description": "Order code, like A1001"}},
                               "required": ["order_id"]}}
FLOW_BODY = {"name": "Order lookup", "trigger": FLOW_TRIGGER,
             "nodes": [{"id": "set_1", "type": "set", "config": {"operations": [
                           {"op": "set", "path": "msg.payload", "value": {"order_id": "{{msg.payload.order_id}}", "status": "shipped"}}]}},
                       {"id": "output_1", "type": "tool-output", "config": {"path": "msg.payload"}}],
             "edges": [{"source": "trigger", "source_port": "0", "target": "set_1"},
                       {"source": "set_1", "source_port": "0", "target": "output_1"}]}
_pos = lambda nodes: [{**n, "error_port": False, "position": {"x": 300.0 * (i + 1), "y": 0.0}} for i, n in enumerate(nodes)]
FLOW = {"id": FLOW_ID, "object": "flow", "name": "Order lookup", "status": "draft", "published_version": None, "tool_name": "get_order",
        "declared_name": "get_order", "draft_changed": True, "trigger": {**FLOW_TRIGGER, "position": {"x": 0.0, "y": 0.0}}, "nodes": _pos(FLOW_BODY["nodes"]),
        "edges": FLOW_BODY["edges"], "versions": [], "last_test_arguments": None, "created_at": T0, "updated_at": T0}
FLOW_PUBLISHED = {**FLOW, "status": "published", "published_version": 1, "draft_changed": False,
                  "versions": [{"version": 1, "published_at": T0 + 60}], "updated_at": T0 + 60}
FLOW_RESULT = "{\"order_id\":\"A1001\",\"status\":\"shipped\"}"
FLOW_EXEC = {"id": FEXEC_ID, "object": "flow_execution", "flow_id": FLOW_ID, "flow_version": "draft", "status": "success",
             "started_at": T0 + 30, "duration_ms": 3, "result": FLOW_RESULT}
FLOW_EXEC_STEPS = {**FLOW_EXEC, "steps": [
    {"node_id": "trigger", "node_type": "tool", "port": "0", "input": None, "output": {"payload": {"order_id": "A1001"}}, "duration_ms": 0},
    {"node_id": "set_1", "node_type": "set", "port": "0", "input": {"payload": {"order_id": "A1001"}},
     "output": {"payload": {"order_id": "A1001", "status": "shipped"}}, "duration_ms": 1},
    {"node_id": "output_1", "node_type": "tool-output", "port": None, "input": {"payload": {"order_id": "A1001", "status": "shipped"}},
     "output": {"order_id": "A1001", "status": "shipped"}, "duration_ms": 0}]}
FLOW_EXEC_CHAT = {**FLOW_EXEC, "id": "fexec_9pQw2LmZx4KcTn7RbVs1YhGd", "flow_version": 1, "thread_id": THREAD_ID, "run_id": RUN_ID,
                  "tool_call_id": CALL_ID, "started_at": T0 + 120}
FCONN_HTTP = {"id": FCONN_ID, "object": "flow_connection", "name": "Shop API", "type": "http",
              "http": {"base_url": "https://api.example.com", "auth": {"type": "bearer", "secret_set": True}, "headers": {"Accept": "application/json"}},
              "secret_set": True, "created_at": T0, "updated_at": T0}
FCONN_PG = {"id": "fconn_4Rt8WqLz2MnXk7PbYc5VdJ1s", "object": "flow_connection", "name": "Shop database", "type": "postgres",
            "postgres": {"host": "db.example.com", "port": 5432, "database": "shop", "username": "reader", "ssl_mode": "require",
                         "provider": "postgres", "transaction_pooler": False, "secret_set": True},
            "secret_set": True, "created_at": T0, "updated_at": T0}
_node = obj({"id": STR, "type": {"type": "string", "enum": ["http-request", "postgres", "switch", "set", "tool-output"]},
             "config": {"type": "object", "additionalProperties": True,
                        "description": "Per type. http-request: method, connection or url, path, headers, body, timeout_seconds. "
                                       "postgres: connection, sql (with :name), params (name → expression), read_only (default true). "
                                       "switch: property, mode (first or all), rules [{op, value, value2}]. "
                                       "set: operations [{op: set|delete, path, value}]. tool-output: path (default msg.payload)."},
             "error_port": {**BOOL, "description": "Adds the error output: a failure goes out through it with msg.error."},
             "position": {"type": "object", "description": "{x, y} on the editor canvas; the engine ignores it."}}, ["id", "type"])
_edge = obj({"source": {**STR, "description": "Node id, or trigger."},
             "source_port": {**STR, "description": "\"0\", \"1\"… (one per output; a Switch has one per rule) or \"error\"."},
             "target": STR}, ["source", "source_port", "target"])
_trigger = obj({"name": {**STR, "description": "The tool name the model calls: 1 to 64 letters, digits, '_' or '-'."},
                "description": STR, "parameters": JSON_SCHEMA, "position": {"type": "object"}}, ["name"])
_flow_fields = {"name": STR, "trigger": _trigger, "nodes": {"type": "array", "items": _node}, "edges": {"type": "array", "items": _edge}}
_conn_fields = {
    "name": {**STR, "description": "Unique."}, "type": {"type": "string", "enum": ["http", "postgres"]},
    "http": obj({"base_url": STR, "auth": obj({"type": {"type": "string", "enum": ["none", "bearer", "basic", "header"]},
                                               "username": {**STR, "description": "basic only."},
                                               "header_name": {**STR, "description": "header only."},
                                               "secret": {**STR, "description": "Token, password or header value. Write only; missing or empty keeps the current one."}}),
                 "headers": {"type": "object", "additionalProperties": {"type": "string"}}}),
    "postgres": obj({"host": STR, "port": INT, "database": STR, "username": STR,
                     "password": {**STR, "description": "Write only; missing or empty keeps the current one."},
                     "ssl_mode": {"type": "string", "enum": ["disable", "require", "verify-full"]},
                     "provider": {"type": "string", "enum": ["postgres", "supabase"],
                                  "description": "Only for the screen (icon and hints); default postgres."},
                     "transaction_pooler": {**BOOL, "description": "Behind a pooler in transaction mode (Supabase on 6543, PgBouncer): "
                                                                   "the driver uses no server-side prepared statements. Default false."}})}
SCHEMAS.update({
    "FlowRequest": obj(_flow_fields, ["trigger", "nodes", "edges"]),
    "Flow": obj({"id": STR, "object": STR, **_flow_fields,
                 "status": {"type": "string", "enum": ["draft", "published"]},
                 "published_version": {"type": "integer", "nullable": True}, "tool_name": STR,
                 "declared_name": {**STR, "description": "The name assistants declare for this flow: the published tool, the last "
                                   "published one when unpublished, or the draft's trigger when never published."},
                 "draft_changed": {**BOOL, "description": "The draft differs from the published version."},
                 "versions": {"type": "array", "items": obj({"version": INT, "published_at": INT})},
                 "last_test_arguments": {"type": "object", "nullable": True},
                 "created_at": INT, "updated_at": INT}),
    "FlowTestRequest": obj({"arguments": {"type": "object", "description": "The tool arguments, checked against the trigger's schema."}}),
    "FlowExecution": obj({"id": STR, "object": STR, "flow_id": STR,
                          "flow_version": {"description": "The published version, or \"draft\" for a test.", "oneOf": [INT, STR]},
                          "thread_id": {**STR, "description": "Only for a call from a conversation."}, "run_id": STR, "tool_call_id": STR,
                          "status": {"type": "string", "enum": ["success", "error", "limit"]},
                          "started_at": INT, "duration_ms": INT,
                          "result": {**STR, "description": "What the model received, as JSON text."}, "error": STR,
                          "steps": {"type": "array", "description": "Only in the detail and the test. Input and output cut at 64 KB, secrets as ***.",
                                    "items": obj({"node_id": STR, "node_type": STR, "port": NSTR, "input": {}, "output": {},
                                                  "duration_ms": INT, "error": STR})}}),
    "FlowConnectionRequest": obj(_conn_fields, ["name", "type"]),
    "FlowConnection": obj({"id": STR, "object": STR, "name": STR, "type": {"type": "string", "enum": ["http", "postgres"]},
                           "http": obj({"base_url": STR, "auth": obj({"type": STR, "username": STR, "header_name": STR, "secret_set": BOOL}),
                                        "headers": {"type": "object", "additionalProperties": {"type": "string"}}}),
                           "postgres": obj({"host": STR, "port": INT, "database": STR, "username": STR, "ssl_mode": STR,
                                            "provider": STR, "transaction_pooler": BOOL, "secret_set": BOOL}),
                           "secret_set": BOOL, "created_at": INT, "updated_at": INT}),
    "DbFilter": obj({"column": {**STR, "description": "A column of the table, as the catalog names it."},
                     "op": {"type": "string", "enum": ["eq", "neq", "lt", "lte", "gt", "gte", "contains", "is_null", "not_null"],
                            "description": "contains: part of the value as text, case ignored, % and _ taken literally."},
                     "value": {"description": "Sent as a parameter, typed by the column. Not used by is_null and not_null."}},
                    ["column", "op"]),
    "DbTable": obj({"name": STR, "kind": {"type": "string", "enum": ["table", "view", "materialized_view", "foreign_table"]},
                    "estimated_rows": {**INT, "nullable": True, "description": "From the planner statistics; null for a view "
                                                                                  "or a table never analyzed."}}),
    "DbStructure": obj({"object": STR, "schema": STR, "name": STR, "kind": STR, "estimated_rows": {**INT, "nullable": True},
                        "columns": {"type": "array", "items": obj({"name": STR, "type": STR, "nullable": BOOL, "default": NSTR,
                                                                   "primary_key": BOOL})},
                        "foreign_keys": {"type": "array", "items": obj({"name": STR, "columns": {"type": "array", "items": STR},
                                                                        "ref_schema": STR, "ref_table": STR,
                                                                        "ref_columns": {"type": "array", "items": STR}})},
                        "indexes": {"type": "array", "items": obj({"name": STR, "columns": {"type": "array", "items": STR},
                                                                   "unique": BOOL, "primary": BOOL})}}),
    "DbRowsRequest": obj({"limit": {**INT, "description": "1 to 200, default 50."}, "offset": {**INT, "description": "Default 0."},
                          "order_by": {**STR, "description": "A column; default: the primary key."},
                          "direction": {"type": "string", "enum": ["asc", "desc"]},
                          "filters": {"type": "array", "items": S("DbFilter"), "description": "Combined with AND."}}),
    "DbCell": obj({"row": INT, "column": STR}),
    "DbRows": obj({"object": STR, "columns": {"type": "array", "items": STR},
                   "rows": {"type": "array", "items": {"type": "object"}, "description": "One object per row, by column name. "
                            "Numbers, booleans, JSON and arrays keep their JSON type; dates, UUIDs and bytea (base64) come as text."},
                   "limit": INT, "offset": INT, "has_more": BOOL,
                   "truncated_cells": {"type": "array", "items": S("DbCell"), "description": "Cells cut at 10 000 characters."},
                   "duration_ms": INT}),
    "DbCountRequest": obj({"filters": {"type": "array", "items": S("DbFilter")}}),
    "DbCount": obj({"object": STR, "count": INT, "duration_ms": INT}),
    "DbQueryRequest": obj({"sql": {**STR, "description": "One statement starting with SELECT, WITH, TABLE, VALUES, EXPLAIN or SHOW."},
                           "params": {"type": "object", "additionalProperties": STR,
                                      "description": "Values for the :name parameters of the SQL, sent as parameters as a Postgres node does. "
                                                     "Without it the SQL goes as it is, so ? and : are plain text. A :name without a value answers 400."}},
                          ["sql"]),
    "RunStepToolCall": obj({"id": STR, "type": {**STR, "enum": ["function"]},
                            "function": obj({"name": STR, "arguments": STR,
                                             "output": {**STR, "description": "Absent while a client tool has no result. Cut at 16 000 characters."},
                                             "output_truncated": BOOL}),
                            "kind": {**STR, "enum": ["flow", "client", "system", "internal", "mcp", "unknown"], "description": "Server field: who ran the tool."},
                            "duration_ms": {**INT, "description": "Server field."},
                            "mcp": obj({"server_id": STR, "server_label": STR,
                                        "error_code": {**STR, "description": "Only when the call failed: mcp_timeout, mcp_unavailable, mcp_unauthorized, mcp_tool_error..."}},
                                       desc="Server field, for a tool of an MCP server."),
                            "flow_execution": obj({"flow_id": STR, "id": STR, "status": STR, "duration_ms": INT},
                                                  desc="Server field, for a flow tool: GET /flows/{flow_id}/executions/{id} has the node steps.")}),
    "RunStep": obj({"id": STR, "object": {**STR, "enum": ["thread.run.step"]}, "created_at": INT, "run_id": STR, "thread_id": STR,
                    "assistant_id": STR, "type": {**STR, "enum": ["tool_calls", "message_creation"]},
                    "status": {**STR, "description": "in_progress while a tool has no result, else completed."}, "completed_at": INT,
                    "step_details": obj({"type": STR, "tool_calls": {"type": "array", "items": S("RunStepToolCall")},
                                         "message_creation": obj({"message_id": STR})}),
                    "model": {**STR, "description": "Server field: the model call that made the step."},
                    "usage": obj({"prompt_tokens": INT, "completion_tokens": INT, "total_tokens": INT}),
                    "latency_ms": {**INT, "description": "Server field."}}),
    "DbQueryResult": obj({"object": STR, "columns": {"type": "array", "items": STR, "description": "A repeated name gets a suffix: id_2."},
                          "rows": {"type": "array", "items": {"type": "object"}},
                          "truncated": {**BOOL, "description": "Cut at AGENT_FLOWS_POSTGRES_MAX_ROWS rows or AGENT_FLOWS_MAX_MSG_BYTES."},
                          "truncated_cells": {"type": "array", "items": S("DbCell")}, "duration_ms": INT}),
    "FlowConnectionTest": obj({"ok": BOOL, "status": {**INT, "description": "HTTP status, for an http connection."},
                               "duration_ms": INT, "error": {**STR, "description": "Why it failed, without secrets."}}),
})

E404_FCONN = {"status": "404", "desc": "Not found", "schema": {"$ref": "#/components/schemas/Error"},
              "example": {"error": {"message": "No flow connection found with id 'fconn_nope'.", "code": "not_found"}}}

# Path parameters use {name} and map to Postman variables {{var}}.
MCP_ID = "mcps_4Rt8WqLz2MnXk7PbYc5VdJ1s"
MCP_TOOL = {"name": "web_search_exa", "description": "Search the web for any topic.", "read_only": True, "available": True,
            "parameters": {"type": "object", "properties": {"query": {"type": "string"}}, "required": ["query"]}}
MCP_SERVER = {"id": MCP_ID, "object": "mcp_server", "name": "Exa", "url": "https://mcp.exa.ai/mcp", "auth": {"type": "none", "secret_set": False},
              "tools": [MCP_TOOL], "tools_updated_at": T0, "assistants": [], "created_at": T0, "updated_at": T0}
MCP_CHANGES = {"digest": "9f2c51d0", "added": [], "removed": [],
               "changed": [{"name": "web_search_exa", "before": MCP_TOOL, "after": {**MCP_TOOL, "description": "Search the web and the news."}}]}
MCP_CHANGED = {"error": {"message": "The tools of this MCP server changed. Review the changes and send their digest to accept them.", "code": "mcp_tools_changed", "changes": MCP_CHANGES}}
KNOWLEDGE_BASE = {"id": BASE_ID, "name": "Catalog", "description": "Prices and products", "embedding_model": "openai:text-embedding-3-small",
                  "created_at": T0, "documents": {"total": 1, "completed": 1, "in_progress": 0, "failed": 0}, "chunks": 42,
                  "assistants": [{"id": ASST_ID, "name": "Store", "chunks": 42, "over_limit": False}]}
KNOWLEDGE_DOC = {"id": FILE_ID, "name": "catalog.pdf", "mime_type": "application/pdf", "size": 182034, "status": "completed", "error_code": None,
                 "error": None, "source_url": None, "skipped_pages": 2, "skipped_page_numbers": [1, 24], "chunks": 42, "tokens": 21350, "created_at": T0}
KNOWLEDGE_DOC_NEW = {**KNOWLEDGE_DOC, "status": "in_progress", "chunks": 0, "tokens": 0}
V1_FILE = {"id": FILE_ID, "object": "file", "bytes": 182034, "created_at": T0, "filename": "catalog.pdf", "purpose": "assistants", "status": "processed"}
VECTOR_STORE = {"id": BASE_ID, "object": "vector_store", "created_at": T0, "name": "Catalog", "usage_bytes": 182034,
                "file_counts": {"in_progress": 0, "completed": 1, "failed": 0, "cancelled": 0, "total": 1}, "status": "completed",
                "expires_after": None, "expires_at": None, "last_active_at": T0, "metadata": {}}
VECTOR_STORE_FILE = {"id": FILE_ID, "object": "vector_store.file", "usage_bytes": 182034, "created_at": T0, "vector_store_id": BASE_ID,
                     "status": "completed", "last_error": None,
                     "chunking_strategy": {"type": "static", "static": {"max_chunk_size_tokens": 600, "chunk_overlap_tokens": 100}}, "attributes": {}}
FILE_BATCH = {"id": BATCH_ID, "object": "vector_store.file_batch", "created_at": T0, "vector_store_id": BASE_ID, "status": "completed",
              "file_counts": VECTOR_STORE["file_counts"]}
UNAVAILABLE = "Knowledge bases need PostgreSQL with pgvector: set AGENT_STORE=postgres and DATABASE_URL."
EMBEDDING_MODELS = [
    {"id": "openai:text-embedding-3-small", "recommended": True, "price": 0.02, "note": "Low cost: the default choice."},
    {"id": "openai:text-embedding-3-large", "recommended": False, "price": 0.13, "note": "Better results, costs more and takes twice the space."}]
FILE_PART = {"type": "string", "format": "binary", "description": "PDF, TXT or Markdown (UTF-8), up to 20 MB."}
LIST_QUERY = [("limit", "integer", "1 to 100; default 20.", None), ("order", "string", "`desc` (default) or `asc`, by creation.", None),
              ("after", "string", "Items after this id.", None), ("before", "string", "Items before this id.", None)]
FILTER_QUERY = [("filter", "string", "Only files with this status: in_progress, completed or failed.", None)]


def e413(v1=False):
    return {"status": "413", "desc": "File too large", "schema": S("V1Error" if v1 else "Error"),
            "example": err("The file is larger than 20 MB, the limit.", "file_too_large", v1, "file")}


PATH_VARS = {
    "conversationId": ("conversation_id", "Thread id of the sync API (POST /threads)."),
    "threadId": ("thread_id", "Thread id (thread_...)."),
    "runId": ("run_id", "Run id (run_...)."),
    "messageId": ("message_id", "Message id (msg_...)."),
    "assistantId": ("assistant_id", "Assistant id (asst_...)."),
    "name": ("tool_name", "Tool name."),
    "channelId": ("channel_id", "Channel id (chn_...)."),
    "contactId": ("contact_id", "Contact id: the Telegram user id."),
    "channelMessageId": ("channel_message_id", "Channel message id (chm_...)."),
    "flowId": ("flow_id", "Flow id (flow_...)."),
    "executionId": ("execution_id", "Flow execution id (fexec_...)."),
    "connectionId": ("flow_connection_id", "Flow connection id (fconn_...)."),
    "schema": ("db_schema", "Schema name, as the catalog has it (e.g. public)."),
    "table": ("db_table", "Table or view name, as the catalog has it (case matters)."),
    "baseId": ("knowledge_base_id", "Knowledge base or vector store id (vs_...)."),
    "mcpServerId": ("mcp_server_id", "MCP server id (mcps_...)."),
    "documentId": ("file_id", "Document id, the same as the id of its file (file-...)."),
    "fileId": ("file_id", "File id (file-...)."),
    "batchId": ("file_batch_id", "File batch id (vsfb_...)."),
    "providerId": ("provider_id", "LLM provider id: openai, anthropic, openrouter, gemini or xai."),
    "mediaId": ("media_id", "Media id (med_...), the last segment of a `/media/{id}` path of the history."),
}
PAGINATION = [
    ("limit", "integer", "1 to 100, default 20.", "20"),
    ("order", "string", "desc (default) or asc, by creation time.", "desc"),
    ("after", "string", "Cursor: id to start after.", None),
    ("before", "string", "Cursor: id to end before.", None),
]
GLOBAL_WARNING = ("\n\n> ⚠️ Changes a **global** setting of the server for every client (kept in memory until "
                  "restart). Avoid running it against production while others use it.")


def ok(schema, example, status="200", desc="OK", content_type="application/json"):
    return {"status": status, "desc": desc, "schema": schema, "example": example, "content_type": content_type}


def e400(example, v1=False):
    return {"status": "400", "desc": "Invalid request", "schema": S("V1Error" if v1 else "Error"), "example": example}


def plain_list(items):
    """The lists of the table viewer: no ids, so no cursors."""
    return {"object": "list", "data": items, "first_id": None, "last_id": None, "has_more": False}


def e404x(example):
    return {"status": "404", "desc": "Not found", "schema": S("Error"), "example": example}


def e404(what, v1=False):
    return {"status": "404", "desc": "Not found", "schema": S("V1Error" if v1 else "Error"),
            "example": err("No tool found with name 'does_not_exist'." if what == "tool"
                           else f"No {what} found with id '{what}_nope'.", "not_found", v1)}


FOLDERS = [
    ("Health and diagnostics", "Checks that need no data: liveness, the running version and a real model call.", [
        dict(id="health", name="Health check", method="GET", path="/health", auth=False,
             desc="Liveness check of the backend. Open (no API key) and does not call the model.",
             responses=[ok(obj({"status": STR}), {"status": "UP"})]),
        dict(id="version", name="Version", method="GET", path="/version",
             desc="The version of the backend and when it was built (ISO 8601, UTC). Needs the API key, unlike the "
                  "health check, so a visitor cannot tell which version is installed. `built_at` is null when the build "
                  "did not record it; `version` is `dev` outside a Gradle build.",
             responses=[ok(obj({"version": STR, "built_at": {**STR, "format": "date-time", "nullable": True}}),
                           {"version": "0.1.0", "built_at": "2026-12-22T18:40:00Z"})]),
        dict(id="jokeGet", name="Random joke (LLM check)", method="GET", path="/ai/joke",
             desc="Asks the model for a joke on random terms: a quick end-to-end check of the provider. "
                  "Reports which model answered and the latency.",
             query=[("model", "string", "Optional model (alias, provider:model or plain name).", None)],
             responses=[ok(S("JokeResponse"), {"adjective": "short", "content": "programmers",
                                               "joke": "Why did the programmer go to the doctor? Too many **bugs**!",
                                               "provider": "openai", "model": "gpt-5.4-mini-2026-03-17", "latency_ms": 1848})]),
        dict(id="jokePost", name="Joke on a topic (LLM check)", method="POST", path="/ai/joke",
             desc="Same as the GET, choosing the terms. Both fields are optional (up to 100 characters).",
             query=[("model", "string", "Optional model.", None)],
             body={"adjective": "short", "content": "programmers"}, body_schema=S("JokeRequest"),
             responses=[ok(S("JokeResponse"), {"adjective": "short", "content": "programmers",
                                               "joke": "Why did the programmer go to the doctor? Too many **bugs**!",
                                               "provider": "openai", "model": "gpt-5.4-mini-2026-03-17", "latency_ms": 1848}),
                        e400(err("adjective must have at most 100 characters", "invalid_request"))]),
    ]),
    ("Chat (sync API)", """\
An API of this server, not of OpenAI: one call per user message and the answer in the response, for
integrations that want an answer and not a protocol (a chat widget, n8n or Make with one HTTP node, a
WhatsApp or ERP integration). The `/v1` routes copy the OpenAI Assistants API instead, for code made for it:
add the message, create the run, poll it, read the messages. Both work on the same threads:
`conversation_id` here is the same id as `thread_id` in `/v1`, so a conversation can go on in either.

Flow:

1. `POST /threads` creates a conversation and returns `conversation_id` (saved to `{{conversation_id}}`).
2. `POST /chat` sends a message. The answer is either `type: message` or `type: tool_call`.
3. On `tool_call`, run the tool on your side and send the result with `POST /tools/result`; the answer is
   again a message or another tool call.

System tools (`calculate`, `get_current_datetime`, `date_calc`, `convert_timezone`) run on the server
and never reach the client. Calls on the same thread are serialized (a second call waits for the first),
and a thread with an active `/v1` run does not accept `/chat` messages (`400`).""", [
        dict(id="createSyncThread", name="Create thread", method="POST", path="/threads",
             desc="Creates an empty conversation. A thread belongs to no assistant: each `/chat` message "
                  "can name the assistant that answers.",
             save={"conversation_id": "conversation_id"},
             responses=[ok(S("ConversationId"), {"conversation_id": THREAD_ID})]),
        dict(id="listSyncThreads", name="List thread ids", method="GET", path="/threads",
             desc="Ids of every conversation (also the ones created through `/v1`).",
             responses=[ok({"type": "array", "items": STR}, [THREAD_ID, "thread_JS2CMpgPnVqjCtwqCCD1mDiZ"])]),
        dict(id="listThreadSummaries", name="List thread summaries", method="GET", path="/threads/summaries",
             desc="Conversations with title (start of the first user message), assistant, message count and "
                  "last activity; used by the playground's sidebar.",
             responses=[ok({"type": "array", "items": S("ThreadSummary")}, [
                 {"conversation_id": THREAD_ID, "created_at": T0, "assistant_id": ASST_ID,
                  "title": "How is the weather in Campinas?", "message_count": 4, "last_activity_at": T0 + 60, "contact": None}])]),
        dict(id="chat", name="Send message", method="POST", path="/chat",
             desc="Sends the user's message and answers with the model's reply, or with a client tool call. "
                  "With `assistant_id`, the assistant's model, instructions and tools answer; without it, "
                  "the global model (`/model`), system prompt (`/system-prompt`) and tool catalog (`/tools`). "
                  "Each accepted message is recorded as a run of the thread with `metadata.source` `playground` (see "
                  "`/v1/threads/{thread_id}/runs` and its steps, and `GET /playground/messages`); it never blocks the thread.",
             body={"conversation_id": "{{conversation_id}}", "prompt": "What is 17 * 23?"},
             postman_body={"conversation_id": "{{conversation_id}}", "prompt": "How is the weather in Campinas?"},
             body_schema=S("ChatRequest"),
             responses=[ok(S("ChatReply"), REPLY_MESSAGE, desc="A message, or a tool call (see the next example)"),
                        e400(err("conversation_id and prompt (or images or files) are required", "invalid_request")),
                        e404("thread")],
             extra_examples=[("Tool call reply", {"conversation_id": "{{conversation_id}}", "prompt": "How is the weather in Campinas?"}, REPLY_TOOL),
                             ("Reply with a generated image (AGENT_IMAGE_MODEL set)",
                              {"conversation_id": "{{conversation_id}}", "prompt": "Draw an orange cat"},
                              {"type": "message", "content": "Here is your orange cat.",
                               "metadata": {"latency_ms": 18450, "ttft_ms": 18450, "total_tokens": 612, "model": "gpt-5.4-mini-2026-03-17"},
                               "images": [f"/media/{MEDIA_ID}"]}),
                             ("Message with an image", {"conversation_id": "{{conversation_id}}", "prompt": "What is in this image?",
                                                        "images": [TINY_PNG]},
                              {"type": "message", "content": "A single white pixel.",
                               "metadata": {"latency_ms": 1840, "ttft_ms": 1650, "total_tokens": 290, "model": "google/gemini-3-flash-preview"}}),
                             ("Message with a PDF", {"conversation_id": "{{conversation_id}}", "prompt": "What is the total?",
                                                     "files": [{"name": "invoice.pdf", "data": "data:application/pdf;base64,JVBERi0xLjQK..."}]},
                              {"type": "message", "content": "The total is $382.50.",
                               "metadata": {"latency_ms": 1320, "ttft_ms": 1180, "total_tokens": 240, "model": "gpt-5.4-mini-2026-03-17"}})],
             save_tool_call=True),
        dict(id="listPlaygroundMessages", name="List playground messages", method="GET", path="/playground/messages",
             desc="The runs of the playground (`POST /chat` with the playground key), newest first: the input, the status, the tools called "
                  "(how many failed) and the start of the answer. A `POST /chat` made with a key of `AGENT_API_KEYS` is in "
                  "`GET /api-runs`. The steps of each are in `/v1/threads/{thread_id}/runs/{run_id}/steps`.",
             query=[("assistant_id", "string", "One assistant; `none` for messages without one.", None),
                    ("limit", "integer", "1 to 100, default 50.", "50"),
                    ("before", "string", "Cursor: the last run_id of the previous page.", None)],
             responses=[ok(list_of("PlaygroundMessage"), {"object": "list", "first_id": RUN_ID, "last_id": RUN_ID, "has_more": False, "data": [{
                 "run_id": RUN_ID, "thread_id": THREAD_ID, "assistant_id": ASST_ID, "status": "completed",
                 "model": "openai:gpt-5.4-mini", "created_at": T0, "completed_at": T0 + 3,
                 "usage": {"prompt_tokens": 410, "completion_tokens": 38, "total_tokens": 448},
                 "last_error": None, "incomplete_reason": None,
                 "input": {"message_id": "msg_abc123", "text": "Look up order A1002", "input_truncated": None, "images": 0, "files": 0, "earlier_messages": 0},
                 "tools": {"count": 1, "failed": 0, "names": ["get_order"]},
                 "answer": "Order A1002 was shipped yesterday."}]}),
                        e400(err("No playground run found with id 'run_x'.", "invalid_request"))]),
        dict(id="listApiRuns", name="List API runs", method="GET", path="/api-runs",
             desc="The runs that came from programs, newest first: every `/v1` run, whatever the key, and every `POST /chat` "
                  "made with a key of `AGENT_API_KEYS`. The same fields as `GET /playground/messages`, plus `entry`, `caller` "
                  "(the hash of the key) and `playground_key`. Runs stored before this list existed are not in it.",
             query=[("assistant_id", "string", "One assistant; `none` for runs without one.", None),
                    ("caller", "string", "Only the runs of one key: its hash, as in `caller`.", None),
                    ("limit", "integer", "1 to 100, default 50.", "50"),
                    ("before", "string", "Cursor: the last run_id of the previous page.", None)],
             responses=[ok(list_of("ApiRun"), {"object": "list", "first_id": RUN_ID, "last_id": RUN_ID, "has_more": False, "data": [{
                 "run_id": RUN_ID, "thread_id": THREAD_ID, "assistant_id": ASST_ID, "status": "requires_action",
                 "model": "openai:gpt-5.4-mini", "created_at": T0, "completed_at": None,
                 "usage": {"prompt_tokens": 410, "completion_tokens": 22, "total_tokens": 432},
                 "last_error": None, "incomplete_reason": None,
                 "input": {"message_id": "msg_abc123", "text": "Look up order A1002", "input_truncated": None, "images": 0, "files": 0, "earlier_messages": 0},
                 "tools": {"count": 1, "failed": 0, "names": ["get_order_status"]},
                 "answer": None, "entry": "v1", "caller": "3f9a0c2b7d41", "playground_key": False}]}),
                        e400(err("No api run found with id 'run_x'.", "invalid_request"))]),
        dict(id="listApiRunCalls", name="List the calls of an API run", method="GET", path="/api-runs/{runId}/calls",
             desc="What the program did around one run of `GET /api-runs`, oldest first: its calls to the conversation "
                  "routes with this run; those of the same thread without a run since the previous run of the thread "
                  "(creating the thread, adding the messages); and the reads without a run right after it, until the next "
                  "call that is not a read (reading the answer). Reads in a row of the same route, such as polling the run, "
                  "come as one item with `count`; a group is written when the program makes another call on the thread, "
                  "after 10 s without a read, or when the server stops. Never the bodies, the messages or the tool "
                  "results. The calls of the playground screen are not recorded.",
             responses=[ok(list_of("ApiCall"), {"object": "list", "first_id": "2026-11-20T12:00:00Z", "last_id": "2026-11-20T12:00:09Z", "has_more": False, "data": [
                 {"at": "2026-11-20T12:00:00Z", "method": "POST", "route": "/v1/threads/{thread_id}/messages", "status": 200, "latency_ms": 12, "count": 1, "last_at": None, "run_status": None},
                 {"at": "2026-11-20T12:00:01Z", "method": "POST", "route": "/v1/threads/{thread_id}/runs", "status": 200, "latency_ms": 20, "count": 1, "last_at": None, "run_status": None},
                 {"at": "2026-11-20T12:00:01Z", "method": "GET", "route": "/v1/threads/{thread_id}/runs/{run_id}", "status": 200, "latency_ms": 4, "count": 14, "last_at": "2026-11-20T12:00:08Z", "run_status": "requires_action"},
                 {"at": "2026-11-20T12:00:09Z", "method": "POST", "route": "/v1/threads/{thread_id}/runs/{run_id}/submit_tool_outputs", "status": 200, "latency_ms": 15, "count": 1, "last_at": None, "run_status": None}]}),
                        e404x(err("No api run found with id 'run_x'.", "not_found"))]),
        dict(id="getApiRunTimeline", name="Get the timeline of an API run", method="GET", path="/api-runs/{runId}/timeline",
             desc="The calls of the program around one run (as in `GET /api-runs/{run_id}/calls`) and what the server did "
                  "in it, on one axis in milliseconds: each call to the model with its start, the time to its first token, "
                  "its duration, tokens and outcome, and each tool with its kind, start and duration. A client tool lasts "
                  "from the model asking for it until the program sent its result (`submit_tool_outputs` or `/tools/result`); "
                  "until then it is `waiting`. Taken from the audit trail: nothing is recorded for it.",
             responses=[ok(S("ApiRunTimeline"), {"object": "api_run.timeline", "run_id": "run_abc123",
                 "start": "2026-11-20T12:00:00Z", "end": "2026-11-20T12:00:10.100Z",
                 "calls": [
                     {"at": "2026-11-20T12:00:00Z", "method": "POST", "route": "/v1/threads/{thread_id}/runs", "status": 200, "latency_ms": 20, "count": 1, "last_at": None, "run_status": None},
                     {"at": "2026-11-20T12:00:00.500Z", "method": "GET", "route": "/v1/threads/{thread_id}/runs/{run_id}", "status": 200, "latency_ms": 4, "count": 6, "last_at": "2026-11-20T12:00:03Z", "run_status": "requires_action"},
                     {"at": "2026-11-20T12:00:06Z", "method": "POST", "route": "/v1/threads/{thread_id}/runs/{run_id}/submit_tool_outputs", "status": 200, "latency_ms": 15, "count": 1, "last_at": None, "run_status": None}],
                 "server": [
                     {"kind": "model", "start": "2026-11-20T12:00:00.020Z", "latency_ms": 2500, "ttft_ms": 800, "model": "openai:gpt-5.4-mini", "prompt_tokens": 653, "completion_tokens": 22, "outcome": "tool_call", "name": None, "tool_kind": None, "waiting": None},
                     {"kind": "tool", "start": "2026-11-20T12:00:02.520Z", "latency_ms": 3480, "ttft_ms": None, "model": None, "prompt_tokens": None, "completion_tokens": None, "outcome": None, "name": "get_order_status", "tool_kind": "client", "waiting": False},
                     {"kind": "model", "start": "2026-11-20T12:00:06.020Z", "latency_ms": 1100, "ttft_ms": 400, "model": "openai:gpt-5.4-mini", "prompt_tokens": 692, "completion_tokens": 23, "outcome": "message", "name": None, "tool_kind": None, "waiting": None}]}),
                        e404x(err("No api run found with id 'run_x'.", "not_found"))]),
        dict(id="getPlaygroundKey", name="Get the playground key", method="GET", path="/playground/api-key",
             desc="The key the playground's proxy adds to its calls, shown in the playground under Configuration → API key "
                  "to be copied into curl, scripts and this page. Answered only to a request that carries that same key "
                  "(the proxy); a key of `AGENT_API_KEYS` gets 404. `Cache-Control: no-store`.",
             responses=[ok(obj({"key": STR}, ["key"]), {"key": "pg_6dX0...Qk3"}),
                        e404x(err("Only the playground reads its key.", "not_found"))]),
        dict(id="listProviderKeys", name="List provider keys", method="GET", path="/providers",
             desc="The declared LLM providers and where each key comes from: `env` (an environment variable, read only), "
                  "`stored` (saved here, encrypted) or `none`. The key is never answered whole: `masked_key` has only its "
                  "first 7 and last 4 characters.",
             responses=[ok(obj({"object": {"type": "string", "enum": ["list"]}, "data": {"type": "array", "items": S("ProviderKey")}}),
                           {"object": "list", "data": [{"id": "openai", "source": "stored", "masked_key": "sk-proj…a1B2"},
                                                       {"id": "anthropic", "source": "none", "masked_key": None}]})]),
        dict(id="saveProviderKey", name="Save a provider key", method="PUT", path="/providers/{providerId}/key", var_defaults={"provider_id": "openai"},
             desc="Saves the key of a provider, encrypted with the secrets key; it takes effect without a restart. Without "
                  "`AGENT_LLM_DEFAULT`, the default model follows the keys. 409 when the key comes from an environment variable.",
             body={"api_key": "sk-proj-..."},
             body_schema=obj({"api_key": STR}, ["api_key"]),
             responses=[ok(S("ProviderKey"), {"id": "openai", "source": "stored", "masked_key": "sk-proj…a1B2"}),
                        e400(err("api_key must be the provider's key: 20 to 500 characters, without spaces.", "invalid_request")),
                        e404x(err("No provider found with id 'nope'.", "not_found")),
                        {"status": "409", "desc": "Set by an environment variable", "schema": S("Error"),
                         "example": err("The key of 'openai' comes from an environment variable; change it there.", "conflict")}]),
        dict(id="removeProviderKey", name="Remove a provider key", method="DELETE", path="/providers/{providerId}/key", var_defaults={"provider_id": "openai"},
             desc="Removes the key saved for a provider; it stops being used at once.",
             responses=[ok(S("ProviderKey"), {"id": "openai", "source": "none", "masked_key": None})]),
        dict(id="getPlaygroundSession", name="Get the login session", method="GET", path="/playground/session",
             desc="Whether the playground's login page is on (`FRONTEND_USER` and `FRONTEND_PASSWORD`) and who is signed in. "
                  "The front's nginx asks it before each page and `/api` call, with the `agent_session` cookie: 200 lets "
                  "the request through, 401 sends pages to `/login.html`. With the login off it answers "
                  "`login_required: false`.",
             responses=[ok(obj({"login_required": BOOL, "user": STR}, ["login_required"]), {"login_required": True, "user": "admin"}),
                        {"status": "401", "desc": "No valid session", "schema": S("Error"),
                         "example": err("Sign in to the playground.", "login_required")}]),
        dict(id="playgroundLogin", name="Sign in to the playground", method="POST", path="/playground/login",
             desc="Checks `FRONTEND_USER` and `FRONTEND_PASSWORD` and sets the `agent_session` cookie (HttpOnly, "
                  "SameSite=Strict, Secure over HTTPS, 7 days; a restart of the server ends it). After 10 wrong "
                  "attempts in 15 minutes from one address, that address gets 429.",
             body={"username": "admin", "password": "..."},
             body_schema=obj({"username": STR, "password": STR}, ["username", "password"]),
             responses=[ok(obj({"login_required": BOOL, "user": STR}, ["login_required"]), {"login_required": True, "user": "admin"}),
                        {"status": "401", "desc": "Wrong user or password", "schema": S("Error"),
                         "example": err("Wrong user or password.", "invalid_credentials")},
                        {"status": "429", "desc": "Too many wrong attempts", "schema": S("Error"),
                         "example": err("Too many wrong attempts. Wait 15 minutes and try again.", "too_many_attempts")}]),
        dict(id="playgroundLogout", name="Sign out of the playground", method="POST", path="/playground/logout",
             desc="Clears the `agent_session` cookie in this browser.",
             responses=[ok(obj({"signed_out": BOOL}, ["signed_out"]), {"signed_out": True})]),
        dict(id="chatStream", name="Send message (streaming)", method="POST", path="/chat",
             desc="Same as above with `\"stream\": true`: the answer is `text/event-stream`. Each `delta` event "
                  "carries a piece of text; the stream ends with exactly one `message`, `tool_call` or `error` "
                  "event, whose data is the same JSON as the non-streaming reply. A failure before the first "
                  "event is an ordinary JSON error. Closing the connection cancels the generation.",
             body={"conversation_id": "{{conversation_id}}", "prompt": "Say hi in a few words", "stream": True},
             body_schema=S("ChatRequest"), headers=[("Accept", "text/event-stream")],
             responses=[ok({"type": "string"}, SSE_EXAMPLE, desc="Server-sent events", content_type="text/event-stream")],
             openapi_skip=True),
        dict(id="toolResult", name="Send tool result", method="POST", path="/tools/result",
             desc="Sends the result of the client tool call returned by `/chat` and continues the answer. "
                  "`tool_call_id` is optional (the oldest pending call is used). Accepts `\"stream\": true` "
                  "like `/chat`.",
             body={"conversation_id": "{{conversation_id}}", "tool_name": "get_weather",
                   "tool_call_id": "{{tool_call_id}}", "tool_output": "{\"temp_c\":27,\"condition\":\"sunny\"}"},
             body_schema=S("ToolResultRequest"),
             responses=[ok(S("ChatReply"), {"type": "message", "content": "It is **27°C** and **sunny** in Campinas right now.",
                                           "metadata": {"latency_ms": 597, "ttft_ms": 597, "total_tokens": 853, "model": "gpt-5.4-mini-2026-03-17"}}),
                        e400(err("tool_name is required", "invalid_request")), e404("thread"),
                        {"status": "409", "desc": "No pending tool call", "schema": S("Error"),
                         "example": err(f"No pending tool call in conversation '{THREAD_ID}'.", "conflict")}]),
        dict(id="threadHistory", name="Thread history", method="GET", path="/threads/{conversationId}/history",
             desc="Visible messages of the conversation (user and assistant text), oldest first. `images` lists "
                  "the `/media/{id}` path of each image of the message (see **Get media**); messages stored "
                  "before the media store keep their images as data URLs. `files` lists the audio and PDF, with the text taken from each. Tool calls and results are not shown.",
             responses=[ok({"type": "array", "items": S("HistoryItem")}, [
                 {"role": "user", "content": "What is in this image?", "images": [f"/media/{MEDIA_ID}"], "files": []},
                 {"role": "assistant", "content": "A single white pixel.", "images": [], "files": []}]),
                 e404("thread")],
             save_media_id=True),
        dict(id="stopThread", name="Stop answer", method="POST", path="/threads/{conversationId}/stop",
             desc="Stops the answer being given to a `/chat` or `/tools/result` of the conversation, without waiting for it: "
                  "that request ends with 200 and the text written so far (`incomplete_reason` `run_cancelled`). With nothing "
                  "to stop, `stopped` is `false`. Runs of `/v1` and of channels have their own cancel routes.",
             responses=[ok(obj({"run_id": NSTR, "stopped": BOOL}), {"run_id": None, "stopped": False}), e404("thread")]),
        dict(id="getMedia", name="Get media", method="GET", path="/media/{mediaId}",
             desc="Bytes of a media file of a thread (an image, audio or PDF of a message), with its own `Content-Type`. "
                  "The content of an id never changes, so the answer is cached (`Cache-Control: private, "
                  "max-age=31536000, immutable`). Media is created only through messages and is deleted with its "
                  "thread. In Postman, `{{media_id}}` is saved by **Thread history** when a message has an image; "
                  "without one this request answers 404.",
             responses=[ok({"type": "string", "format": "binary"}, None, desc="The file", content_type="image/png"),
                        {"status": "404", "desc": "Not found", "schema": S("Error"),
                         "example": err("No media found with id 'med_nope'.", "not_found")}],
             postman_test="pm.test('Status is 200, or 404 when no message had an image', () => "
                          "pm.expect([200, 404]).to.include(pm.response.code));"),
        dict(id="deleteSyncThread", name="Delete thread", method="DELETE", path="/threads/{conversationId}",
             desc="Deletes the conversation and its messages.",
             responses=[ok(S("MessageText"), {"message": "Thread deleted"}), e404("thread")]),
    ]),
    ("Settings", "Global model and system prompt used by `/chat` when no `assistant_id` is sent.", [
        dict(id="listModels", name="List models", method="GET", path="/models",
             desc="Models configured on the server: default model, aliases and `AGENT_<PROVIDER>_MODELS`. "
                  "`GET /v1/models` also lists the models discovered from the providers.",
             responses=[ok({"type": "array", "items": STR}, ["openai:gpt-5.4-mini", "anthropic:claude-sonnet-4-5"])]),
        dict(id="listAudioModels", name="List audio models", method="GET", path="/models/audio",
             desc="Curated transcription and speech models, recommended first, for the model fields of the chat "
                  "files and of the channels. Any other model name can still be used.",
             responses=[ok(S("AudioModels"), {
                 "transcription": [{"id": "openai:gpt-4o-mini-transcribe", "recommended": True,
                                    "note": "Low cost and accurate: the default choice."}],
                 "speech": [{"id": "openai:gpt-4o-mini-tts", "recommended": True,
                             "note": "Natural voice that follows tone instructions: the default choice."}]})]),
        dict(id="getModel", name="Get global model", method="GET", path="/model",
             desc="Model used by `/chat` without an assistant.",
             responses=[ok(S("ModelValue"), {"model": "openai:gpt-5.4-mini"})]),
        dict(id="setModel", name="Set global model", method="PUT", path="/model",
             desc="Changes the model used by `/chat` without an assistant." + GLOBAL_WARNING,
             body={"model": "openai:gpt-5.4-mini"}, body_schema=S("ModelValue"),
             responses=[ok(S("ModelValue"), {"model": "openai:gpt-5.4-mini"})]),
        dict(id="getSystemPrompt", name="Get system prompt", method="GET", path="/system-prompt",
             desc="System prompt used by `/chat` without an assistant (empty = none).",
             responses=[ok(S("SystemPrompt"), {"system_prompt": "You are a helpful assistant. Answer in Portuguese."})]),
        dict(id="setSystemPrompt", name="Set system prompt", method="PUT", path="/system-prompt",
             desc="Changes the system prompt used by `/chat` without an assistant." + GLOBAL_WARNING,
             body={"system_prompt": "You are a helpful assistant. Answer in Portuguese."}, body_schema=S("SystemPrompt"),
             responses=[ok(S("SystemPrompt"), {"system_prompt": "You are a helpful assistant. Answer in Portuguese."})]),
    ]),
    ("Tools catalog", """\
Tools the model can call in `/chat` without an assistant. `dynamic` tools are created here and executed by
the client (they come back as `tool_call`); `system` tools are built in, run on the server and cannot be
changed. `parameters` is a JSON Schema of type `object`.

> ⚠️ The catalog is global: create, update and delete affect every client.""", [
        dict(id="listTools", name="List tools", method="GET", path="/tools",
             desc="Every tool, dynamic and system.", responses=[ok({"type": "array", "items": S("Tool")}, [TOOL_WEATHER, TOOL_CALC])]),
        dict(id="getTool", name="Get tool", method="GET", path="/tools/{name}", var_defaults={"tool_name": "get_weather"},
             desc="One tool by name.",
             responses=[ok(S("Tool"), TOOL_WEATHER),
                        {"status": "404", "desc": "Not found", "schema": S("Error"),
                         "example": err("No tool found with name 'does_not_exist'.", "not_found")}]),
        dict(id="createTool", name="Create tool", method="POST", path="/tools",
             desc="Creates a dynamic tool. The name must be unique (`409` otherwise) and `parameters` a valid "
                  "JSON Schema of type `object` (empty schema when omitted).",
             body=TOOL_DOCS, body_schema=S("ToolRequest"), save={"tool_name": "name"},
             responses=[ok(S("Tool"), {**TOOL_DOCS, "kind": "dynamic"}, status="201", desc="Created"),
                        e400(err("Tool name must have 1 to 64 letters, digits, '_' or '-', got 'loyalty points'", "invalid_request")),
                        {"status": "409", "desc": "Name taken", "schema": S("Error"),
                         "example": err("A tool named 'get_loyalty_points' already exists.", "conflict")}]),
        dict(id="generateTool", name="Generate tool with AI", method="POST", path="/tools/generate",
             desc="Asks the model to draft a tool (name, description and JSON Schema) from a description. "
                  "Nothing is saved: review it and send it to `POST /tools`.",
             body={"description": "Returns the loyalty points balance of a customer by CPF"},
             body_schema=S("GenerateToolRequest"),
             responses=[ok(S("GeneratedTool"), {k: TOOL_DOCS[k] for k in ("name", "description", "parameters")}),
                        e400(err("description is required", "invalid_request"))]),
        dict(id="generateAssistant", name="Generate assistant with AI", method="POST", path="/assistants/generate",
             desc="Asks the model for the instructions and tools of a new assistant, from its name and what it will do. It may "
                  "reuse published flows and system tools, and create new tools with the rules of `POST /tools/generate`. "
                  "Nothing is saved: review the proposal and send it to `POST /v1/assistants`. An invalid reply gets one more "
                  "attempt; a second one answers `502`.",
             body={"name": "Store attendant", "description": "Answers customers about their orders by code"},
             body_schema=S("GenerateAssistantRequest"),
             responses=[ok(S("AssistantProposal"), {
                            "instructions": "You are the store's virtual attendant...\n\n## Orders\n- Use `consultar_pedido_loja`...",
                            "tools": [{"type": "function", "function": {"name": "consultar_pedido_loja",
                                       "description": "Looks up an order by code", "parameters": {"type": "object",
                                       "properties": {"pedido_id": {"type": "string"}}, "required": ["pedido_id"]}}}]}),
                        e400(err("description is required", "invalid_request")),
                        {"status": "502", "desc": "Invalid replies", "schema": S("Error"),
                         "example": err("The model did not return a valid assistant: instructions must be a non-empty string", "server_error")}]),
        dict(id="updateTool", name="Update tool", method="PUT", path="/tools/{name}", var_defaults={"tool_name": "get_loyalty_points"},
             desc="Replaces description, parameters and strict of a dynamic tool. System tools and flow tools cannot be changed "
                  "here (flow tools through `/flows`).",
             body={k: TOOL_DOCS[k] for k in ("description", "parameters", "strict")}, body_schema=S("ToolRequest"),
             responses=[ok(S("Tool"), {**TOOL_DOCS, "kind": "dynamic"}), e404("tool"),
                        {"status": "409", "desc": "System tool", "schema": S("Error"),
                         "example": err("System tool 'calculate' cannot be changed or removed.", "conflict")}]),
        dict(id="deleteTool", name="Delete tool", method="DELETE", path="/tools/{name}", var_defaults={"tool_name": "get_loyalty_points"},
             desc="Deletes a dynamic tool. System tools and flow tools cannot be deleted here (unpublish the flow instead).",
             responses=[ok(S("MessageText"), {"message": "Tool deleted"}), e404("tool"),
                        {"status": "409", "desc": "System tool", "schema": S("Error"),
                         "example": err("System tool 'calculate' cannot be changed or removed.", "conflict")}]),
    ]),
    ("Models (/v1)", "Models a client can use in `model`, in the OpenAI format.", [
        dict(id="listModelsV1", name="List models (v1)", method="GET", path="/v1/models",
             desc="Favorites first (default model, aliases, declared models; `favorite: true`), then the chat "
                  "models each active provider publishes, grouped by provider. A provider that fails or takes "
                  "longer than `AGENT_LLM_DISCOVERY_TIMEOUT` contributes only its declared models.",
             responses=[ok(S("ModelList"), {"object": "list", "data": [
                 {"id": "openai:gpt-5.4-mini", "object": "model", "created": 1773700000, "owned_by": "openai",
                  "display_name": None, "context_window": None, "favorite": True,
                  "input_modalities": ["text", "image"], "output_modalities": None, "supports_tools": None, "pricing": None,
                  "scores": {"intelligence": 48, "popularity": 12}, "supports_sampling": True},
                 {"id": "fast", "object": "model", "created": 0, "owned_by": "alias",
                  "display_name": "openrouter:google/gemini-3-flash-preview", "context_window": 1048576, "favorite": True,
                  "input_modalities": ["text", "image", "file"], "output_modalities": ["text"], "supports_tools": True,
                  "pricing": {"input": 0.5, "output": 3}, "scores": {"intelligence": 60, "popularity": 4},
                  "supports_sampling": True},
                 {"id": "openrouter:google/gemini-3-flash-preview", "object": "model", "created": 1765000000,
                  "owned_by": "openrouter", "display_name": "Google: Gemini 3 Flash Preview",
                  "context_window": 1048576, "favorite": False, "input_modalities": ["text", "image", "file"],
                  "output_modalities": ["text"], "supports_tools": True, "pricing": {"input": 0.5, "output": 3},
                  "scores": {"intelligence": 60, "popularity": 4}, "supports_sampling": True}],
                 "scores_info": {"sources": [{"name": "Artificial Analysis", "url": "https://artificialanalysis.ai/"},
                                             {"name": "OpenRouter", "url": "https://openrouter.ai/models"}]}})]),
    ]),
    ("Assistants (/v1)", "Reusable configuration (model, instructions, tools) for runs and for `/chat` with `assistant_id`. OpenAI-compatible.", [
        dict(id="createAssistant", name="Create assistant", method="POST", path="/v1/assistants",
             desc="Creates an assistant. `model` is required; only `function` tools are kept."
                  " A `function` named like a tool flow declares that flow: `{\"name\": \"<tool>\"}` is enough, and the server stores the flow's description and parameters instead of the ones sent (the response shows what was stored). A flow not published is left out of runs. With flows off, functions are stored as sent.",
             body={k: ASSISTANT[k] for k in ("name", "description", "model", "instructions", "tools", "metadata", "temperature")},
             body_schema=S("AssistantRequest"), save={"assistant_id": "id"},
             responses=[ok(S("Assistant"), ASSISTANT), e400(err("model is required", "invalid_request", True, "model"), True)]),
        dict(id="listAssistants", name="List assistants", method="GET", path="/v1/assistants", query=PAGINATION,
             desc="Assistants, newest first by default, with cursor pagination.",
             responses=[ok(list_of("Assistant"), v1_list([ASSISTANT]))]),
        dict(id="getAssistant", name="Get assistant", method="GET", path="/v1/assistants/{assistantId}",
             desc="One assistant.", responses=[ok(S("Assistant"), ASSISTANT), e404("assistant", True)]),
        dict(id="updateAssistant", name="Update assistant", method="POST", path="/v1/assistants/{assistantId}",
             desc="Changes only the fields sent (OpenAI uses POST for updates)."
                  " A `function` named like a tool flow declares that flow: `{\"name\": \"<tool>\"}` is enough, and the server stores the flow's description and parameters instead of the ones sent (the response shows what was stored). A flow not published is left out of runs. With flows off, functions are stored as sent.",
             body={"instructions": "Use get_weather when asked about the weather. Answer in Portuguese."},
             body_schema=S("AssistantRequest"),
             responses=[ok(S("Assistant"), {**ASSISTANT, "instructions": "Use get_weather when asked about the weather. Answer in Portuguese."}),
                        e404("assistant", True)]),
        dict(id="deleteAssistant", name="Delete assistant", method="DELETE", path="/v1/assistants/{assistantId}",
             desc="Deletes the assistant.",
             responses=[ok(S("Deleted"), {"id": ASST_ID, "object": "assistant.deleted", "deleted": True}), e404("assistant", True)]),
    ]),
    ("Threads (/v1)", "Conversations in the OpenAI format; the same conversations as the sync API's `/threads`.", [
        dict(id="createThread", name="Create thread", method="POST", path="/v1/threads",
             desc="Creates a thread, optionally with initial messages and metadata.",
             body={"metadata": {"source": "docs"}, "messages": [{"role": "user", "content": "How is the weather in Campinas?"}]},
             body_schema=S("ThreadRequest"), save={"thread_id": "id"},
             responses=[ok(S("Thread"), THREAD), e400(err("role must be 'user' or 'assistant'", "invalid_request", True, "role"), True)]),
        dict(id="getThread", name="Get thread", method="GET", path="/v1/threads/{threadId}",
             desc="One thread.", responses=[ok(S("Thread"), THREAD), e404("thread", True)]),
        dict(id="updateThread", name="Update thread", method="POST", path="/v1/threads/{threadId}",
             desc="Replaces the metadata (other fields are ignored).",
             body={"metadata": {"source": "docs", "customer": "1234"}}, body_schema=obj({"metadata": METADATA}),
             responses=[ok(S("Thread"), {**THREAD, "metadata": {"source": "docs", "customer": "1234"}}), e404("thread", True)]),
        dict(id="deleteThread", name="Delete thread", method="DELETE", path="/v1/threads/{threadId}",
             desc="Deletes the thread, its messages and runs.",
             responses=[ok(S("Deleted"), {"id": THREAD_ID, "object": "thread.deleted", "deleted": True}), e404("thread", True)]),
    ]),
    ("Messages (/v1)", "Visible messages of a thread (user and assistant text). Adding a message while a run is active answers `400`.", [
        dict(id="createMessage", name="Add message", method="POST", path="/v1/threads/{threadId}/messages",
             desc="Adds a message to the thread. `content` is a string or a list of parts: text, and in user "
                  "messages `image_url` parts with base64 data URLs (shown back as `image_url` parts).",
             body={"role": "user", "content": "Please answer in one short sentence."}, body_schema=S("MessageInput"), save={"message_id": "id"},
             responses=[ok(S("Message"), message("msg_Qz8YhN2wKc5TfR1pLm7XaB3d", "user", "Please answer in one short sentence.")),
                        e400(err("content is required", "invalid_request", True, "content"), True), e404("thread", True)]),
        dict(id="listMessages", name="List messages", method="GET", path="/v1/threads/{threadId}/messages",
             query=PAGINATION + [("run_id", "string", "Only the messages created by this run.", None)],
             desc="Messages of the thread, newest first by default.", save_first_message=True,
             responses=[ok(list_of("Message"), v1_list([USER_MSG, ASST_MSG]))]),
        dict(id="getMessage", name="Get message", method="GET", path="/v1/threads/{threadId}/messages/{messageId}",
             desc="One message.", responses=[ok(S("Message"), ASST_MSG), e404("message", True)]),
    ]),
    ("Runs (/v1)", """\
A run makes the assistant answer the thread. It runs in the background: poll `GET .../runs/{run_id}`
until a terminal status (`completed`, `failed`, `cancelled`, `incomplete`, `expired`).

When the model calls a function tool the run stops in `requires_action`; send one output per call with
`submit_tool_outputs` before `expires_at` (10 minutes by default) and keep polling. Streaming is not
supported in `/v1`.""", [
        dict(id="createRun", name="Create run", method="POST", path="/v1/threads/{threadId}/runs",
             desc="Starts a run on the thread. Answers right away with `status: queued`.",
             body={"assistant_id": "{{assistant_id}}"}, body_schema=S("RunRequest"), save={"run_id": "id"},
             responses=[ok(S("Run"), RUN_QUEUED),
                        e400(err("Streaming is not supported.", "invalid_request", True, "stream"), True),
                        e404("thread", True)]),
        dict(id="createThreadAndRun", name="Create thread and run", method="POST", path="/v1/threads/runs",
             desc="Creates a thread (messages, metadata) and starts a run in one call. Nothing is created when "
                  "the run is invalid.",
             body={"assistant_id": "{{assistant_id}}", "thread": {"messages": [{"role": "user", "content": "How is the weather in Campinas?"}]}},
             body_schema=S("CreateThreadAndRunRequest"), save={"run_id": "id", "thread_id": "thread_id"},
             delete_previous_thread=True,
             responses=[ok(S("Run"), RUN_QUEUED), e400(err("assistant_id is required", "invalid_request", True, "assistant_id"), True)]),
        dict(id="listRuns", name="List runs", method="GET", path="/v1/threads/{threadId}/runs", query=PAGINATION,
             desc="Runs of the thread, newest first by default.", responses=[ok(list_of("Run"), v1_list([RUN_DONE]))]),
        dict(id="getRun", name="Get run (poll)", method="GET", path="/v1/threads/{threadId}/runs/{runId}",
             poll=True,
             desc="Current state of the run. In `requires_action`, `required_action.submit_tool_outputs.tool_calls` "
                  "lists the calls to answer (the first id is saved to `{{tool_call_id}}`).",
             save_required_call=True,
             responses=[ok(S("Run"), RUN_ACTION, desc="requires_action (other states in the examples)"), e404("run", True)],
             extra_examples=[("Completed run", None, RUN_DONE)]),
        dict(id="submitToolOutputs", name="Submit tool outputs", method="POST", path="/v1/threads/{threadId}/runs/{runId}/submit_tool_outputs",
             poll=True,
             desc="Answers the tool calls of a run in `requires_action`: one output per call, matching ids. "
                  "The run goes back to `queued`.",
             body={"tool_outputs": [{"tool_call_id": "{{tool_call_id}}", "output": "{\"temp_c\":27,\"condition\":\"sunny\"}"}]},
             body_schema=S("SubmitToolOutputsRequest"),
             responses=[ok(S("Run"), {**RUN_QUEUED, "started_at": T0}),
                        e400(err('Runs in status "completed" do not accept tool outputs.', "invalid_request", True), True)]),
        dict(id="listRunSteps", name="List run steps", method="GET", path="/v1/threads/{threadId}/runs/{runId}/steps", query=PAGINATION,
             desc="What the run did, as OpenAI run steps: a `tool_calls` step per round of tools (name, arguments, output) and a "
                  "`message_creation` step for the answer. The server adds the model, tokens and latency of each model call, and the "
                  "kind, duration and flow execution of each tool. Newest first by default; `order=asc` for a log.",
             responses=[ok(list_of("RunStep"), v1_list([{"id": "step_msg_2", "object": "thread.run.step", "created_at": T0, "run_id": "run_1",
                 "thread_id": "thread_1", "assistant_id": "asst_1", "type": "tool_calls", "status": "completed", "completed_at": T0,
                 "step_details": {"type": "tool_calls", "tool_calls": [{"id": "call_1", "type": "function",
                     "function": {"name": "consultar_pedido", "arguments": "{\"id\":\"A-1001\"}", "output": "{\"status\":\"enviado\"}"},
                     "kind": "flow", "duration_ms": 95, "flow_execution": {"flow_id": "flow_1", "id": "fexec_1", "status": "success", "duration_ms": 95}}]},
                 "model": "openai:gpt-4.1-mini", "usage": {"prompt_tokens": 410, "completion_tokens": 22, "total_tokens": 432}, "latency_ms": 820}])),
                        e404("run", True)]),
        dict(id="cancelRun", name="Cancel run", method="POST", path="/v1/threads/{threadId}/runs/{runId}/cancel",
             desc="Cancels a run that has not finished.",
             responses=[ok(S("Run"), RUN_CANCELLED),
                        e400(err("Cannot cancel run with status 'completed'.", "invalid_request", True), True)]),
    ]),
    ("Channels", """\
A channel connects a Telegram bot, a WhatsApp Business number or a web chat to an assistant: the server receives each private message (text and,
when turned on, audio, images and PDF), runs the assistant
in the contact's thread and sends the answer. Needs a bot created with @BotFather (in Postman, put its token
in the `bot_token` variable). The server encrypts the token with `AGENT_SECRETS_KEY` or, without it, with a key
it generates in the data directory. Every message shows its three steps:
`message`, `run` and `output`.""", [
        dict(id="createChannel", name="Create channel", method="POST", path="/channels",
             desc="Checks the token with Telegram (or Meta) and creates the channel, inactive. One bot or number belongs to one channel. "
                  "A WhatsApp channel takes `type: whatsapp`, `phone_number_id`, `access_token` and `app_secret` instead of `bot_token`; a web chat takes `type: web` and no secret. "
                  "The routes its visitors call, without a key, are in docs/guide/web-channel.md.",
             body={"name": "Support", "bot_token": "{{bot_token}}", "assistant_id": "{{assistant_id}}"}, body_schema=S("ChannelRequest"),
             save={"channel_id": "id"},
             responses=[ok(S("Channel"), CHANNEL), e400(err("bot_token was refused by Telegram: Unauthorized", "invalid_request")),
                        e409(err("The bot @example_support_bot is already used by the channel 'Support'.", "conflict"))]),
        dict(id="listChannels", name="List channels", method="GET", path="/channels", desc="Every channel, in creation order.",
             responses=[ok({"type": "array", "items": S("Channel")}, [CHANNEL_ON])]),
        dict(id="getChannel", name="Get channel", method="GET", path="/channels/{channelId}",
             desc="One channel, with the state of its connection.", responses=[ok(S("Channel"), CHANNEL_ON), e404("channel")]),
        dict(id="updateChannel", name="Update channel", method="POST", path="/channels/{channelId}",
             desc="Changes only the fields sent. `bot_token` can only be changed while the channel is inactive.",
             body={"failure_text": "Sorry, I could not answer now. Please try again."}, body_schema=S("ChannelRequest"),
             responses=[ok(S("Channel"), CHANNEL_ON), e404("channel"),
                        e409(err("Deactivate the channel before changing bot_token.", "conflict"))]),
        dict(id="activateChannel", name="Activate channel", method="POST", path="/channels/{channelId}/activate",
             desc="Starts receiving messages. A bot with a webhook (another integration) is refused, unless "
                  "`replace_webhook` is true: the webhook is removed and that integration stops receiving.",
             body={"replace_webhook": False}, body_schema=obj({"replace_webhook": BOOL}),
             responses=[ok(S("Channel"), {**CHANNEL_ON, "connection": {"status": "connecting", "error": None}}), e404("channel"),
                        e409(err("Another integration receives the messages of this bot through a webhook. "
                                 "Send replace_webhook: true to remove it and activate the channel.", "conflict"))]),
        dict(id="newVerifyToken", name="New verify token", method="POST", path="/channels/{channelId}/verify-token",
             desc="WhatsApp only: replaces the token Meta sends when it checks the webhook. A webhook already verified keeps working.",
             responses=[ok(S("Channel"), WHATSAPP_CHANNEL), e400(err("Only WhatsApp channels have a verify token.", "invalid_request")), e404("channel")]),
        dict(id="listChannelContacts", name="List channel contacts", method="GET", path="/channels/{channelId}/contacts",
             desc="Who wrote to the channel, the latest first, with the thread of each one.",
             query=[q for q in PAGINATION if q[0] in ("limit", "after")],
             responses=[ok(list_of("ChannelContact"), v1_list([CHANNEL_CONTACT])), e404("channel")]),
        dict(id="updateChannelContact", name="Choose contact thread", method="POST", path="/channels/{channelId}/contacts/{contactId}",
             desc="Sets the thread of the contact's next messages; null starts a new one. The contact can be told anything "
                  "that is in the thread. A message being answered ends in its own thread.",
             body={"thread_id": None}, body_schema=S("ChannelContactRequest"),
             responses=[ok(S("ChannelContact"), {**CHANNEL_CONTACT, "thread_id": None}),
                        e400(err("No thread found with id 'thread_x'.", "invalid_request")),
                        e409(err("This thread is used by the contact 'Ana Lima' of the channel 'Support'.", "conflict"))]),
        dict(id="listChannelMessages", name="List channel messages", method="GET", path="/channels/{channelId}/messages",
             desc="Messages received, newest first, with the state of each step. Finished messages are kept for "
                  "`AGENT_CHANNELS_RETENTION` (30 days by default).",
             query=[q for q in PAGINATION if q[0] in ("limit", "after")],
             responses=[ok(list_of("ChannelMessage"), v1_list([CHANNEL_MSG])), e404("channel")]),
        dict(id="cancelChannelMessage", name="Cancel channel message", method="POST",
             path="/channels/{channelId}/messages/{channelMessageId}/cancel",
             desc="Cancels a message waiting or with an active run. The contact gets the failure text.",
             responses=[ok(S("ChannelMessage"), {**CHANNEL_MSG_RUNNING, "run": {**CHANNEL_MSG["run"], "status": "cancelling"},
                                                 "can_cancel": False}),
                        e409(err("This message can no longer be cancelled.", "conflict"))]),
        dict(id="retryChannelMessage", name="Try channel message again", method="POST",
             path="/channels/{channelId}/messages/{channelMessageId}/retry",
             desc="Repeats only what failed: the delivery, when the run completed; otherwise a new run (only for the "
                  "last message of the contact).",
             responses=[ok(S("ChannelMessage"), CHANNEL_MSG_RUNNING),
                        e409(err("Only a message that ended without an answer can be tried again.", "conflict"))]),
        dict(id="deactivateChannel", name="Deactivate channel", method="POST", path="/channels/{channelId}/deactivate",
             desc="Stops receiving. Messages already received are still answered.", responses=[ok(S("Channel"), CHANNEL), e404("channel")]),
        dict(id="deleteChannel", name="Delete channel", method="DELETE", path="/channels/{channelId}",
             desc="Deletes the channel, its contacts and messages. The threads are kept.",
             responses=[ok(S("Deleted"), {"id": CHANNEL["id"], "object": "channel.deleted", "deleted": True}), e404("channel")]),
    ]),
    ("Tool flows", """\
A tool flow is a tool the server runs itself: when the model calls it, the server runs its nodes (HTTP request,
Postgres, Switch, Set, Tool output) and gives the result back to the model in the same run, with no
`requires_action`. Saving changes the draft; publishing freezes it as a new version, puts the tool in the catalog
(`kind: "flow"`) and runs it for every assistant that declares a `function` with its name. Turned off with
`AGENT_FLOWS_ENABLED=false`: every route then answers 404. Guide: `docs/guide/tool-flows.md`.""", [
        dict(id="createFlow", name="Create flow", method="POST", path="/flows",
             desc="Creates a draft. The whole graph is checked: node configs, wires to existing outputs, connections that exist, "
                  "`{{env.X}}` only for variables in `AGENT_FLOWS_ENV`, and no `{{` in SQL. A draft does not reserve the tool name.",
             body=FLOW_BODY, body_schema=S("FlowRequest"), save={"flow_id": "id"},
             responses=[ok(S("Flow"), FLOW), e400(err("Node 'http_1' (http-request): needs url, or a connection and path", "invalid_request"))]),
        dict(id="listFlows", name="List flows", method="GET", path="/flows", desc="Every flow, without nodes and edges.",
             responses=[ok(list_of("Flow"), v1_list([{k: v for k, v in FLOW.items() if k not in ("nodes", "edges")}])), e404("flow")]),
        dict(id="getFlow", name="Get flow", method="GET", path="/flows/{flowId}", desc="One flow with its draft graph.",
             responses=[ok(S("Flow"), FLOW), e404("flow")]),
        dict(id="updateFlow", name="Update flow", method="PUT", path="/flows/{flowId}",
             desc="Replaces the draft. The published version keeps running until the next publish.",
             body=FLOW_BODY, body_schema=S("FlowRequest"),
             responses=[ok(S("Flow"), FLOW), e400(err("Edge 'switch_1':3 -> 'set_1': node 'switch_1' (switch) has no output 3 (outputs 0 to 1)", "invalid_request")),
                        e404("flow")]),
        dict(id="testFlow", name="Test flow", method="POST", path="/flows/{flowId}/test",
             desc="Runs the draft with these arguments and returns the execution with every step. Kept as the last test "
                  "arguments, and listed in the executions as `draft`.",
             body={"arguments": {"order_id": "A1001"}}, body_schema=S("FlowTestRequest"), save={"execution_id": "id"},
             responses=[ok(S("FlowExecution"), FLOW_EXEC_STEPS), e404("flow")]),
        dict(id="publishFlow", name="Publish flow", method="POST", path="/flows/{flowId}/publish",
             desc="Freezes the draft as the next version. Needs a Tool output reachable from the trigger and a tool name "
                  "no other tool or published flow uses.",
             responses=[ok(S("Flow"), FLOW_PUBLISHED), e400(err("The flow has no path from the trigger to a Tool output node, so it would never return a result.", "invalid_request")),
                        e409(err("A tool named 'get_order' already exists in the catalog; rename the trigger.", "conflict"))]),
        dict(id="listFlowExecutions", name="List flow executions", method="GET", path="/flows/{flowId}/executions",
             desc="Executions of the flow, newest first, without steps: tests of the draft and calls from conversations "
                  "(with `thread_id`, `run_id` and `tool_call_id`). Kept for `AGENT_FLOWS_EXECUTION_RETENTION` and deleted with their thread.",
             query=[("status", "string", "error = only errors and limits.", None), ("limit", "integer", "1 to 200, default 50.", "50")],
             responses=[ok(list_of("FlowExecution"), v1_list([FLOW_EXEC_CHAT, FLOW_EXEC])), e404("flow")]),
        dict(id="getFlowExecution", name="Get flow execution", method="GET", path="/flows/{flowId}/executions/{executionId}",
             desc="One execution with its steps: the input and output of each node, cut at 64 KB, with connection secrets as `***`.",
             responses=[ok(S("FlowExecution"), FLOW_EXEC_STEPS),
                        {"status": "404", "desc": "Not found", "schema": S("Error"),
                         "example": err("No execution found with id 'fexec_nope' in flow 'flow_jzcFQaX7O9GctsgYIevCnAOW'.", "not_found")}]),
        dict(id="unpublishFlow", name="Unpublish flow", method="POST", path="/flows/{flowId}/unpublish",
             desc="Takes the flow out of the catalog. Its versions are kept, and a function declared with its name goes back "
                  "to being a client tool.",
             responses=[ok(S("Flow"), {**FLOW_PUBLISHED, "status": "draft", "published_version": None}), e404("flow")]),
        dict(id="deleteFlow", name="Delete flow", method="DELETE", path="/flows/{flowId}",
             desc="Deletes the flow, published or not, with its executions. A function declared with its name goes back "
                  "to being a client tool.",
             responses=[ok(S("Deleted"), {"id": FLOW_ID, "object": "flow", "deleted": True}), e404("flow")]),
    ]),
    ("Flow connections", """\
The APIs and PostgreSQL databases that flows call. The secret (token, password or header value) is encrypted with
`AGENT_SECRETS_KEY` (or `secrets.key`) and never returned: responses only say `secret_set`. A Postgres connection
to the server's own database is refused. The HTTP node only calls public addresses, unless the host is in
`AGENT_FLOWS_ALLOWED_HOSTS`.""", [
        dict(id="createFlowConnection", name="Create flow connection", method="POST", path="/flow-connections",
             desc="Creates an `http` or `postgres` connection. Names are unique.",
             body={"name": "Shop API", "type": "http", "http": {"base_url": "https://api.example.com",
                                                               "auth": {"type": "bearer", "secret": "<token>"}, "headers": {"Accept": "application/json"}}},
             body_schema=S("FlowConnectionRequest"), save={"flow_connection_id": "id"},
             responses=[ok(S("FlowConnection"), FCONN_HTTP),
                        e400(err("The connection points to the Agent Server's own database (DATABASE_URL); flows cannot use it. "
                                 "Point it to another database.", "invalid_request")),
                        e409(err("A flow connection named 'Shop API' already exists.", "conflict"))]),
        dict(id="listFlowConnections", name="List flow connections", method="GET", path="/flow-connections",
             desc="Every connection, without secrets.", responses=[ok(list_of("FlowConnection"), v1_list([FCONN_HTTP, FCONN_PG]))]),
        dict(id="getFlowConnection", name="Get flow connection", method="GET", path="/flow-connections/{connectionId}",
             desc="One connection, without its secret.", responses=[ok(S("FlowConnection"), FCONN_HTTP), E404_FCONN]),
        dict(id="updateFlowConnection", name="Update flow connection", method="PUT", path="/flow-connections/{connectionId}",
             desc="Replaces the connection. Without `secret` (or `password`), the current one is kept. Flows using it see "
                  "the change on their next execution.",
             body={"name": "Shop API", "type": "http", "http": {"base_url": "https://api.example.com/v2", "auth": {"type": "bearer"}, "headers": {}}},
             body_schema=S("FlowConnectionRequest"),
             responses=[ok(S("FlowConnection"), {**FCONN_HTTP, "http": {**FCONN_HTTP["http"], "base_url": "https://api.example.com/v2", "headers": {}}}),
                        E404_FCONN]),
        dict(id="testFlowConnection", name="Test flow connection", method="POST", path="/flow-connections/{connectionId}/test",
             desc="HTTP: a `GET` on `path`, with the same address checks as the node. Postgres: `select 1`. "
                  "Returns the status and the time, never the body or the secret.",
             body={"path": "/health"}, body_schema=obj({"path": {**STR, "description": "HTTP only: path after the base URL."}}),
             responses=[ok(S("FlowConnectionTest"), {"ok": True, "status": 200, "duration_ms": 174}), E404_FCONN]),
        dict(id="deleteFlowConnection", name="Delete flow connection", method="DELETE", path="/flow-connections/{connectionId}",
             desc="Deletes a connection no flow uses, in the draft or in any version.",
             responses=[ok(S("Deleted"), {"id": FCONN_ID, "object": "flow_connection", "deleted": True}), E404_FCONN,
                        e409(err("The connection is used by the flow(s) Order lookup; change them before deleting it.", "conflict"))]),
    ]),
    ("Knowledge bases", """\
Documents of yours that an assistant searches by meaning before answering. A base holds PDF, TXT and Markdown files or
pasted texts, is shared between assistants, and is searched by the model with the tool `search_knowledge`, in `/chat`, `/v1`
and the channels. Link it to an assistant with `file_search` and `tool_resources` in `/v1/assistants`. The bases need
`AGENT_STORE=postgres` with the `pgvector` extension; without them every route but the status answers 400 `knowledge_unavailable`.
They are the same as the vector stores of `/v1`.""", [
        dict(id="knowledgeStatus", name="Knowledge bases status", method="GET", path="/knowledge-bases/status",
             desc="Whether the bases can be used, and the embedding models of the providers with a key.",
             responses=[ok(obj({"available": BOOL, "reason": {**NSTR, "description": "Why not, when unavailable."}, "default_embedding_model": NSTR,
                                "embedding_models": {"type": "array", "description": "The suggested ones, of the providers with a key.", "items": obj({
                                    "id": STR, "recommended": BOOL, "price": {**NUM, "description": "US$ per 1M tokens."}, "note": STR})}, "max_chunks_per_assistant": INT,
                                "youtube_available": {**BOOL, "description": "`APIFY_TOKEN` is set, so videos can be added."}}),
                           {"available": True, "reason": None, "default_embedding_model": "openai:text-embedding-3-small",
                            "embedding_models": EMBEDDING_MODELS, "max_chunks_per_assistant": 40000, "youtube_available": True})]),
        dict(id="createKnowledgeBase", name="Create knowledge base", method="POST", path="/knowledge-bases",
             desc="Creates an empty base. The embedding model is checked with a real call and never changes.",
             body={"name": "Catalog", "description": "Prices and products"}, body_schema=S("KnowledgeBaseRequest"), save={"knowledge_base_id": "id"},
             responses=[ok(S("KnowledgeBase"), {**KNOWLEDGE_BASE, "documents": {"total": 0, "completed": 0, "in_progress": 0, "failed": 0},
                                                "chunks": 0, "assistants": []}, "201", "Created"),
                        e400(err(UNAVAILABLE, "knowledge_unavailable")), e409(err("There is already a knowledge base named 'Catalog'.", "conflict"))]),
        dict(id="listKnowledgeBases", name="List knowledge bases", method="GET", path="/knowledge-bases", desc="Every base, with its documents and assistants.",
             responses=[ok(list_of("KnowledgeBase"), plain_list([KNOWLEDGE_BASE]))]),
        dict(id="getKnowledgeBase", name="Get knowledge base", method="GET", path="/knowledge-bases/{baseId}", desc="One base.",
             responses=[ok(S("KnowledgeBase"), KNOWLEDGE_BASE), e404("knowledge base")]),
        dict(id="updateKnowledgeBase", name="Update knowledge base", method="PATCH", path="/knowledge-bases/{baseId}",
             desc="Changes the name or the description. Another `embedding_model` answers 400: create another base.",
             body={"description": "Prices, sizes and products"}, body_schema=S("KnowledgeBaseRequest"),
             responses=[ok(S("KnowledgeBase"), {**KNOWLEDGE_BASE, "description": "Prices, sizes and products"}), e404("knowledge base")]),
        dict(id="uploadDocument", name="Send document", method="POST", path="/knowledge-bases/{baseId}/documents",
             desc="Sends a file and answers at once; the indexing goes on in the background. Limits: 500 pages, 1,000,000 characters and "
                  "20,000 chunks per base. Send `application/json` with `name` and `text` instead to index a pasted text, or with "
                  "`youtube_url` to index the captions of a video: Apify gets them, with the account of `APIFY_TOKEN`, which pays for each video.",
             form={"file": "catalog.pdf"}, form_schema=obj({"file": FILE_PART}, ["file"]),
             json_alternative=obj({
                 "name": {**STR, "description": "With `text`."}, "text": STR,
                 "youtube_url": {**STR, "description": "The link of one video, instead of `name` and `text`. The document gets the title of the video."},
                 "language": {**STR, "description": "Of the captions, such as `pt-BR`. Without it, or when the video does not have it: the language of the video."}}), save={"file_id": "id"},
             responses=[ok(S("KnowledgeDocument"), KNOWLEDGE_DOC_NEW, "202", "Accepted"),
                        e400(err("'catalog.pdf' is not a PDF. Send a PDF, TXT or Markdown file.", "invalid_request")), e413(),
                        e409(err("This video is already in the base, as the document '" + FILE_ID + "'.", "conflict")),
                        {"status": "503", "desc": "Videos not available", "schema": S("Error"),
                         "example": err("YouTube videos need an Apify account: set APIFY_TOKEN on the server.", "youtube_unavailable")}]),
        dict(id="listDocuments", name="List documents", method="GET", path="/knowledge-bases/{baseId}/documents", desc="The documents of the base.",
             responses=[ok(list_of("KnowledgeDocument"), plain_list([KNOWLEDGE_DOC])), e404("knowledge base")]),
        dict(id="retryDocument", name="Try document again", method="POST", path="/knowledge-bases/{baseId}/documents/{documentId}/retry",
             desc="Indexes a failed document again, with no new upload. The captions of a video already received are not paid for again.",
             postman_test="pm.test('Tried again, or not failed', () => pm.expect(pm.response.code).to.be.oneOf([202, 409]));",
             responses=[ok(S("KnowledgeDocument"), KNOWLEDGE_DOC_NEW, "202", "Accepted"),
                        e409(err("Only a failed document can be tried again.", "conflict"))]),
        dict(id="deleteDocument", name="Remove document", method="DELETE", path="/knowledge-bases/{baseId}/documents/{documentId}",
             desc="Takes the document out of the base and of the searches. A file sent by these routes is deleted with the last base that has it.",
             responses=[ok(S("Deleted"), {"id": FILE_ID, "object": "knowledge_document", "deleted": True}), e404("document")]),
        dict(id="deleteKnowledgeBase", name="Delete knowledge base", method="DELETE", path="/knowledge-bases/{baseId}",
             desc="Deletes the base and its index, and takes it out of the assistants. Files sent by `/v1/files` stay.",
             responses=[ok(S("Deleted"), {"id": BASE_ID, "object": "knowledge_base", "deleted": True}), e404("knowledge base")]),
    ]),
    ("MCP servers", """\
Services that publish tools by MCP (Streamable HTTP), such as a web search. Connect one here and choose its tools in each
assistant, with an item of type `mcp` in the `tools` of `/v1/assistants`: this server makes the calls, in `/chat`, `/v1` and the
channels. The models get the list of tools that was accepted, never a new one by itself. With `AGENT_MCP_ENABLED=false` these
routes answer 404.""", [
        dict(id="createMcpServer", name="Connect MCP server", method="POST", path="/mcp-servers",
             desc="Connects, reads the tools and only then saves.",
             body={"name": "Exa", "url": "https://mcp.exa.ai/mcp", "auth": {"type": "none"}}, body_schema=S("McpServerRequest"), save={"mcp_server_id": "id"},
             responses=[ok(S("McpServer"), MCP_SERVER), e400(err("The address did not answer as an MCP server over Streamable HTTP.", "mcp_connection_failed")),
                        e409(err("An MCP server named 'Exa' already exists.", "conflict"))]),
        dict(id="listMcpServers", name="List MCP servers", method="GET", path="/mcp-servers", desc="Every server, with its tools and the assistants that use it.",
             responses=[ok(list_of("McpServer"), plain_list([MCP_SERVER]))]),
        dict(id="getMcpServer", name="Get MCP server", method="GET", path="/mcp-servers/{mcpServerId}", desc="One server, without its credential.",
             responses=[ok(S("McpServer"), MCP_SERVER), e404("MCP server")]),
        dict(id="updateMcpServer", name="Update MCP server", method="PUT", path="/mcp-servers/{mcpServerId}",
             desc="Connects again when the address or the credential changes. Other tools at the new address answer 409 with the changes; send their `digest` to accept them.",
             body={"name": "Exa search", "url": "https://mcp.exa.ai/mcp", "auth": {"type": "none"}}, body_schema=S("McpServerRequest"),
             responses=[ok(S("McpServer"), {**MCP_SERVER, "name": "Exa search"}), e404("MCP server"), e409(MCP_CHANGED)]),
        dict(id="checkMcpServer", name="Check for changes", method="POST", path="/mcp-servers/{mcpServerId}/check",
             desc="Compares the accepted tools with the ones of the service. Saves nothing.",
             responses=[ok(S("McpChanges"), MCP_CHANGES), e404("MCP server")]),
        dict(id="refreshMcpServer", name="Accept changes", method="POST", path="/mcp-servers/{mcpServerId}/refresh",
             desc="Saves the list identified by the `digest` of **Check for changes**. 409 when the service changed again since.",
             body={"digest": "9f2c51d0"}, body_schema=obj({"digest": STR}, ["digest"]),
             responses=[ok(S("McpServer"), MCP_SERVER), e404("MCP server"), e409(MCP_CHANGED)]),
        dict(id="deleteMcpServer", name="Delete MCP server", method="DELETE", path="/mcp-servers/{mcpServerId}",
             desc="Deletes the server and its credential. 409 while an assistant uses it.",
             responses=[ok(S("Deleted"), {"id": MCP_ID, "object": "mcp_server", "deleted": True}), e404("MCP server"),
                        e409(err("The MCP server is used by the assistant(s) Store (asst_...); remove it from them before deleting it.", "conflict"))]),
    ]),
    ("Files (/v1)", "OpenAI files, only with the purpose `assistants`. Also lists the files sent by `/knowledge-bases`.", [
        dict(id="createFile", name="Send file", method="POST", path="/v1/files", desc="Sends a file to use in vector stores.",
             form={"file": "catalog.pdf", "purpose": "assistants"},
             form_schema=obj({"file": FILE_PART, "purpose": {"type": "string", "enum": ["assistants"]}}, ["file", "purpose"]), save={"file_id": "id"},
             responses=[ok(S("File"), V1_FILE), e400(err("purpose must be 'assistants'", "invalid_request", True, "purpose"), True), e413(True)]),
        dict(id="listFiles", name="List files", method="GET", path="/v1/files", desc="The files, newest first.",
             query=[("purpose", "string", "Only `assistants` has files.", None), ("limit", "integer", "1 to 10,000 (the default).", None),
                    LIST_QUERY[1], LIST_QUERY[2]],
             responses=[ok(list_of("File"), v1_list([V1_FILE]))]),
        dict(id="getFile", name="Get file", method="GET", path="/v1/files/{fileId}", desc="One file.", responses=[ok(S("File"), V1_FILE), e404("file", True)]),
        dict(id="getFileContent", name="Download file", method="GET", path="/v1/files/{fileId}/content", desc="The file as it was sent, as a download.",
             responses=[ok({"type": "string", "format": "binary"}, None, content_type="application/octet-stream"), e404("file", True)]),
        dict(id="deleteFile", name="Delete file", method="DELETE", path="/v1/files/{fileId}", desc="Deletes the file, also from every vector store.",
             responses=[ok(S("Deleted"), {"id": FILE_ID, "object": "file", "deleted": True}), e404("file", True)]),
    ]),
    ("Vector stores (/v1)", """\
The knowledge bases in the format of the OpenAI vector stores: a base made here shows in the panel, and the reverse. Differences: they
never expire, batches cannot be cancelled, `filters` and `attributes` are not supported, and a vector store is linked to the assistant,
not to a thread.""", [
        dict(id="createVectorStore", name="Create vector store", method="POST", path="/v1/vector_stores",
             desc="Creates a vector store with the default embedding model, optionally with files.",
             body={"name": "Catalog", "file_ids": ["{{file_id}}"]}, body_schema=S("VectorStoreRequest"), save={"knowledge_base_id": "id"},
             responses=[ok(S("VectorStore"), {**VECTOR_STORE, "status": "in_progress",
                                              "file_counts": {"in_progress": 1, "completed": 0, "failed": 0, "cancelled": 0, "total": 1}}),
                        e400(err(UNAVAILABLE, "knowledge_unavailable", True), True)]),
        dict(id="listVectorStores", name="List vector stores", method="GET", path="/v1/vector_stores", desc="The vector stores, newest first.", query=LIST_QUERY,
             responses=[ok(list_of("VectorStore"), v1_list([VECTOR_STORE]))]),
        dict(id="getVectorStore", name="Get vector store", method="GET", path="/v1/vector_stores/{baseId}", desc="One vector store.",
             responses=[ok(S("VectorStore"), VECTOR_STORE), e404("knowledge base", True)]),
        dict(id="updateVectorStore", name="Update vector store", method="POST", path="/v1/vector_stores/{baseId}", desc="Changes `name` and `metadata`.",
             body={"metadata": {"team": "store"}}, body_schema=S("VectorStoreRequest"),
             responses=[ok(S("VectorStore"), {**VECTOR_STORE, "metadata": {"team": "store"}}), e404("knowledge base", True)]),
        dict(id="attachFile", name="Attach file", method="POST", path="/v1/vector_stores/{baseId}/files",
             desc="Indexes a file in the vector store. A file already there comes back as it is.", body={"file_id": "{{file_id}}"},
             body_schema=S("VectorStoreFileRequest"),
             responses=[ok(S("VectorStoreFile"), {**VECTOR_STORE_FILE, "status": "in_progress"}),
                        e400(err("chunk_overlap_tokens must be at most half of max_chunk_size_tokens", "invalid_request", True, "chunking_strategy"), True)]),
        dict(id="listVectorStoreFiles", name="List vector store files", method="GET", path="/v1/vector_stores/{baseId}/files",
             desc="The files of the vector store, newest first.", query=FILTER_QUERY + LIST_QUERY,
             responses=[ok(list_of("VectorStoreFile"), v1_list([VECTOR_STORE_FILE]))]),
        dict(id="getVectorStoreFile", name="Get vector store file", method="GET", path="/v1/vector_stores/{baseId}/files/{fileId}",
             desc="One file, with its `status` and `last_error`.", responses=[ok(S("VectorStoreFile"), VECTOR_STORE_FILE), e404("document", True)]),
        dict(id="createFileBatch", name="Create file batch", method="POST", path="/v1/vector_stores/{baseId}/file_batches",
             desc="Attaches up to 100 files at once.", body={"file_ids": ["{{file_id}}"]}, body_schema=S("FileBatchRequest"), save={"file_batch_id": "id"},
             responses=[ok(S("FileBatch"), {**FILE_BATCH, "status": "in_progress",
                                            "file_counts": {"in_progress": 1, "completed": 0, "failed": 0, "cancelled": 0, "total": 1}})]),
        dict(id="getFileBatch", name="Get file batch", method="GET", path="/v1/vector_stores/{baseId}/file_batches/{batchId}",
             desc="One batch, to poll until `completed`.", responses=[ok(S("FileBatch"), FILE_BATCH), e404("file batch", True)]),
        dict(id="listFileBatchFiles", name="List file batch files", method="GET", path="/v1/vector_stores/{baseId}/file_batches/{batchId}/files",
             desc="The files of the batch.", query=FILTER_QUERY + LIST_QUERY, responses=[ok(list_of("VectorStoreFile"), v1_list([VECTOR_STORE_FILE]))]),
        dict(id="searchVectorStore", name="Search vector store", method="POST", path="/v1/vector_stores/{baseId}/search",
             desc="The chunks closest to the question, best first. `filters` answers 400.", body={"query": "blue shirt price", "max_num_results": 3},
             body_schema=S("VectorStoreSearchRequest"),
             responses=[ok(S("VectorStoreSearchPage"), {"object": "vector_store.search_results.page", "search_query": ["blue shirt price"], "data": [
                 {"file_id": FILE_ID, "filename": "catalog.pdf", "score": 0.82, "attributes": {"page": 4},
                  "content": [{"type": "text", "text": "Blue shirt, sizes S to XL: US$ 12."}]}], "has_more": False, "next_page": None}),
                        e400(err("filters are not supported", "invalid_request", True, "filters"), True)]),
        dict(id="detachFile", name="Detach file", method="DELETE", path="/v1/vector_stores/{baseId}/files/{fileId}",
             desc="Takes the file out of the vector store; the file stays in `/v1/files`.",
             responses=[ok(S("Deleted"), {"id": FILE_ID, "object": "vector_store.file.deleted", "deleted": True}), e404("document", True)]),
        dict(id="deleteVectorStore", name="Delete vector store", method="DELETE", path="/v1/vector_stores/{baseId}",
             desc="Deletes the vector store and takes it out of the assistants. The files stay.",
             responses=[ok(S("Deleted"), {"id": BASE_ID, "object": "vector_store.deleted", "deleted": True}), e404("knowledge base", True)]),
    ]),
    ("Table viewer", "Read-only view of the tables of a `postgres` flow connection: catalog, rows, count and one read "
                     "statement. Every query runs in a read-only transaction with the statement timeout, on a pool of its own; "
                     "names come from the catalog, filter values go as parameters, and the server's own database is refused. "
                     "Each read of data is audited as `db_query`, without the rows, the filter values or the SQL. Off (404) "
                     "with `AGENT_FLOWS_ENABLED=false`.", [
        dict(id="listDbSchemas", name="List schemas", method="GET", path="/flow-connections/{connectionId}/schemas",
             desc="The schemas the connection's user can use, without `pg_catalog`, `information_schema` and the temporary ones.",
             responses=[ok(list_of(obj({"name": STR})), plain_list([{"name": "public"}, {"name": "sales"}])),
                        e400(err("Only Postgres connections have tables; 'Shop API' is an http connection.", "invalid_request")),
                        E404_FCONN]),
        dict(id="listDbTables", name="List tables", method="GET", path="/flow-connections/{connectionId}/schemas/{schema}/tables",
             desc="Tables, views and materialized views of the schema that the user can read.",
             responses=[ok(list_of(S("DbTable")), plain_list([{"name": "customers", "kind": "table", "estimated_rows": 2},
                                                           {"name": "open_orders", "kind": "view", "estimated_rows": None},
                                                           {"name": "orders", "kind": "table", "estimated_rows": 1204}])),
                        e404x(err("No schema 'nope' visible to the connection's user.", "not_found"))]),
        dict(id="getDbTable", name="Get table structure", method="GET",
             path="/flow-connections/{connectionId}/schemas/{schema}/tables/{table}",
             desc="Columns in table order, foreign keys and indexes.",
             responses=[ok(S("DbStructure"), {"object": "table", "schema": "public", "name": "orders", "kind": "table", "estimated_rows": 1204,
                                              "columns": [{"name": "id", "type": "integer", "nullable": False, "default": None, "primary_key": True},
                                                          {"name": "customer_id", "type": "integer", "nullable": True, "default": None, "primary_key": False},
                                                          {"name": "status", "type": "text", "nullable": True, "default": "'new'::text", "primary_key": False}],
                                              "foreign_keys": [{"name": "orders_customer_id_fkey", "columns": ["customer_id"],
                                                                "ref_schema": "public", "ref_table": "customers", "ref_columns": ["id"]}],
                                              "indexes": [{"name": "orders_pkey", "columns": ["id"], "unique": True, "primary": True}]}),
                        e404x(err("No table or view 'nope' in schema 'public' visible to the connection's user.", "not_found"))]),
        dict(id="listDbRows", name="List rows", method="POST",
             path="/flow-connections/{connectionId}/schemas/{schema}/tables/{table}/rows",
             desc="A page of rows, ordered by `order_by` or the primary key, with simple filters. For the next page, add "
                  "the number of rows received to `offset`.",
             body={"limit": 50, "offset": 0, "order_by": "id", "direction": "desc", "filters": [{"column": "status", "op": "eq", "value": "paid"}]},
             body_schema=S("DbRowsRequest"),
             responses=[ok(S("DbRows"), {"object": "rows", "columns": ["id", "customer_id", "status"],
                                         "rows": [{"id": 1204, "customer_id": 2, "status": "paid"}, {"id": 1201, "customer_id": 1, "status": "paid"}],
                                         "limit": 50, "offset": 0, "has_more": False, "truncated_cells": [], "duration_ms": 4}),
                        e400(err("limit must be between 1 and 200.", "invalid_request")),
                        e404x(err("No column 'nope' in public.orders.", "not_found"))]),
        dict(id="countDbRows", name="Count rows", method="POST",
             path="/flow-connections/{connectionId}/schemas/{schema}/tables/{table}/count",
             desc="The exact number of rows, with the same filters as the rows. Slow on a big table: it stops at the statement timeout.",
             body={"filters": [{"column": "status", "op": "eq", "value": "paid"}]}, body_schema=S("DbCountRequest"),
             responses=[ok(S("DbCount"), {"object": "count", "count": 402, "duration_ms": 12}),
                        e400(err("The query passed the statement timeout of 5000ms (AGENT_FLOWS_POSTGRES_STATEMENT_TIMEOUT) and was cancelled",
                                 "invalid_request"))]),
        dict(id="runDbQuery", name="Run a read statement", method="POST", path="/flow-connections/{connectionId}/query",
             desc="One statement starting with SELECT, WITH, TABLE, VALUES, EXPLAIN or SHOW, cut at "
                  "`AGENT_FLOWS_POSTGRES_MAX_ROWS` rows. A second statement after `;` or a write is refused; whatever it sets "
                  "in the session is discarded afterwards.",
             body={"sql": "select o.id, c.name from orders o join customers c on c.id = o.customer_id order by o.id desc limit 10"},
             body_schema=S("DbQueryRequest"),
             responses=[ok(S("DbQueryResult"), {"object": "query_result", "columns": ["id", "name"],
                                                "rows": [{"id": 1204, "name": "Ana"}], "truncated": False, "truncated_cells": [],
                                                "duration_ms": 6}),
                        e400(err("Only one statement is accepted; remove what comes after the ';'.", "invalid_request"))]),
    ]),
    ("Audit", "Audit trail of model and tool calls and of changes, newest first, and what the model calls cost.", [
        dict(id="auditEvents", name="List audit events", method="GET", path="/audit/events",
             desc="Audit events with optional filters. Events never carry message text, tool arguments or "
                  "results, instructions or keys.",
             query=[("thread_id", "string", "Filter by thread.", None), ("run_id", "string", "Filter by run.", None),
                    ("assistant_id", "string", "Filter by assistant.", None),
                    ("type", "string", "Filter by type, e.g. llm_call, tool_call, run_status, db_query, api_call (a program's call to a conversation route: method, route and status in `detail`, plus count, last_at and run_status for polls grouped).", None),
                    ("since", "string", "ISO-8601 instant, e.g. 2026-11-01T12:00:00Z.", None),
                    ("limit", "integer", "1 to 500, default 50.", "50")],
             responses=[ok({"type": "array", "items": S("AuditEvent")}, [AUDIT_EVENT, DB_QUERY_EVENT]),
                        e400(err("since must be an ISO-8601 instant, like 2026-11-01T12:00:00Z", "invalid_request"))]),
        dict(id="usageCosts", name="Usage costs", method="GET", path="/usage/costs",
             desc="What the model calls cost (FinOps for AI): totals of a period and the same sums by model, thread "
                  "and assistant, most expensive first. Each call is priced when it is made, with the model's public "
                  "price; a model without a known price counts in `unpriced_calls`, never as zero. Without `since`, "
                  "the last 30 days; with `thread_id` and no `since`, the whole thread.",
             query=[("since", "string", "ISO-8601 instant, inclusive. Default: 30 days ago (none with thread_id).", None),
                    ("until", "string", "ISO-8601 instant, exclusive. Default: now.", None),
                    ("thread_id", "string", "Only the calls of this thread.", None)],
             responses=[ok(S("UsageCosts"), {
                 "total": {"cost_usd": 0.0123, "input_cost_usd": 0.0081, "output_cost_usd": 0.0042,
                           "prompt_tokens": 18240, "completion_tokens": 1650, "calls": 14, "unpriced_calls": 1,
                           "cost_per_million_tokens": 0.65},
                 "by_model": [{"id": "anthropic:claude-haiku-5-5", "cost_usd": 0.0098, "input_cost_usd": 0.0064,
                               "output_cost_usd": 0.0034, "prompt_tokens": 12000, "completion_tokens": 1100,
                               "calls": 9, "unpriced_calls": 0, "cost_per_million_tokens": 0.748092}],
                 "by_thread": [{"id": THREAD_ID, "cost_usd": 0.0123, "input_cost_usd": 0.0081, "output_cost_usd": 0.0042,
                                "prompt_tokens": 18240, "completion_tokens": 1650, "calls": 14, "unpriced_calls": 1,
                                "cost_per_million_tokens": 0.65}],
                 "by_assistant": [{"id": ASST_ID, "cost_usd": 0.0123, "input_cost_usd": 0.0081,
                                   "output_cost_usd": 0.0042, "prompt_tokens": 18240, "completion_tokens": 1650,
                                   "calls": 14, "unpriced_calls": 1, "cost_per_million_tokens": 0.65}],
                 "embeddings": {
                     "total": {"cost_usd": 0.0002, "input_cost_usd": 0.0002, "output_cost_usd": 0, "prompt_tokens": 10000,
                               "completion_tokens": 0, "calls": 1, "unpriced_calls": 0, "cost_per_million_tokens": 0.02},
                     "by_operation": [{"id": "index", "cost_usd": 0.0002, "input_cost_usd": 0.0002, "output_cost_usd": 0,
                                       "prompt_tokens": 10000, "completion_tokens": 0, "calls": 1, "unpriced_calls": 0,
                                       "cost_per_million_tokens": 0.02}]},
                 "store": "postgres"}),
                        e400(err("since must not be after until", "invalid_request"))]),
    ]),
]

# The two APIs, each with its sections, in this order in the OpenAPI file and in api-reference.md
# (x-tagGroups for the docs page; the Postman collection keeps POSTMAN_ORDER).
TAG_GROUPS = [
    ("Agent Server API",
     "Made for this server: the sync chat (one call, one answer), its settings and tools, the Telegram channels, "
     "the tool flows and their connections, the knowledge bases, the MCP servers, and the audit trail. The playground uses these routes.",
     ["Health and diagnostics", "Chat (sync API)", "Settings", "Tools catalog", "Channels", "Tool flows",
      "Flow connections", "Table viewer", "Knowledge bases", "MCP servers", "Audit"]),
    ("OpenAI Assistants API (/v1, legacy)",
     "A copy of the OpenAI Assistants API, so that code and flows written for it (the OpenAI SDKs, n8n, Node-RED) "
     "work by changing only the address and the key: assistants, threads, messages, runs with polling, files and vector stores. "
     "Kept for compatibility; for a new integration, the sync chat is simpler.",
     ["Models (/v1)", "Assistants (/v1)", "Threads (/v1)", "Messages (/v1)", "Runs (/v1)", "Files (/v1)", "Vector stores (/v1)"]),
]
_GROUP_ORDER = [t for _, _, tags in TAG_GROUPS for t in tags]
assert sorted(_GROUP_ORDER) == sorted(f for f, _, _ in FOLDERS), "every folder belongs to one group"
FOLDERS = sorted(FOLDERS, key=lambda folder: _GROUP_ORDER.index(folder[0]))
GROUP_OF = {t: name for name, _, tags in TAG_GROUPS for t in tags}

# Postman only: the Node-RED flows of the local E2E stack (docker compose -f docker-compose.e2e.yml).
NODE_RED_FOLDER = ("Node-RED E2E flows (local)", """\
Flows of the end-to-end suite, reachable while the E2E stack runs
(`docker compose -f docker-compose.e2e.yml up`, see `e2e/README.md`). Each flow drives the Agent Server
with a mock model and answers PASS/FAIL details. They use `{{nodeRedUrl}}` and need no API key.""", [
    dict(id="e2eOrders", name="E2E orders flow", method="POST", path="/e2e/orders", auth=False, base="nodeRedUrl",
         desc="Orders support: client tool cycle with `get_order_status`."),
    dict(id="e2eWeather", name="E2E weather flow", method="POST", path="/e2e/weather", auth=False, base="nodeRedUrl",
         desc="Weather assistant: `/v1` run with `requires_action` and `submit_tool_outputs`."),
    dict(id="e2eRetry", name="E2E retry flow", method="POST", path="/e2e/retry", auth=False, base="nodeRedUrl",
         desc="Retries after a model error."),
])

# ---------------------------------------------------------------- OpenAPI


def build_openapi():
    paths = {}
    for folder, _, eps in FOLDERS:
        for ep in eps:
            if ep.get("openapi_skip"):
                continue
            op = {"tags": [folder], "operationId": ep["id"], "summary": ep["name"], "description": ep["desc"]}
            if ep.get("auth") is False:
                op["security"] = []
            params = []
            for seg in ep["path"].split("/"):
                if seg.startswith("{"):
                    pname = seg[1:-1]
                    var, d = PATH_VARS[pname]
                    params.append({"name": pname, "in": "path", "required": True, "description": d,
                                   "schema": STR, "example": example_id(var, ep)})
            for qn, qt, qd, qex in ep.get("query", []):
                p = {"name": qn, "in": "query", "required": False, "description": qd, "schema": {"type": qt}}
                if qex is not None:
                    p["example"] = int(qex) if qt == "integer" else qex
                params.append(p)
            if params:
                op["parameters"] = params
            if "body" in ep:
                op["requestBody"] = {"required": True, "content": {"application/json": {
                    "schema": ep["body_schema"], "example": openapi_value(ep["body"])}}}
            if "form" in ep:
                op["requestBody"] = {"required": True, "content": {"multipart/form-data": {"schema": ep["form_schema"]}}}
                if "json_alternative" in ep:
                    op["requestBody"]["content"]["application/json"] = {"schema": ep["json_alternative"]}
            op["responses"] = {}
            for r in ep.get("responses", []):
                media = {"schema": r["schema"]} if r["example"] is None else {"schema": r["schema"], "example": r["example"]}
                op["responses"][r["status"]] = {"description": r["desc"], "content": {r.get("content_type", "application/json"): media}}
            if ep["id"] == "chat":
                # streaming variant documented on the same operation
                op["description"] += ("\n\nWith `\"stream\": true` the answer is `text/event-stream`: `delta` events with "
                                      "pieces of text, then exactly one `message`, `tool_call` or `error` event whose data "
                                      "is the same JSON as the non-streaming reply. Closing the connection cancels it.")
                c = op["responses"]["200"]["content"]
                c["application/json"]["examples"] = {
                    "message": {"summary": "Message", "value": REPLY_MESSAGE},
                    "tool_call": {"summary": "Client tool call", "value": REPLY_TOOL}}
                del c["application/json"]["example"]
                c["text/event-stream"] = {"schema": {"type": "string"}, "example": SSE_EXAMPLE}
            if ep.get("auth") is not False:
                op["responses"]["401"] = {"$ref": "#/components/responses/Unauthorized"}
            paths.setdefault(ep["path"], {})[ep["method"].lower()] = op
    return {
        "openapi": "3.0.3",
        "info": {"title": "Agent Server API", "version": "1.0.0", "description": INTRO,
                 "license": {"name": "See LICENSE in the repository"}},
        "servers": [{"url": PROD_URL, "description": "Production (your Railway domain)"},
                    {"url": LOCAL_URL, "description": "Local (docker compose or ./gradlew bootRun)"}],
        "security": [{"bearerAuth": []}],
        "tags": [{"name": f, "description": d} for f, d, _ in FOLDERS],
        "x-tagGroups": [{"name": name, "tags": tags} for name, _, tags in TAG_GROUPS],
        "paths": paths,
        "components": {
            "securitySchemes": {"bearerAuth": {"type": "http", "scheme": "bearer",
                                               "description": "One of the server's AGENT_API_KEYS."}},
            "responses": {"Unauthorized": {"description": "Missing or wrong API key", "content": {"application/json": {
                "schema": {"oneOf": [S("Error"), S("V1Error")]},
                "example": err("Missing API key. Send Authorization: Bearer <key>.", "invalid_api_key")}}}},
            "schemas": SCHEMAS,
        },
    }


def example_id(var, ep):
    return (ep.get("var_defaults") or {}).get(var) or {
        "conversation_id": THREAD_ID, "thread_id": THREAD_ID, "run_id": RUN_ID, "message_id": MSG_ID,
        "assistant_id": ASST_ID, "tool_name": "get_weather", "media_id": MEDIA_ID, "channel_id": CHANNEL["id"],
        "channel_message_id": CHANNEL_MSG["id"], "contact_id": CHANNEL_CONTACT["id"],
        "flow_id": FLOW_ID, "execution_id": FEXEC_ID, "flow_connection_id": FCONN_ID, "db_schema": "public",
        "db_table": "orders", "mcp_server_id": MCP_ID, "knowledge_base_id": BASE_ID, "file_id": FILE_ID, "file_batch_id": BATCH_ID}[var]


def openapi_value(v):
    """Replaces Postman {{vars}} in examples with realistic ids."""
    s = json.dumps(v)
    for var in ("conversation_id", "thread_id", "run_id", "message_id", "assistant_id", "tool_call_id", "file_id"):
        s = s.replace("{{%s}}" % var, {"tool_call_id": CALL_ID}.get(var) or example_id(var, {}))
    return json.loads(s.replace("{{bot_token}}", "<token from @BotFather>"))


# ---------------------------------------------------------------- Postman


def pid(seed):
    return str(uuid.uuid5(uuid.NAMESPACE_URL, "agent-server/" + seed))


def postman_url(ep, query_values=True):
    base = ep.get("base", "baseUrl")
    segs = []
    for seg in ep["path"].strip("/").split("/"):
        segs.append("{{%s}}" % PATH_VARS[seg[1:-1]][0] if seg.startswith("{") else seg)
    raw = "{{%s}}/%s" % (base, "/".join(segs))
    url = {"raw": raw, "host": ["{{%s}}" % base], "path": segs}
    q = []
    for qn, _, qd, qex in ep.get("query", []):
        q.append({"key": qn, "value": qex or "", "description": qd, "disabled": qex is None})
    if q:
        url["query"] = q
        enabled = [f"{x['key']}={x['value']}" for x in q if not x["disabled"]]
        if enabled:
            url["raw"] += "?" + "&".join(enabled)
    return url


def test_script(ep):
    lines = []
    statuses = [r["status"] for r in ep.get("responses", []) if r["status"].startswith("2")] or ["200"]
    lines += [ep.get("postman_test") or f"pm.test('Status is {statuses[0]}', () => pm.response.to.have.status({statuses[0]}));"]
    sets = []
    for var, field in (ep.get("save") or {}).items():
        sets.append(f"if (body && body.{field}) pm.collectionVariables.set('{var}', body.{field});")
    if ep.get("save_tool_call"):
        sets.append("if (body && body.type === 'tool_call') pm.collectionVariables.set('tool_call_id', body.tool_call_id);")
    if ep.get("save_required_call"):
        sets.append("const calls = body && body.required_action && body.required_action.submit_tool_outputs.tool_calls;")
        sets.append("if (calls && calls.length) pm.collectionVariables.set('tool_call_id', calls[0].id);")
    if ep.get("save_first_message"):
        sets.append("if (body && body.data && body.data.length) pm.collectionVariables.set('message_id', body.data[0].id);")
    if ep.get("save_media_id"):
        sets.append("const media = Array.isArray(body) && body.flatMap(m => m.images || []).find(u => u.startsWith('/media/'));")
        sets.append("if (media) pm.collectionVariables.set('media_id', media.split('/').pop());")
    if ep.get("delete_previous_thread"):
        lines.insert(0, "// Deletes the thread of the earlier requests before this one replaces {{thread_id}}.")
        sets.insert(0, "const previous = pm.collectionVariables.get('thread_id');")
        sets.insert(1, "if (previous && body && body.thread_id && previous !== body.thread_id) pm.sendRequest({ url: pm.variables.replaceIn('{{baseUrl}}/v1/threads/') + previous, method: 'DELETE', header: { Authorization: 'Bearer ' + pm.variables.get('apiKey') } }, () => {});")
    if sets:
        lines.append("let body; try { body = pm.response.json(); } catch (e) { body = null; }")
        lines += sets
    if ep.get("poll"):
        lines += POLL_SCRIPT
    return [{"listen": "test", "script": {"type": "text/javascript", "exec": lines}}]


# Waits (up to ~40 s) while the run is queued or in progress, so the Collection Runner can go on.
POLL_SCRIPT = """
const pending = ['queued', 'in_progress', 'cancelling'];
const runUrl = pm.variables.replaceIn('{{baseUrl}}/v1/threads/{{thread_id}}/runs/{{run_id}}');
const auth = { Authorization: 'Bearer ' + pm.variables.get('apiKey') };
function poll(attempt) {
  pm.sendRequest({ url: runUrl, method: 'GET', header: auth }, (error, res) => {
    if (error) { console.log(error); return; }
    const run = res.json();
    if (pending.includes(run.status) && attempt < 20) { setTimeout(() => poll(attempt + 1), 2000); return; }
    console.log('Run status:', run.status);
    pm.collectionVariables.set('run_status', run.status);
    const calls = run.required_action && run.required_action.submit_tool_outputs.tool_calls;
    if (calls && calls.length) pm.collectionVariables.set('tool_call_id', calls[0].id);
  });
}
poll(0);""".strip("\n").split("\n")


def postman_request(ep, body=None):
    req = {"method": ep["method"], "header": [], "url": postman_url(ep), "description": ep["desc"]}
    if ep.get("auth") is False:
        req["auth"] = {"type": "noauth"}
    for k, v in ep.get("headers", []):
        req["header"].append({"key": k, "value": v})
    if "form" in ep:
        req["body"] = {"mode": "formdata", "formdata": [
            {"key": k, "type": "file", "src": []} if k == "file" else {"key": k, "type": "text", "value": v} for k, v in ep["form"].items()]}
        return req
    b = ep.get("postman_body", ep.get("body")) if body is None else body
    if b is not None:
        req["header"].append({"key": "Content-Type", "value": "application/json"})
        req["body"] = {"mode": "raw", "raw": json.dumps(b, indent=2, ensure_ascii=False),
                       "options": {"raw": {"language": "json"}}}
    return req


def postman_response(ep, name, status, example, content_type="application/json", body=None):
    codes = {"200": "OK", "201": "Created", "400": "Bad Request", "401": "Unauthorized", "404": "Not Found", "409": "Conflict"}
    return {
        "id": pid(f"{ep['id']}/{name}"), "name": name, "originalRequest": postman_request(ep, body),
        "status": codes.get(status, ""), "code": int(status),
        "_postman_previewlanguage": "json" if content_type == "application/json" else "text",
        "header": [{"key": "Content-Type", "value": content_type}],
        "body": "" if example is None else example if isinstance(example, str) else json.dumps(example, indent=2, ensure_ascii=False),
    }


def postman_item(ep):
    responses = [postman_response(ep, f"{r['status']} {r['desc']}", r["status"], r["example"], r.get("content_type", "application/json"))
                 for r in ep.get("responses", [])]
    for name, body, ex in ep.get("extra_examples", []):
        responses.append(postman_response(ep, name, "200", ex, body=body))
    return {"id": pid(ep["id"]), "name": ep["name"], "request": postman_request(ep),
            "response": responses, "event": test_script(ep) if ep.get("responses") else []}


# Order of the Postman collection: runnable top to bottom with the Collection Runner (create, use,
# then delete in Cleanup). The OpenAPI file keeps the reference order of FOLDERS.
POSTMAN_ORDER = [
    ("Health and diagnostics", ["health", "version", "jokeGet", "jokePost"]),
    ("Settings", ["listModels", "listAudioModels", "getModel", "setModel", "getSystemPrompt", "setSystemPrompt"]),
    ("Chat (sync API)", ["createSyncThread", "chat", "toolResult", "chatStream", "threadHistory", "stopThread", "getMedia",
                         "listSyncThreads", "listThreadSummaries", "listPlaygroundMessages", "listApiRuns", "listApiRunCalls", "getApiRunTimeline", "getPlaygroundKey", "listProviderKeys", "saveProviderKey", "removeProviderKey", "getPlaygroundSession", "playgroundLogin", "playgroundLogout", "deleteSyncThread"]),
    ("Tools catalog", ["listTools", "generateTool", "generateAssistant", "createTool", "getTool", "updateTool"]),
    ("Models (/v1)", ["listModelsV1"]),
    ("Assistants (/v1)", ["createAssistant", "listAssistants", "getAssistant", "updateAssistant"]),
    ("Threads (/v1)", ["createThread", "getThread", "updateThread"]),
    ("Messages (/v1)", ["createMessage", "listMessages", "getMessage"]),
    ("Runs (/v1)", ["createRun", "getRun", "submitToolOutputs", "listRuns", "listRunSteps", "createThreadAndRun", "cancelRun"]),
    ("Tool flows", ["createFlow", "listFlows", "getFlow", "updateFlow", "testFlow", "publishFlow", "listFlowExecutions",
                    "getFlowExecution", "unpublishFlow", "deleteFlow"]),
    ("Audit", ["auditEvents", "usageCosts"]),
    ("Cleanup", ["deleteThread", "deleteAssistant", "deleteTool"]),
    # After Cleanup: needs a real bot, so it is not part of the runnable flow
    ("Channels", ["createChannel", "listChannels", "getChannel", "updateChannel", "activateChannel", "newVerifyToken", "listChannelContacts", "updateChannelContact", "listChannelMessages",
                  "cancelChannelMessage", "retryChannelMessage", "deactivateChannel", "deleteChannel"]),
    # Needs a real API or database to test against
    ("Flow connections", ["createFlowConnection", "listFlowConnections", "getFlowConnection", "updateFlowConnection",
                          "testFlowConnection", "deleteFlowConnection"]),
    # Needs a Postgres connection with tables
    ("Table viewer", ["listDbSchemas", "listDbTables", "getDbTable", "listDbRows", "countDbRows", "runDbQuery"]),
    # Need PostgreSQL, an embedding model and a file chosen by hand
    ("Files (/v1)", ["createFile", "listFiles", "getFile", "getFileContent"]),
    ("Vector stores (/v1)", ["createVectorStore", "listVectorStores", "getVectorStore", "updateVectorStore", "attachFile", "listVectorStoreFiles",
                             "getVectorStoreFile", "createFileBatch", "getFileBatch", "listFileBatchFiles", "searchVectorStore", "detachFile",
                             "deleteVectorStore", "deleteFile"]),
    ("Knowledge bases", ["knowledgeStatus", "createKnowledgeBase", "listKnowledgeBases", "getKnowledgeBase", "updateKnowledgeBase",
                         "uploadDocument", "listDocuments", "retryDocument", "deleteDocument", "deleteKnowledgeBase"]),
    # Needs the service on the internet
    ("MCP servers", ["createMcpServer", "listMcpServers", "getMcpServer", "updateMcpServer", "checkMcpServer", "refreshMcpServer", "deleteMcpServer"]),
]
CLEANUP_DESC = "Deletes what the requests above created: the last `/v1` thread, the assistant and the dynamic tool."


def build_postman():
    by_id = {e["id"]: (f, d, e) for f, d, eps in FOLDERS for e in eps}
    descs = {f: d for f, d, _ in FOLDERS}
    ordered = [i for _, ids in POSTMAN_ORDER for i in ids]
    assert sorted(ordered) == sorted(by_id), set(by_id) ^ set(ordered)
    items = [{"id": pid("folder/" + f), "name": f, "description": descs.get(f, CLEANUP_DESC),
              "item": [postman_item(by_id[i][2]) for i in ids]} for f, ids in POSTMAN_ORDER]
    f, d, eps = NODE_RED_FOLDER
    items.append({"id": pid("folder/" + f), "name": f, "description": d, "item": [postman_item(e) for e in eps]})
    variables = [("baseUrl", PROD_URL), ("nodeRedUrl", NODE_RED_URL), ("conversation_id", ""), ("thread_id", ""),
                 ("assistant_id", ""), ("run_id", ""), ("message_id", ""), ("tool_call_id", ""), ("tool_name", "get_weather"), ("run_status", ""),
                 ("media_id", ""), ("bot_token", ""), ("channel_id", ""), ("channel_message_id", ""), ("contact_id", ""),
                 ("flow_id", ""), ("execution_id", ""), ("flow_connection_id", ""), ("db_schema", "public"), ("db_table", "orders"),
                 ("knowledge_base_id", ""), ("mcp_server_id", ""), ("file_id", ""), ("file_batch_id", "")]
    quick = """

## Quick start in Postman

1. Import this collection and `agent-server.postman_environment.json`.
2. In the environment, set `apiKey` (current value only, so it is not synced) and pick `baseUrl`.
3. Sync API: run **Create thread** → **Send message**. On a `tool_call`, run **Send tool result**.
4. `/v1`: **Create assistant** → **Create thread** → **Create run** → **Get run (poll)** (waits until
   `requires_action` or a final status) → **Submit tool outputs** (waits until done) → **List messages**.

Ids returned by the create calls are saved to collection variables automatically, so the whole collection
also runs top to bottom in the Collection Runner; **Cleanup** deletes what it created.
Uncheck **Channels** in the runner: it needs a real Telegram bot and an existing assistant. Uncheck **Files**,
**Vector stores** and **Knowledge bases** too, unless the server has PostgreSQL and you chose the file of **Send file** and **Send document**.

> ⚠️ **Set global model** and **Set system prompt** change the server for everyone. Skip them in the
> runner when pointing at production."""
    return {
        "info": {"_postman_id": pid("collection"), "name": "Agent Server API",
                 "description": INTRO + quick,
                 "schema": "https://schema.getpostman.com/json/collection/v2.1.0/collection.json"},
        "auth": {"type": "bearer", "bearer": [{"key": "token", "value": "{{apiKey}}", "type": "string"}]},
        "item": items,
        "variable": [{"key": k, "value": v, "type": "string"} for k, v in variables],
    }


def build_environment():
    return {
        "id": pid("environment"), "name": "Agent Server",
        "values": [
            {"key": "baseUrl", "value": PROD_URL, "type": "default", "enabled": True},
            {"key": "apiKey", "value": "", "type": "secret", "enabled": True},
            {"key": "nodeRedUrl", "value": NODE_RED_URL, "type": "default", "enabled": True},
        ],
        "_postman_variable_scope": "environment",
    }


# ---------------------------------------------------------------- Markdown (single-file reference)

POSTMAN_VARS = [
    ("baseUrl", "environment", "API address; production by default, `http://localhost:8947` locally"),
    ("apiKey", "environment", "your key (one of `AGENT_API_KEYS`); fill **Current value** only"),
    ("nodeRedUrl", "environment", "Node-RED of the E2E stack, `http://localhost:1880`"),
    ("conversation_id", "collection", "saved by **Create thread** (sync API)"),
    ("thread_id", "collection", "saved by **Create thread** (/v1) and **Create thread and run**"),
    ("assistant_id", "collection", "saved by **Create assistant**"),
    ("run_id", "collection", "saved by **Create run** and **Create thread and run**"),
    ("message_id", "collection", "saved by **Add message** and **List messages**"),
    ("tool_call_id", "collection", "saved by **Send message** (on `tool_call`) and **Get run (poll)**"),
    ("tool_name", "collection", "`get_weather` by default; saved by **Create tool**"),
    ("media_id", "collection", "saved by **Thread history** when a message has an image"),
    ("bot_token", "collection", "token of a test bot, for **Create channel**; fill **Current value** only"),
    ("channel_id", "collection", "saved by **Create channel**"),
    ("contact_id", "collection", "copy it from **List channel contacts**"),
    ("channel_message_id", "collection", "copy it from **List channel messages**"),
    ("knowledge_base_id", "collection", "saved by **Create knowledge base** and **Create vector store**"),
    ("file_id", "collection", "saved by **Send file** and **Send document**"),
    ("file_batch_id", "collection", "saved by **Create file batch**"),
    ("run_status", "collection", "last status seen by the polling scripts"),
]


def md_type(raw):
    s = raw
    while isinstance(s, dict) and "$ref" in s:
        s = SCHEMAS[s["$ref"].split("/")[-1]]
    if not isinstance(s, dict):
        return "any"
    if s.get("type") == "array":
        it = s.get("items", {})
        t = "array of " + (it["$ref"].split("/")[-1] if "$ref" in it else it.get("type", "any"))
    elif "oneOf" in s:
        t = " \\| ".join(o["$ref"].split("/")[-1] if "$ref" in o else o.get("type", "any") for o in s["oneOf"])
    else:
        t = s.get("type") or (raw["$ref"].split("/")[-1] if "$ref" in raw else "any")
    if s.get("nullable"):
        t += ", nullable"
    return t


def md_resolve(raw):
    s = raw
    while "$ref" in s:
        s = SCHEMAS[s["$ref"].split("/")[-1]]
    if "allOf" in s:
        out = {"type": "object", "properties": {}, "required": []}
        for part in s["allOf"]:
            r = md_resolve(part)
            out["properties"].update(r.get("properties", {}))
            out["required"] += r.get("required", [])
        return out
    return s


def md_fields(raw, prefix="", depth=0):
    """Rows (name, type, required, description) of an object schema, nested fields with dotted names."""
    s = md_resolve(raw)
    rows, req = [], set(s.get("required", []))
    for name, prop in s.get("properties", {}).items():
        d = md_resolve(prop) if "$ref" in prop else prop
        desc = d.get("description") or prop.get("description") or ""
        if d.get("enum"):
            desc = (desc + " " if desc else "") + "One of: " + ", ".join(f"`{v}`" for v in d["enum"]) + "."
        if "default" in d:
            desc = (desc + " " if desc else "") + f"Default `{json.dumps(d['default'])}`."
        rows.append((prefix + name, md_type(prop), name in req, desc))
        child = d.get("items") if d.get("type") == "array" else prop
        if depth < 2 and isinstance(child, dict):
            c = md_resolve(child) if "$ref" in child or "allOf" in child else child
            if c.get("properties") and c is not s:
                rows += md_fields(c, prefix + name + ("[]." if d.get("type") == "array" else "."), depth + 1)
    return rows


def md_cell(text):
    return str(text).replace("|", "\\|").replace("\n", " ")


def md_curl(ep):
    path = ep["path"]
    for seg in path.split("/"):
        if seg.startswith("{"):
            path = path.replace(seg, example_id(PATH_VARS[seg[1:-1]][0], ep))
    q = [f"{n}={ex}" for n, _, _, ex in ep.get("query", []) if ex is not None]
    base = "$NODE_RED_URL" if ep.get("base") == "nodeRedUrl" else "$BASE_URL"
    url = base + path + ("?" + "&".join(q) if q else "")
    body = ep.get("body")
    stream = isinstance(body, dict) and body.get("stream") is True
    lines = [f"curl {'-N ' if stream else ''}-X {ep['method']} \"{url}\""]
    if ep.get("auth") is not False:
        lines.append('-H "Authorization: Bearer $API_KEY"')
    lines += [f"-F {k}={'@' if k == 'file' else ''}{v}" for k, v in ep.get("form", {}).items()]
    if body is not None:
        lines.append('-H "Content-Type: application/json"')
        lines.append("-d '" + json.dumps(openapi_value(body), indent=2, ensure_ascii=False).replace("'", "'\\''") + "'")
    return " \\\n  ".join(lines)


def md_endpoint(ep, number):
    out = [f"### {number} {ep['name']}", "", f"`{ep['method']} {ep['path']}`" +
           (" · no API key" if ep.get("auth") is False else " · requires `Authorization: Bearer`"), "", ep["desc"], ""]
    path_params = [seg[1:-1] for seg in ep["path"].split("/") if seg.startswith("{")]
    if path_params:
        out += ["**Path parameters**", "", "| Name | Postman variable | Description |", "| --- | --- | --- |"]
        out += [f"| `{n}` | `{{{{{PATH_VARS[n][0]}}}}}` | {md_cell(PATH_VARS[n][1])} |" for n in path_params] + [""]
    if ep.get("query"):
        out += ["**Query parameters**", "", "| Name | Type | Description |", "| --- | --- | --- |"]
        out += [f"| `{n}` | {t} | {md_cell(d)} |" for n, t, d, _ in ep["query"]] + [""]
    if "body_schema" in ep:
        out += ["**Request body** (`application/json`)", "", "| Field | Type | Required | Description |", "| --- | --- | --- | --- |"]
        out += [f"| `{n}` | {md_cell(t)} | {'yes' if r else ''} | {md_cell(d)} |" for n, t, r, d in md_fields(ep["body_schema"])] + [""]
    if "form_schema" in ep:
        out += ["**Request body** (`multipart/form-data`)", "", "| Field | Type | Required | Description |", "| --- | --- | --- | --- |"]
        out += [f"| `{n}` | {md_cell(t)} | {'yes' if r else ''} | {md_cell(d)} |" for n, t, r, d in md_fields(ep["form_schema"])] + [""]
    out += ["**Example request**", "", "```bash", md_curl(ep), "```", ""]
    saves = list((ep.get("save") or {}).keys())
    if ep.get("save_tool_call") or ep.get("save_required_call"):
        saves.append("tool_call_id")
    if ep.get("save_first_message"):
        saves.append("message_id")
    if ep.get("save_media_id"):
        saves.append("media_id")
    if ep.get("poll"):
        out += ["In Postman, the test script polls the run every 2 s (up to ~40 s) until it leaves "
                "`queued`/`in_progress`, then saves `tool_call_id` and `run_status`.", ""]
    if saves:
        out += ["In Postman this request saves " + ", ".join(f"`{{{{{v}}}}}`" for v in dict.fromkeys(saves)) + ".", ""]
    if ep.get("responses"):
        out += ["**Responses**", ""]
        for r in ep["responses"]:
            out += [f"`{r['status']}` {r['desc']}", ""]
            if r.get("content_type") == "text/event-stream":
                out += ["```text", r["example"].rstrip(), "```", ""]
            elif r["example"] is None:
                out += [f"The file's bytes, with `Content-Type` `{r['content_type']}` (or the type of the stored file).", ""]
            else:
                out += ["```json", json.dumps(r["example"], indent=2, ensure_ascii=False), "```", ""]
        for name, _, example in ep.get("extra_examples", []):
            out += [f"`200` {name}", "", "```json", json.dumps(example, indent=2, ensure_ascii=False), "```", ""]
    return out


def build_markdown():
    folders = FOLDERS + [NODE_RED_FOLDER]
    out = [
        "<!-- Generated by docs/collection/generate.py: edit that file and run it again. -->",
        "",
        "# Agent Server API: collections and reference",
        "",
        "Everything about the API collections of this project in one file: what each file is, how to use it in "
        "Postman and Theneo, and every endpoint with its parameters, body, a `curl` example and the responses. "
        "All ids and data in the examples are synthetic.",
        "",
        "## Contents",
        "",
        "- [1. Files](#1-files)",
        "- [2. Postman](#2-postman)",
        "- [3. Theneo and the Try it console](#3-theneo-and-the-try-it-console)",
        "- [4. Keeping the files up to date](#4-keeping-the-files-up-to-date)",
        "- [5. Overview of the API](#5-overview-of-the-api)",
        "- [6. Endpoints at a glance](#6-endpoints-at-a-glance)",
    ]
    group = None
    for i, (f, _, _) in enumerate(folders, start=7):
        if GROUP_OF.get(f) and GROUP_OF[f] != group:
            group = GROUP_OF[f]
            out.append(f"- **[{group}](#{re.sub(r'[^a-z0-9 -]', '', group.lower()).replace(' ', '-')})**")
        anchor = re.sub(r"[^a-z0-9 -]", "", f"{i}. {f}".lower()).replace(" ", "-")
        out.append(f"{'  ' if GROUP_OF.get(f) else ''}- [{i}. {f}](#{anchor})")
    out += ["", "## 1. Files", "", "All in `docs/collection/`:", "",
            "| File | What it is | Use it in |", "| --- | --- | --- |",
            "| `openapi.yaml` | OpenAPI 3.0, grouped by resource, with schemas, examples and errors | Theneo, Swagger UI, Redoc, code generators |",
            "| `agent-server.postman_collection.json` | Postman collection v2.1, ordered as a runnable flow, with test scripts | Postman (Collection Runner), Theneo |",
            "| `agent-server.postman_environment.json` | environment template: `baseUrl`, `apiKey` (empty), `nodeRedUrl` | Postman |",
            "| `api-reference.md` | this file | reading, docs sites, onboarding |",
            "| `generate.py` | the single source of the four files above | editing |",
            "", "Never put a real API key in any of these files: requests use `{{apiKey}}` (Postman) or `$API_KEY` (shell).",
            "", "## 2. Postman", "", "### 2.1 Import", "",
            "1. **File → Import** and drop `agent-server.postman_collection.json` and `agent-server.postman_environment.json`.",
            "2. Select the **Agent Server** environment (top right).",
            "3. Set `apiKey` in **Current value** only. Postman does not sync current values, so the key stays on your machine.",
            f"4. `baseUrl` points at a production placeholder (`{PROD_URL}`): put your own domain, or `{LOCAL_URL}` for a local server.",
            "", "Authentication is configured once on the collection (`Bearer {{apiKey}}`); every request inherits it, "
            "except **Health check** and the Node-RED flows, which need no key.",
            "", "### 2.2 Variables", "", "| Variable | Scope | What it holds |", "| --- | --- | --- |"]
    out += [f"| `{{{{{k}}}}}` | {sc} | {d} |" for k, sc, d in POSTMAN_VARS]
    out += ["", "The test script of each create request saves the returned id, so the next requests work without copying ids by hand.",
            "", "### 2.3 Order of the collection", "",
            "The collection is ordered as a flow that runs top to bottom (the OpenAPI file keeps a by-resource order):", ""]
    by_id = {e["id"]: e for _, _, eps in FOLDERS for e in eps}
    for i, (f, ids) in enumerate(POSTMAN_ORDER, start=1):
        out.append(f"{i}. **{f}**: " + " → ".join(by_id[x]["name"] for x in ids))
    out.append(f"{len(POSTMAN_ORDER) + 1}. **{NODE_RED_FOLDER[0]}**: " + " → ".join(e["name"] for e in NODE_RED_FOLDER[2]))
    out += ["", "### 2.4 Typical flows by hand", "",
            "**Sync API with a client tool:**", "",
            "1. Chat (sync API) → **Create thread** (saves `conversation_id`).",
            "2. **Send message**. The answer is `type: message` (done) or `type: tool_call` (saves `tool_call_id`).",
            "3. On `tool_call`, run the tool on your side and send its result with **Send tool result**. Repeat until a `message`.",
            "4. **Thread history** shows the conversation; **Delete thread** removes it.",
            "", "**OpenAI-compatible `/v1` with polling:**", "",
            "1. **Create assistant** (saves `assistant_id`).",
            "2. **Create thread** with the first user message (saves `thread_id`).",
            "3. **Create run** (saves `run_id`), then **Get run (poll)**, which waits while the run is `queued`/`in_progress`.",
            "4. If the status is `requires_action`, **Submit tool outputs** with one output per call (uses `tool_call_id`), and it waits again.",
            "5. When the run is `completed`, **List messages** shows the assistant's answer.",
            "", "### 2.5 Collection Runner", "",
            "1. Right-click the collection → **Run collection**.",
            "2. Pick the **Agent Server** environment.",
            "3. Uncheck **Set global model** and **Set system prompt** when `baseUrl` is production: they change the server for every client.",
            "4. Uncheck the **Node-RED E2E flows (local)** folder unless the E2E stack is running.",
            "5. Run. **Cleanup** deletes the `/v1` thread, the assistant and the tool the run created; "
            "**Create thread and run** deletes the earlier `/v1` thread before replacing `{{thread_id}}`.",
            "", "### 2.6 Node-RED E2E flows", "",
            "Start the E2E stack with `docker compose -f docker-compose.e2e.yml up` (see `e2e/README.md`). "
            "The flows answer at `{{nodeRedUrl}}` (`http://localhost:1880` by default) and drive the Agent Server with a mock model.",
            "", "## 3. Theneo and the Try it console", "",
            "1. In Theneo, create a project → **Import API** → upload `openapi.yaml`, or point it at the raw file URL on GitHub so later imports pick up changes. The Postman collection also imports, but the OpenAPI file carries the schemas.",
            "2. Theneo builds one section per tag, with descriptions, schemas and an example for each response code. The tags come in two groups (`x-tagGroups`): **Agent Server API** and **OpenAI Assistants API (/v1, legacy)**.",
            "3. **Try it** offers the spec's two `servers` (production and `localhost:8947`) and asks for the bearer token (`bearerAuth`). Readers paste their own key; never save a key in the settings of a public doc.",
            "4. After changing a route, regenerate the files (section 4) and re-import or sync `openapi.yaml`.",
            "",
            "The paschoalick.com site has the same reference with its own Try it (`docs/` of the site, built from `openapi.yaml`).",
            "",
            "**CORS:** a Try it console calls the API from the reader's browser. The API must answer with "
            "`Access-Control-Allow-Origin` for the docs origin (for example `https://paschoalick.com`); otherwise the browser "
            "blocks the call and only Postman and `curl` work. That is a backend setting (a CORS policy in `SecurityConfig`) "
            "or a request proxy on the docs platform.",
            "", "## 4. Keeping the files up to date", "",
            "```bash", "python3 docs/collection/generate.py   # needs PyYAML", "```", "",
            "Edit `FOLDERS` (endpoints, bodies, examples), `SCHEMAS` (OpenAPI schemas) or `POSTMAN_ORDER` (order of the collection) in `generate.py`, "
            "then run it. It rewrites `openapi.yaml`, the Postman collection and environment, and this file.",
            "", "## 5. Overview of the API", "",
            "Base URLs:", "", f"- Production: `{PROD_URL}`", f"- Local: `{LOCAL_URL}`", "",
            "In the `curl` examples below, set:", "",
            "```bash", f"export BASE_URL={PROD_URL}", "export API_KEY=...        # one of the server's AGENT_API_KEYS",
            f"export NODE_RED_URL={NODE_RED_URL}   # only for the Node-RED flows", "```", ""]
    out += [line.replace("## ", "### 5.x ", 1) if line.startswith("## ") else line for line in INTRO.rstrip().split("\n")]
    out += ["", "## 6. Endpoints at a glance", "", "| API | Group | Method | Path | Name |", "| --- | --- | --- | --- | --- |"]
    for f, _, eps in folders:
        api = GROUP_OF.get(f, "Tests")
        out += [f"| {api} | {f} | `{e['method']}` | `{e['path']}` | {e['name']} |" for e in eps]
    out.append("")
    group_desc = {name: desc for name, desc, _ in TAG_GROUPS}
    current = None
    for i, (f, d, eps) in enumerate(folders, start=7):
        group = GROUP_OF.get(f)
        if group and group != current:
            out += [f"## {group}", "", group_desc[group], ""]
            current = group
        out += [f"## {i}. {f}", "", d, ""]
        for j, ep in enumerate(eps, start=1):
            out += md_endpoint(ep, f"{i}.{j}")
    text = "\n".join(out)
    # number the INTRO subsections
    n = [0]
    def num(m):
        n[0] += 1
        return f"### 5.{n[0]} "
    return re.sub(r"^### 5\.x ", num, text, flags=re.M).rstrip() + "\n"


class Dumper(yaml.SafeDumper):
    pass


def _str(dumper, data):
    style = "|" if "\n" in data else None
    return dumper.represent_scalar("tag:yaml.org,2002:str", data, style=style)


Dumper.add_representer(str, _str)
Dumper.ignore_aliases = lambda *_: True


def main():
    (HERE / "openapi.yaml").write_text(
        "# Generated by docs/collection/generate.py: edit that file and run it again.\n"
        + yaml.dump(build_openapi(), Dumper=Dumper, sort_keys=False, allow_unicode=True, width=120))
    (HERE / "agent-server.postman_collection.json").write_text(
        json.dumps(build_postman(), indent=2, ensure_ascii=False) + "\n")
    (HERE / "agent-server.postman_environment.json").write_text(
        json.dumps(build_environment(), indent=2, ensure_ascii=False) + "\n")
    (HERE / "api-reference.md").write_text(build_markdown())
    print("Wrote openapi.yaml, agent-server.postman_collection.json, agent-server.postman_environment.json, api-reference.md")


if __name__ == "__main__":
    main()
