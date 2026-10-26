# AgentCore (ia-java-spring-langchain4j)

Agent server in Java/Spring with LangChain4j. The goal is an API compatible with the OpenAI Assistants API (`/v1`), with tools executed both on the server and by the client, routed to multiple LLM providers. The full plan lives in [`docs/prds/agentcore-master-spec.md`](docs/prds/agentcore-master-spec.md) and is split into features under [`docs/features/`](docs/features/).

> **Status:** early stage. The sync API manages threads and returns JSON errors; `/chat` answers with the LLM and runs server-side tools; client tools in `/chat` are not supported yet (feature 005).

---

## 🚀 Tech Stack

| Layer | Choice | Version |
| --- | --- | --- |
| Language | Java (Gradle toolchain) | 21 |
| Framework | Spring Boot (webmvc) | 4.1.2 |
| LLM | LangChain4j (via BOM): `open-ai`, `anthropic`, `google-ai-gemini` | 1.21.0 |
| Concurrency | Virtual threads | Java 21 |
| Build | Gradle wrapper | — |

---

## 📋 Prerequisites

- Java 21+
- An API key for at least one LLM provider (OpenAI by default)

No local Gradle install is needed; use `./gradlew`.

---

## ⚙️ Configuration

Copy the template and fill in at least one key (`.env` is git-ignored and imported automatically via `spring.config.import`):

```bash
cp .env.example .env
```

```properties
OPENAI_API_KEY=sk-...
# optional, enable more providers:
OPENROUTER_API_KEY=sk-or-...
```

[`.env.example`](.env.example) lists every supported variable.

### Providers

A provider is active when its key is set; without a key it stays declared but inactive. The default provider must be active or the application does not start.

| Provider id | Type | Key variable | Base URL | Live-verified |
| --- | --- | --- | --- | --- |
| `openai` | `openai-compatible` | `OPENAI_API_KEY` (or `LLM_API_KEY`) | `AGENT_LLM_BASE_URL`, default `https://api.openai.com/v1` | yes |
| `openrouter` | `openai-compatible` | `OPENROUTER_API_KEY` | `https://openrouter.ai/api/v1` | see smoke test |
| `xai` (Grok) | `openai-compatible` | `XAI_API_KEY` | `https://api.x.ai/v1` | see smoke test |
| `anthropic` | `anthropic` | `ANTHROPIC_API_KEY` | provider default | not yet |
| `gemini` | `gemini` | `GEMINI_API_KEY` | provider default | not yet |

Any other OpenAI-compatible API needs only configuration, e.g.:

```properties
agent.llm.providers.groq.type=openai-compatible
agent.llm.providers.groq.base-url=https://api.groq.com/openai/v1
agent.llm.providers.groq.api-key=${GROQ_API_KEY:}
```

### Choosing a model

Wherever a `model` is accepted, it is resolved in this order:

1. empty → `agent.llm.default`
2. an alias name → the alias target
3. `provider:model` when the prefix is a declared provider (split at the first `:`, so `openrouter:meta-llama/llama-3.3-70b-instruct:free` works)
4. anything else → the default provider with the whole value as model name

Aliases:

```properties
agent.llm.aliases.fast.model=openrouter:meta-llama/llama-3.3-70b-instruct:free
agent.llm.aliases.fast.temperature=0.2
```

### General settings

| Variable | Default | Purpose |
| --- | --- | --- |
| `AGENT_LLM_DEFAULT` | `openai:${AGENT_LLM_MODEL:gpt-5.4-mini}` | default model (`provider:model`) |
| `AGENT_LLM_TEMPERATURE` | `0.3` | default temperature (call > alias > this) |
| `AGENT_LLM_TIMEOUT` | `60s` | timeout per LLM call (overridable per provider) |
| `AGENT_LLM_MAX_RETRIES` | `2` | client retries (overridable per provider) |
| `AGENT_DATA_DIR` | `./data` | directory of `tools.json` (git-ignored) |
| `AGENT_TIMEZONE` | `America/Sao_Paulo` | time zone of the `get_current_datetime` system tool |
| `AGENT_MAX_TOOL_ROUNDS` | `10` | server-side tool rounds per user message before stopping |
| `AGENT_CHAT_SYSTEM_PROMPT` | (empty) | system prompt sent by `/chat` |

`LLM_API_KEY`, `AGENT_LLM_MODEL` and `AGENT_LLM_BASE_URL` from older setups still work. Environment variables work as well as `.env`. Never commit keys.

---

## ▶️ Running

```bash
./gradlew bootRun
```

The server listens on `http://localhost:8080`.

## 🧪 Tests

```bash
./gradlew test
```

Tests run without network and without `.env`: `src/test/resources/config/application.properties` routes every call to a stub provider.

---

## 🔌 Endpoints

| Method | Path | Description |
| --- | --- | --- |
| `POST` | `/threads` | create a conversation → `{"conversation_id":"thread_..."}` |
| `GET` | `/threads` | list conversation ids |
| `GET` | `/threads/{id}/history` | messages of a conversation (404 if unknown) |
| `DELETE` | `/threads/{id}` | delete → `{"message":"Thread deleted"}` (404 if unknown) |
| `POST` | `/chat` | `{"conversationId","prompt"}` → `{"text"}` answered by the default model with the tool catalog; 404 if the conversation does not exist; 429/502/504 on LLM errors |
| `GET` | `/tools` | every tool the model can call, each with `kind` `dynamic` or `system` |
| `GET` | `/tools/{name}` | one tool (404 if unknown) |
| `POST` | `/tools` | create a dynamic tool → 201 |
| `PUT` | `/tools/{name}` | replace a dynamic tool (name cannot change) |
| `DELETE` | `/tools/{name}` | delete a dynamic tool → `{"message":"Tool deleted"}` |

```bash
ID=$(curl -s -X POST http://localhost:8080/threads | sed 's/.*"conversation_id":"\([^"]*\)".*/\1/')
curl -s -X POST http://localhost:8080/chat \
  -H "Content-Type: application/json" \
  -d "{\"conversationId\":\"$ID\",\"prompt\":\"hello\"}"
curl -s http://localhost:8080/threads/$ID/history
```

### How `/chat` works

1. A pending client tool call from the previous turn is closed with `Tool call not executed.`
2. The user message is stored and the history + every catalog tool go to the default model.
3. System tools (e.g. `get_current_datetime`) run on the server and the model is called again, up to `AGENT_MAX_TOOL_ROUNDS` rounds.
4. The text answer is returned. If the model asks for a client tool, `/chat` answers with a notice naming it (the `tool_call` cycle arrives with feature 005).

`/threads/{id}/history` lists only user messages and text answers; tool calls stay internal.

### Tools

Dynamic tools are executed by the client; system tools (today `get_current_datetime`) run on the server and cannot be changed or removed (409). `parameters` is a JSON Schema object and is stored exactly as sent; `enum`, nested objects, arrays and nullable types (`["string","null"]`) are supported.

```bash
curl -s -X POST http://localhost:8080/tools -H "Content-Type: application/json" -d '{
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
curl -s http://localhost:8080/tools/get_invoice
curl -s -X DELETE http://localhost:8080/tools/get_invoice
```

Names: 1–64 letters, digits, `_` or `-`, unique across dynamic and system tools (409 otherwise).

The catalog is saved in `data/tools.json` (atomic writes). On the first start it is created from a fictitious seed (`get_weather`, `get_order_status`, `list_orders`). To start over, stop the app and delete `data/tools.json`. An unreadable file is kept as `tools.json.invalid-<epoch>` on the next write.

### Errors

Every error is JSON, never HTML:

```json
{"error":{"message":"No thread found with id 'thread_x'.","code":"not_found"}}
```

| Status | `code` |
| --- | --- |
| 400 | `invalid_request` |
| 404 | `not_found` |
| 405 | `method_not_allowed` |
| 409 | `conflict` |
| 429 | `rate_limit_exceeded` |
| 500 | `server_error` |
| 502 | `server_error` |
| 504 | `timeout` |

---

## 📁 Project Structure

```
src/main/java/com/agentcore/
├── LangchainApplication.java
├── common/            Ids (prefix + 24 alphanumerics)
├── configuration/     AgentLlmProperties (agent.llm.*), Clock bean
├── controller/        Chat, Thread controllers
├── dto/               request/response DTOs
├── errors/            ApiException hierarchy + SyncErrorAdvice
├── llm/               ModelRouter, ProviderRegistry, LlmGateway
│   └── provider/      OpenAI-compatible, Anthropic and Gemini adapters (only place with vendor classes)
├── engine/            AgentRunner (agent loop), RunOutcome, MessageMapper, LlmFailures
├── memory/            ConversationStore, StoredMessage (own history model)
├── services/          ChatService, JokeDictionary
└── tools/             tool catalog: CRUD, schema validation/conversion, persistence, system tools
```

Conversations are kept in memory and are lost on restart.

---

## 🗺️ Roadmap

Planned in OpenSpec changes, in order: foundation fixes → multi-provider LLM (OpenAI, Anthropic, Gemini, Grok, OpenRouter) → full tool schema and CRUD → agent engine → sync contract → `/v1` security → `/v1` assistants, threads, messages → `/v1` runs → contract tests, E2E and container. See [`docs/features/`](docs/features/).

---

## 📚 References

- [LangChain4j docs](https://docs.langchain4j.dev)
- [Spring Boot docs](https://docs.spring.io/spring-boot/)
