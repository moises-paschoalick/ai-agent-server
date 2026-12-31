<p align="right"><strong>ENG</strong> | <a href="development.pt-BR.md">PT</a></p>

# Development

[← Back to the README](../../README.md)

## TL;DR

- **Stack:** Java 21, Spring Boot and LangChain4j in `backend/`; React, Vite and TypeScript in `frontend/`.
- **Tests:** `./gradlew test` in the backend and `npm run typecheck && npm test && npm run build` in the frontend, with no provider key.
- **Real providers:** the smoke test and the knowledge test are manual and cost a few tokens.

## Tech Stack

| Layer | Choice | Version |
| --- | --- | --- |
| Language | Java (Gradle toolchain) | 21 |
| Framework | Spring Boot (webmvc) | 4.2.1 |
| LLM | LangChain4j (via BOM): `open-ai`, `anthropic`, `google-ai-gemini` | 1.25.0 |
| Concurrency | Virtual threads | Java 21 |
| Build | Gradle wrapper | — |
| Frontend | React, Vite, TypeScript, Tailwind CSS (Vitest for tests; nginx in the container) | 19, 8, 7, 4 |

## Tests

```bash
cd backend && ./gradlew test
cd frontend && npm run typecheck && npm test && npm run build
```

Backend tests run without network and without depending on `.env`: `backend/src/test/resources/config/application.properties` routes every call to a stub provider, keeps the real providers inactive and sets a test API key that the test `MockMvc` sends by default. Frontend tests (Vitest) cover the API client and the response mappers. GitHub Actions runs both on every push and pull request ([`ci.yml`](../../.github/workflows/ci.yml)) and checks that the frontend build never contains the API key.

- **Storage contract tests**: the same suites (`ConversationStoreContract`, `RunStoreContract`, `AssistantRepositoryContract`, `ToolRepositoryContract`, `AuditLogContract`) run against the memory/file and the PostgreSQL implementations. The PostgreSQL side starts `pgvector/pgvector:pg17` with Testcontainers and is skipped when Docker is not available; `PostgresRestartTest` starts the application twice over the same database to check what survives a redeploy.
- **Contract tests** (`ContractTest`): every `/v1` object, and each run status, is compared field by field with the fixtures in [`backend/src/test/resources/contract/`](../../backend/src/test/resources/contract/). The comparison checks the field set, the types, `null` only where allowed, id prefixes and length, and `function.arguments` as a JSON string.
- **End to end with Node-RED**: real OpenAI-style client flows against the server, with a mock LLM (no key needed). See [`e2e/README.md`](../../e2e/README.md).

```bash
docker compose -f docker-compose.e2e.yml up --build --exit-code-from e2e-runner
docker compose -f docker-compose.e2e.yml down -v
```

### Smoke test with real providers

[`e2e/smoke-providers.sh`](../../e2e/smoke-providers.sh) checks that the same assistant completes the client tool cycle on several providers, changing only the run's `model`. It registers the fictitious orders assistant, then for each model: thread → run → `requires_action` with `get_order_status` → `submit_tool_outputs` → `completed`. It uses real keys (and costs a few tokens), so it is manual and not part of `./gradlew test`.

```bash
# server running with the provider keys in .env (e.g. docker compose up --build)
API_KEY=<a key from AGENT_API_KEYS> e2e/smoke-providers.sh \
  openai:gpt-5.4-mini anthropic:claude-sonnet-4-5 gemini:gemini-2.5-flash
# PASS openai:gpt-5.4-mini: get_order_status {"order_id":"A-1001"} -> Order A-1001 is **shipped**. (466 tokens)
# FAIL anthropic:claude-sonnet-4-5: run not created: {"message":"Provider 'anthropic' is not configured.", ...}
```

`BASE_URL` defaults to `http://localhost:8947/v1`. The script needs `curl` and `jq` and exits with `1` if any model fails.

[`tools/knowledge-recall/recall.py`](../../tools/knowledge-recall/recall.py) measures the search of the [knowledge bases](knowledge-bases.md): how often the expected passage is among the first 5 chunks, over a fixed set of made-up documents. It calls the real embedding provider (less than one cent), so it is manual too. Run it before and after changing the splitting or the search:

```bash
BASE_URL=http://localhost:8947 API_KEY=<a key from AGENT_API_KEYS> python3 tools/knowledge-recall/recall.py
```

## Project Structure

```
backend/src/main/java/ai/agent/
├── AgentServerApplication.java
├── api/v1/           /v1 controllers (assistants, threads, messages, runs) and DTOs
├── assistants/        Assistant model and rules; AssistantRepository (file implementation: data/assistants.json)
├── audit/             audit trail: AuditLog (memory), decorators of the stores, GET /audit/events, retention job
├── channels/          Telegram, WhatsApp and web chat: ChannelTransport, ChannelProcessor (one worker per contact), WebChatService, telegram/ and whatsapp/ clients
├── common/            Ids, pagination (ListQuery/Page), metadata rules, AtomicJsonFile
├── configuration/     AgentLlmProperties (agent.llm.*), Clock bean, run executor and scheduling
├── controller/        chat, threads, models, playground and API runs controllers
├── costs/             price of each call, GET /usage/costs
├── dto/               request/response DTOs
├── errors/            ApiException hierarchy + ApiErrorAdvice (format chosen by path)
├── flows/             tool flows: graph, nodes (HTTP, Postgres, Switch, Set), connections, executions
├── knowledge/         knowledge bases: document reading, chunks, embeddings, search_knowledge
├── llm/               ModelRouter, ProviderRegistry, LlmGateway
│   └── provider/      OpenAI-compatible, Anthropic and Gemini adapters (only place with vendor classes)
├── engine/            AgentRunner (agent loop), RunOutcome, MessageMapper, LlmFailures
├── mcp/               MCP servers: connection, accepted tools, calls
├── media/             images, audio and PDF of the messages
├── memory/            ConversationStore (in-memory implementation), StoredMessage (own history model)
├── persistence/       StoreConfiguration (AGENT_STORE), PostgreSQL stores, Flyway, file import, run recovery
├── runs/              Run state machine: RunService, RunWorker (virtual threads), ThreadLocks, RunExpirationJob
├── security/          API keys, playground login, secret encryption, trusted proxies
├── services/          ChatService, JokeDictionary
└── tools/             tool catalog: CRUD, schema validation/conversion, persistence, system tools
```

With `AGENT_STORE=memory`, conversations (threads) and runs are kept in memory and are lost on restart, and tools and assistants are saved under `data/`; with `postgres`, all of it is in the database.

Outside `backend/src/`: `backend/Dockerfile`, `Dockerfile` and `docker/single/` (single image: backend + frontend behind nginx), `docker-compose.yml` (backend + frontend), `docker-compose.integration.yml` (shared network for Node-RED and other projects), `docker-compose.e2e.yml` and `e2e/` (Node-RED E2E with a mock LLM), `.github/workflows/ci.yml`, `backend/src/test/resources/contract/` (contract fixtures), and [`examples/`](../../examples/) (client examples: n8n flows, Node-RED, Python, JavaScript, Java).

```
frontend/
├── App.tsx, components/   playground UI (sidebar: model, prompt, tools, threads; chat with tool calls)
├── services/api.ts        client of the sync API, always through /api on the same origin
├── services/flow.ts       channel and message → nodes and edges of the flow (tested with Vitest)
├── services/mappers.ts    backend responses → UI types (tested with Vitest)
├── vite.config.ts         dev server and its /api proxy with the API key
├── nginx.conf.template    container: static files + /api proxy (+ optional login page)
└── Dockerfile
```

## Roadmap

Delivered in OpenSpec changes, in order: foundation fixes → multi-provider LLM (OpenAI, Anthropic, Gemini, Grok, OpenRouter) → full tool schema and CRUD → agent engine → sync contract → `/v1` security → `/v1` assistants, threads, messages → `/v1` runs → contract tests, E2E and container. See [`docs/features/check-list.md`](../features/check-list.md).

The playground (frontend) joined the repository in feature 011, which also made it a monorepo.

Since then: assistants in the frontend, chat per assistant, system tools, the tool generator, PostgreSQL storage with an audit trail (017), streaming of `/chat` answers (018), Telegram channels (019), audio and images in the channels (020), audio and PDF in the chat (021) and the choice of the thread of each contact (022). Knowledge bases with pgvector and `file_search` (030), WhatsApp and web chat channels and MCP servers came later. Next: hybrid search in the knowledge bases, OpenTelemetry, streaming on `/v1` runs, and running the E2E suite in CI.
