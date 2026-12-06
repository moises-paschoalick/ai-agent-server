# API reference: OpenAPI and Postman

Reference of every Agent Server route, with descriptions, request bodies and response examples, in several
formats generated from one source:

| File | What it is | Use it in |
| --- | --- | --- |
| [`openapi.yaml`](openapi.yaml) | OpenAPI 3.0, grouped by resource, with schemas, examples and errors | Theneo, Swagger UI, Redoc, code generators |
| [`agent-server.postman_collection.json`](agent-server.postman_collection.json) | Postman collection v2.1, ordered as a runnable flow | Postman (Collection Runner), Theneo |
| [`agent-server.postman_environment.json`](agent-server.postman_environment.json) | environment template: `baseUrl`, `apiKey` (empty), `nodeRedUrl` | Postman |
| [`api-reference.md`](api-reference.md) | everything in one Markdown file: these instructions plus every endpoint with body, `curl` and responses | reading, docs sites |
| [`generate.py`](generate.py) | the source: edit it and run it to regenerate the four files | |

```bash
python3 docs/collection/generate.py   # needs PyYAML
```

All the examples are synthetic. No real key, conversation or assistant appears in these files, and none
should be added: the API key is always `{{apiKey}}` / `Authorization: Bearer <key>`.

## Postman

1. **Import** the collection and the environment (File → Import, drop both JSON files).
2. Select the **Agent Server** environment and set `apiKey` in **Current value** only. Postman does not
   sync current values, so the key stays on your machine. Change `baseUrl` to `http://localhost:8080`
   for a local server.
3. Send the requests in order, or run the whole collection with the **Collection Runner**:
   - the create requests save `conversation_id`, `thread_id`, `assistant_id`, `run_id`, `message_id`,
     `tool_call_id` and `tool_name` to collection variables, so later requests use them;
   - **Get run (poll)** and **Submit tool outputs** wait until the run leaves `queued`/`in_progress`;
   - **Cleanup** deletes the `/v1` thread, the assistant and the tool the run created.

The **Channels** folder needs a real Telegram bot (`bot_token` variable) and an existing assistant: uncheck it
in the runner.

> ⚠️ **Set global model** and **Set system prompt** change the server for every client. Uncheck them in
> the runner when `baseUrl` points at production.

The **Node-RED E2E flows (local)** folder triggers the flows of the end-to-end stack
(`docker compose -f docker-compose.e2e.yml up`, see [`e2e/README.md`](../../e2e/README.md)) at
`{{nodeRedUrl}}`.

## Theneo

Import **`openapi.yaml`** (recommended; the Postman collection also works):

1. In Theneo, create a project → **Import API** → upload `openapi.yaml` (or point it at the raw file URL on
   GitHub, so later imports pick up changes).
2. Theneo builds one section per tag (Health, Chat, Settings, Tools, Assistants, Threads, Messages, Runs,
   Audit), with the descriptions, schemas and the examples of each response code.
3. **Try it**: the console offers the two `servers` of the spec (production and `localhost:8080`) and
   asks for the bearer token (`bearerAuth`). Readers paste their own key there; never save a key in
   the project settings of a public doc.
4. After changing a route, run `generate.py` and re-import (or sync) the file in Theneo.

**CORS:** the API does not send `Access-Control-Allow-Origin`. If Theneo's console calls the API
straight from the reader's browser, the browser blocks the call. The fix belongs in the backend
(a CORS policy in `SecurityConfig` for the docs origin) or in Theneo's request proxy, if your plan has
one. Postman and `curl` are not affected.

## What is covered

40 operations: health and the LLM check (`/ai/joke`), the sync API (`/threads`, `/chat` with streaming,
`/tools/result`), settings (`/model`, `/models`, `/system-prompt`), the tools catalog (`/tools`,
`/tools/generate`), the OpenAI-compatible `/v1` (assistants, threads, messages, runs,
`submit_tool_outputs`, cancel) and `/audit/events`.

Not included: endpoints of other services (an agent on port 8000, n8n webhooks) and the
`/poc/*` routes, which are not part of the public API.
