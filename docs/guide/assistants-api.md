<p align="right"><strong>ENG</strong> | <a href="assistants-api.pt-BR.md">PT</a></p>

# OpenAI-compatible API (`/v1`)

[← Back to the README](../../README.md)

## TL;DR

- **What it is:** the OpenAI Assistants API on your server. Change the base URL, the key and the `assistant_id`, and the client keeps working.
- **Works:** assistants, threads, messages, runs with polling, run steps, files, vector stores and `file_search`.
- **Does not:** streaming on `/v1`, `code_interpreter`, `tool_choice` and `response_format`.

---

Clients of the OpenAI Assistants API can point to this server by changing only the base URL, the key and the `assistant_id`. Assistants, threads, messages, runs (with polling) and run steps are implemented; streaming is not. Extra headers such as `OpenAI-Beta: assistants=v2` are accepted and ignored.

| Method | Path | Description |
| --- | --- | --- |
| `POST` | `/v1/assistants` | create; accepts an OpenAI export as is (new `asst_` id; `code_interpreter` → 400, `retrieval` ignored) |
| `GET` | `/v1/assistants` | list (`limit`, `order`, `after`, `before`) |
| `GET` / `POST` / `DELETE` | `/v1/assistants/{id}` | read, partial update, delete (`assistant.deleted`) |
| `POST` | `/v1/threads` | create, optionally with `messages` and `metadata` |
| `GET` / `POST` / `DELETE` | `/v1/threads/{id}` | read, update `metadata`, delete (`thread.deleted`) |
| `POST` | `/v1/threads/{id}/messages` | `{"role":"user"\|"assistant","content":"..." or text parts,"metadata"?}` |
| `GET` | `/v1/threads/{id}/messages` | list visible messages, newest first (`limit`, `order`, `after`, `before`, `run_id`) |
| `GET` | `/v1/threads/{id}/messages/{msg_id}` | one message |
| `POST` | `/v1/threads/{id}/runs` | start a run: `assistant_id` plus optional `model`, `instructions`, `additional_instructions`, `additional_messages`, `tools`, `parallel_tool_calls`, `temperature`, `top_p`, `metadata` (`stream:true` → 400) |
| `POST` | `/v1/threads/runs` | create a thread (`thread.messages`, `thread.metadata`) and start a run on it |
| `GET` | `/v1/threads/{id}/runs` | list runs, newest first (`limit`, `order`, `after`, `before`) |
| `GET` | `/v1/threads/{id}/runs/{run_id}` | one run (poll this) |
| `POST` | `/v1/threads/{id}/runs/{run_id}/submit_tool_outputs` | `{"tool_outputs":[{"tool_call_id","output"}]}` for every pending call |
| `POST` | `/v1/threads/{id}/runs/{run_id}/cancel` | cancel an active run |
| `GET` | `/v1/threads/{id}/runs/{run_id}/steps` | what the run did: tool calls with arguments and outputs, and the answer (OpenAI run steps, plus model, tokens, latency and the flow execution of each tool) |

## Migrating a client from OpenAI

A client written for the OpenAI Assistants API (an SDK, Node-RED, Postman...) moves over in four steps:

1. **Register the assistant** (send its files first if it uses `file_search`: the vector store ids of OpenAI do not exist here): send its OpenAI export, or the same JSON used to create it, to `POST /v1/assistants`. The server creates it with a new `asst_` id; set `model` to a model of this server (e.g. `openai:gpt-5.4-mini`).
2. **Change the base URL**: `https://api.openai.com/v1` → `https://<your-host>/v1`.
3. **Change the key variable**: send a key from `AGENT_API_KEYS` instead of the OpenAI key (`Authorization: Bearer ...`).
4. **Change the `assistant_id`**: use the id returned in step 1.

Nothing else changes: the same calls, polling and `submit_tool_outputs`. The [E2E flows](../../e2e/README.md) are an example: they were written for the OpenAI Assistants API and run against this server by switching only those variables.

## Known differences from OpenAI

- No streaming on `/v1` runs (`stream: true` → 400); the sync `/chat` streams (see [Streaming](sync-api.md#streaming)).
- Tools are `function`, [`file_search`](#files-vector-stores-and-file_search) and `mcp`, which OpenAI's assistants do not have: it lists tools of an [MCP server](mcp.md#in-the-api) that this server runs; `code_interpreter` → 400 (`retrieval` is ignored). `tool_resources` has only `file_search`.
- `tool_choice`, `max_prompt_tokens`, `max_completion_tokens`, `truncation_strategy` and `response_format` on runs are accepted but have no effect (returned as `auto`/`null`).
- Messages are text only; `attachments` and `annotations` are always empty.
- Single instance. With `AGENT_STORE=memory` (default), threads and runs are lost on restart and assistants and tools are saved to `data/`; with `postgres`, everything survives (see [Storage](configuration.md#storage)).
- Errors follow the OpenAI format, but messages and `code` values are this server's own.

Threads are the same conversations as `/threads` (a thread created on either side works on both). Assistant tools of type `function` follow the same name and schema rules as `/tools`.

```bash
# register an assistant from an OpenAI export (fictitious example)
curl -s -H "Authorization: Bearer $KEY" -X POST http://localhost:8947/v1/assistants \
  -H "Content-Type: application/json" -d '{
  "id": "asst_from_openai", "object": "assistant", "created_at": 1700000000,
  "name": "Orders support", "model": "openai:gpt-5.4-mini",
  "instructions": "Help customers with their orders.",
  "tools": [{"type": "function", "function": {"name": "get_order_status",
    "parameters": {"type": "object", "properties": {"order_id": {"type": "string"}}, "required": ["order_id"]}}}]
}'
# thread with a first message, then the latest messages
TID=$(curl -s -H "Authorization: Bearer $KEY" -X POST http://localhost:8947/v1/threads \
  -H "Content-Type: application/json" -d '{"messages":[{"role":"user","content":"Hi!"}]}' \
  | sed 's/.*"id":"\([^"]*\)".*/\1/')
curl -s -H "Authorization: Bearer $KEY" "http://localhost:8947/v1/threads/$TID/messages?limit=2"
```

## Files, vector stores and file_search

An assistant can search your documents before answering. The vector stores of `/v1` are the knowledge bases of the panel, with the same ids. They need `AGENT_STORE=postgres` with `pgvector` and a provider with embeddings; otherwise these routes answer 400 `knowledge_unavailable`.

| Method | Path | Description |
| --- | --- | --- |
| `POST` / `GET` | `/v1/files` | send a file (multipart: `file`, `purpose=assistants`), list them |
| `GET` / `DELETE` | `/v1/files/{id}` | read, delete (also from every vector store) |
| `GET` | `/v1/files/{id}/content` | download |
| `POST` / `GET` | `/v1/vector_stores` | create (`name`, `file_ids`, `chunking_strategy`, `metadata`), list |
| `GET` / `POST` / `DELETE` | `/v1/vector_stores/{id}` | read, update `name` and `metadata`, delete (the files stay) |
| `POST` / `GET` | `/v1/vector_stores/{id}/files` | attach a file (`file_id`), list them (`filter` by status) |
| `GET` / `DELETE` | `/v1/vector_stores/{id}/files/{file_id}` | status and `last_error`; detach |
| `POST` / `GET` | `/v1/vector_stores/{id}/file_batches`, `.../{batch_id}`, `.../{batch_id}/files` | attach up to 100 files at once, poll the batch, list its files |
| `POST` | `/v1/vector_stores/{id}/search` | the chunks closest to a `query` |

Files are PDF, TXT or Markdown (UTF-8), up to 20 MB, 500 pages and 1,000,000 characters. Scanned pages are left out. Files are split into chunks of 600 tokens with 100 repeated, unless `chunking_strategy` says otherwise.

To let an assistant search, add the `file_search` tool and link up to 10 vector stores with the same embedding model. The model gets a tool named `search_knowledge` and decides when to use it, in `/v1`, `/chat` and the channels. `max_num_results` (default 5, up to 50) and `ranking_options.score_threshold` limit what it reads.

```bash
AUTH="Authorization: Bearer $KEY"; V1=http://localhost:8947/v1
printf 'Exchanges: up to 30 days after the purchase, with the receipt.' > policies.txt
FILE=$(curl -s -H "$AUTH" $V1/files -F purpose=assistants -F file=@policies.txt | jq -r .id)
STORE=$(curl -s -H "$AUTH" -H "Content-Type: application/json" $V1/vector_stores \
  -d "{\"name\":\"Policies\",\"file_ids\":[\"$FILE\"]}" | jq -r .id)
until [ "$(curl -s -H "$AUTH" $V1/vector_stores/$STORE | jq -r .status)" = completed ]; do sleep 1; done
curl -s -H "$AUTH" -H "Content-Type: application/json" $V1/vector_stores/$STORE/search -d '{"query":"how long to exchange?"}'
curl -s -H "$AUTH" -H "Content-Type: application/json" $V1/assistants -d "{
  \"model\": \"openai:gpt-5.4-mini\", \"name\": \"Store\", \"tools\": [{\"type\": \"file_search\"}],
  \"tool_resources\": {\"file_search\": {\"vector_store_ids\": [\"$STORE\"]}}}"
```

[`docs/examples/file_search.py`](../examples/file_search.py) does the same with the official Python SDK, and has a conversation.

Not supported: `annotations` (the answer has no citations), vector stores or `attachments` on threads and messages (400 on the thread, ignored on the message), `filters` and `attributes`, `expires_after` (ignored), and cancelling a batch.

## Runs

A run executes an assistant on a thread in the background. `POST /runs` answers at once with `status: "queued"`; the client polls `GET /runs/{run_id}` until the status changes:

| Status | Meaning | Client does |
| --- | --- | --- |
| `queued`, `in_progress` | waiting or calling the model | keep polling |
| `requires_action` | the model asked for client tools; `required_action.submit_tool_outputs.tool_calls` lists all of them (`function.arguments` is a JSON string) | run the tools, `POST .../submit_tool_outputs`, keep polling |
| `cancelling` | cancel requested while the model was answering; the model stops writing, and the text so far stays as an `incomplete` message | keep polling |
| `completed` | done; the answer is the newest message of the thread (with `run_id` and `assistant_id`) | `GET .../messages?limit=1` |
| `incomplete` | `incomplete_details.reason` says why: `max_tool_rounds` (`AGENT_MAX_TOOL_ROUNDS`) or `max_completion_tokens` (the answer reached `AGENT_LLM_MAX_TOKENS`) | |
| `failed` | the model call failed (`last_error.code`, e.g. `rate_limit_exceeded`) | |
| `cancelled`, `expired` | cancelled, or left in `requires_action` longer than `AGENT_RUN_EXPIRES` (default `600s`); pending calls get `Tool call cancelled.` / `Tool call expired.` | |

The run uses its own `model`, `instructions`, `tools`, `temperature` and `top_p` when given, otherwise the assistant's; `additional_instructions` are appended after a blank line. Only the run's (or assistant's) tools and the system tools reach the model, never the global `/tools` catalog. `usage` sums every model call of the run and is filled once the run ends. `tool_choice` is accepted and returned but not applied.

**Parallel tool calls.** With `parallel_tool_calls` on, the model may ask for several tools in one answer (for example two flows), which saves a model call per tool; off, it asks for one tool per answer. A run uses its own `parallel_tool_calls`, otherwise the assistant's, otherwise `true`. The assistant's `parallel_tool_calls` (on by default; not in the OpenAI assistant object, which has it only on runs) is also used by `/chat` and the channels. Tools asked together still run one after the other on the server, in the order asked; client tools all go to `requires_action`. Turn it off for models that get the arguments wrong when asking for several tools. Gemini has no such control.

A thread has at most one active run: creating another run, adding a message (`/v1` or `/chat`, `/tools/result`) while one is active answers 400 until the run ends or is cancelled. With `AGENT_STORE=memory`, runs are lost on restart (the client gets 404); with `postgres`, they survive it (see [Storage](configuration.md#storage)).

```bash
AID=asst_...   # from POST /v1/assistants above
H=(-H "Authorization: Bearer $KEY" -H "Content-Type: application/json")
TID=$(curl -s "${H[@]}" -X POST http://localhost:8947/v1/threads \
  -d '{"messages":[{"role":"user","content":"What is the status of order A-1001?"}]}' | jq -r .id)
RID=$(curl -s "${H[@]}" -X POST http://localhost:8947/v1/threads/$TID/runs \
  -d "{\"assistant_id\":\"$AID\"}" | jq -r .id)
# poll until requires_action
curl -s "${H[@]}" http://localhost:8947/v1/threads/$TID/runs/$RID | jq '.status, .required_action'
# -> "requires_action", {"type":"submit_tool_outputs","submit_tool_outputs":{"tool_calls":[{"id":"call_...",
#    "type":"function","function":{"name":"get_order_status","arguments":"{\"order_id\":\"A-1001\"}"}}]}}
CALL=$(curl -s "${H[@]}" http://localhost:8947/v1/threads/$TID/runs/$RID | jq -r '.required_action.submit_tool_outputs.tool_calls[0].id')
curl -s "${H[@]}" -X POST http://localhost:8947/v1/threads/$TID/runs/$RID/submit_tool_outputs \
  -d "{\"tool_outputs\":[{\"tool_call_id\":\"$CALL\",\"output\":\"shipped\"}]}" | jq .status
# poll until completed, then read the answer
curl -s "${H[@]}" http://localhost:8947/v1/threads/$TID/runs/$RID | jq '.status, .usage'
curl -s "${H[@]}" "http://localhost:8947/v1/threads/$TID/messages?limit=1" | jq -r '.data[0].content[0].text.value'
# cancel instead: POST /v1/threads/$TID/runs/$RID/cancel
```
