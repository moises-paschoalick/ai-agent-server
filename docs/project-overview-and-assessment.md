# Project overview and assessment — Agent Server

A snapshot of what the repository delivers today, item by item, and an assessment of what is actually useful. Sources: [`README.md`](../README.md), [`docs/features/check-list.md`](features/check-list.md) and the code in `backend/` and `frontend/`.

**Agent Server** is an agent server in Java 21, Spring Boot and LangChain4j, with a web playground, in a monorepo.

---

## 1. What exists

| # | Item | What it does |
| --- | --- | --- |
| 1 | **OpenAI Assistants-compatible `/v1` API** | assistants, threads, messages and runs with polling, `requires_action` and `submit_tool_outputs`. An OpenAI client moves over by changing only the base URL, the key and the `assistant_id` (tested with the official Java SDK in [`examples/java`](../examples/java/)). |
| 2 | **Sync contract `/chat` + `/tools/result`** | a simpler API without polling: returns a `message` or a `tool_call`, and the client answers with the tool result. |
| 3 | **SSE streaming on `/chat`** ([018](features/018-streaming-respostas.md)) | a `delta` for each piece of text, then a final `message`, `tool_call` or `error`. In progress on the `feat/chat-streaming` branch. |
| 4 | **Multiple providers** | OpenAI, OpenRouter, xAI, Anthropic and Gemini, plus any OpenAI-compatible API through configuration alone. The model is chosen as `provider:model` and supports aliases. |
| 5 | **Client tools (dynamic)** | CRUD on `/tools` with a JSON schema. The server asks for the call and the client runs it (Node-RED, n8n, an SDK). |
| 6 | **System tools** | run on the server: `get_current_datetime`, `calculate` (exact decimals), `date_calc` (business days and Brazilian holidays) and `convert_timezone`. Each assistant can choose which ones it uses (opt-in, `AGENT_SYSTEM_TOOLS_MODE`). |
| 7 | **Tool generator** | `POST /tools/generate`: the model writes a tool's schema from a plain-text description. |
| 8 | **Storage** | in memory with files in `data/`, or PostgreSQL (`AGENT_STORE=postgres`), where everything survives a restart. |
| 9 | **Audit trail** | `/audit/events` records every LLM call with latency, tokens, model and outcome, with filters. |
| 10 | **Security** | API keys (`AGENT_API_KEYS`) via Bearer. Errors in the OpenAI format. |
| 11 | **Frontend (playground)** | React, Vite and Tailwind: chat per assistant, assistant and tool editors, history and a thread menu. |
| 12 | **Tests** | unit tests and field-by-field contract tests, an E2E suite with Node-RED and a mock LLM ([`e2e/`](../e2e/)), and a smoke test against real providers. |
| 13 | **Delivery** | Docker Compose (backend, frontend and Postgres) and deployment on Railway. |
| 14 | **Examples** ([`examples/`](../examples/)) | working Java client, Node-RED and n8n flows. The `js/` and `python/` folders only have a README. |
| 15 | **`/ai/joke`** | an easter egg that doubles as an LLM health check. |
| 16 | **Global `/system-prompt` and `/model`** | set the prompt and model for `/chat` without an assistant. Kept in memory only. |
| 17 | **Docs and OpenSpec** | master spec, 18 features, checklist and specs in [`openspec/`](../openspec/). |

---

## 2. What is actually useful

### High value: the core of the project

- **Compatible `/v1` + multiple providers (items 1 and 4).** This is what sets the project apart: code written for the OpenAI Assistants API runs with Claude, Gemini, Grok or any model through OpenRouter, without a rewrite. With OpenAI's announced deprecation of the Assistants API, anyone who still has clients on that API needs somewhere to go. To check: the README and the Java example say the same code "runs on OpenAI" (`AGENT_BASE_URL=https://api.openai.com/v1`), which may no longer hold.
- **Client tools + `/chat` (items 5 and 2).** This is what connects the agent to real systems through Node-RED or n8n, without putting credentials on the server.
- **Postgres + audit trail (items 8 and 9).** Without them it cannot be used in production. Per-call auditing of tokens and latency helps with cost and diagnosis.
- **E2E and smoke test (item 12).** This is what keeps the OpenAI compatibility from breaking.

### Useful, but secondary

- **Streaming (item 3).** Greatly improves the chat experience, but only on `/chat`; `/v1` still has no streaming.
- **System tools (item 6).** `date_calc` with Brazilian holidays and the exact `calculate` fix classic LLM mistakes. The other two are trivial.
- **Frontend (item 11).** A tool for testing and demos, not a product.

### Low value, or candidates for simplification

- **Tool generator (item 7).** A convenience, and the generated JSON always needs review.
- **`/ai/joke` (item 15).** `/health` already covers the use case; it only makes sense as a real LLM test.
- **Global `/system-prompt` and `/model` (item 16).** Legacy once assistants existed; the in-memory state is confusing.
- **`examples/js` and `examples/python` (item 14).** Either they get content or they go.
- **Docs (item 17).** The volume is large and part of the [checklist](features/check-list.md) is out of date: 012 shows as "next", 018 as "proposed", the schedule has future dates for features already delivered, and some merges are marked as pending.

---

## 3. Gaps that matter more than the extras

- Runs as a single instance only (see "Known differences from OpenAI" in the README).
- No RAG (pgvector is on the roadmap).
- The E2E suite does not run in CI yet.
- No streaming and no run steps on `/v1`.
