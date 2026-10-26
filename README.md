# AgentCore (ia-java-spring-langchain4j)

Agent server in Java/Spring with LangChain4j. The goal is an API compatible with the OpenAI Assistants API (`/v1`), with tools executed both on the server and by the client, routed to multiple LLM providers. The full plan lives in [`docs/prds/agentcore-master-spec.md`](docs/prds/agentcore-master-spec.md) and is split into features under [`docs/features/`](docs/features/).

> **Status:** early stage. The sync API manages threads and returns JSON errors; `/chat` does not call the LLM yet (it echoes `processing: <prompt>`).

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
| `POST` | `/chat` | `{"conversationId","prompt"}`; 404 if the conversation does not exist |
| `GET` | `/tools` | tool catalog loaded from `tools.json` |

```bash
ID=$(curl -s -X POST http://localhost:8080/threads | sed 's/.*"conversation_id":"\([^"]*\)".*/\1/')
curl -s -X POST http://localhost:8080/chat \
  -H "Content-Type: application/json" \
  -d "{\"conversationId\":\"$ID\",\"prompt\":\"hello\"}"
curl -s http://localhost:8080/threads/$ID/history
```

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
├── agent/tool/        ToolConverter (tool definition -> LangChain4j spec)
├── common/            Ids (prefix + 24 alphanumerics)
├── configuration/     AgentLlmProperties (agent.llm.*)
├── controller/        Chat, Thread, Tool controllers
├── dto/               request/response DTOs
├── entity/            Message, ToolDefinition, ...
├── errors/            ApiException hierarchy + SyncErrorAdvice
├── llm/               ModelRouter, ProviderRegistry, LlmGateway
│   └── provider/      OpenAI-compatible, Anthropic and Gemini adapters (only place with vendor classes)
├── repository/        ToolRepository
└── services/          ChatService, MemoryService, ToolRegistryService
```

Conversations are kept in memory and are lost on restart.

---

## 🗺️ Roadmap

Planned in OpenSpec changes, in order: foundation fixes → multi-provider LLM (OpenAI, Anthropic, Gemini, Grok, OpenRouter) → full tool schema and CRUD → agent engine → sync contract → `/v1` security → `/v1` assistants, threads, messages → `/v1` runs → contract tests, E2E and container. See [`docs/features/`](docs/features/).

---

## 📚 References

- [LangChain4j docs](https://docs.langchain4j.dev)
- [Spring Boot docs](https://docs.spring.io/spring-boot/)
