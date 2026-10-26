# AgentCore (ia-java-spring-langchain4j)

Agent server in Java/Spring with LangChain4j. The goal is an API compatible with the OpenAI Assistants API (`/v1`), with tools executed both on the server and by the client, routed to multiple LLM providers. The full plan lives in [`docs/prds/agentcore-master-spec.md`](docs/prds/agentcore-master-spec.md) and is split into features under [`docs/features/`](docs/features/).

> **Status:** early stage. The sync API manages threads and returns JSON errors; `/chat` does not call the LLM yet (it echoes `processing: <prompt>`).

---

## 🚀 Tech Stack

| Layer | Choice | Version |
| --- | --- | --- |
| Language | Java (Gradle toolchain) | 21 |
| Framework | Spring Boot (webmvc) | 4.1.2 |
| LLM | LangChain4j + `langchain4j-open-ai` (via BOM) | 1.21.0 |
| Concurrency | Virtual threads | Java 21 |
| Build | Gradle wrapper | — |

---

## 📋 Prerequisites

- Java 21+
- An API key for an OpenAI-compatible endpoint

No local Gradle install is needed; use `./gradlew`.

---

## ⚙️ Configuration

Create a `.env` file in the project root (it is git-ignored and imported automatically via `spring.config.import`):

```properties
LLM_API_KEY=sk-...
```

| Variable | Default | Purpose |
| --- | --- | --- |
| `LLM_API_KEY` | (required) | key for the LLM endpoint |
| `AGENT_LLM_BASE_URL` | `https://api.openai.com/v1` | base URL of an OpenAI-compatible API |
| `AGENT_LLM_MODEL` | `gpt-5.4-mini` | model name |
| `AGENT_LLM_TEMPERATURE` | `0.3` | sampling temperature |

Environment variables work as well as `.env`. Never commit keys.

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

Tests run without network and without `.env` (`src/test/resources/config/application.properties` supplies a dummy key).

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
├── configuration/     LangChainConfig (ChatModel bean)
├── controller/        Chat, Thread, Tool controllers
├── dto/               request/response DTOs
├── entity/            Message, ToolDefinition, ...
├── errors/            ApiException hierarchy + SyncErrorAdvice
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
