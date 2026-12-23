<p align="right"><strong>ENG</strong> | <a href="configuration.pt-BR.md">PT</a></p>

# Configuration

[← Back to the README](../../README.md)

## Prerequisites

- Java 21+
- An API key for at least one LLM provider (OpenAI by default)
- Node.js 22 (frontend)
- Docker with Compose v2 (optional: container run and E2E tests)

No local Gradle install is needed; use `./gradlew` inside `backend/`.

> **Moving from the single-project layout:** the Java project now lives in `backend/`. In IntelliJ, open the repository root and link `backend/` as the Gradle project (or open `backend/` directly). Run the server from `backend/`; its default data directory becomes `backend/data/` (move your old `data/` there or set `AGENT_DATA_DIR`).

## The `.env` file

Copy the template and fill in the key of one provider: that is all a local run needs. One `.env` at the repository root serves everything: the backend imports it (from `backend/` it reads `../.env`, then a local `.env` if there is one), the frontend's dev server reads it, and `docker compose` uses it. It is git-ignored.

```bash
cp .env.example .env
```

```properties
OPENAI_API_KEY=sk-...
# optional, enable more providers:
OPENROUTER_API_KEY=sk-or-...
# optional, keys of your own programs (see Authentication)
AGENT_API_KEYS=<at least 24 random characters>
```

[`.env.example`](../../.env.example) lists every supported variable.

### Providers

A provider is active when its key is set; without a key it stays declared but inactive. With no key at all the server still starts: calls to a model answer 400 saying what to set, and the playground opens its settings.

**Keys from the playground:** the menu in the top-left corner, **Settings → LLM providers**, takes the key of OpenAI, Anthropic and OpenRouter (the API, `GET /providers` and `PUT`/`DELETE /providers/{id}/key`, takes any declared provider). The key is encrypted with the secrets key (AES-GCM, like the bot tokens), kept in `provider-keys.json` in the data directory or in the `provider_keys` table with `AGENT_STORE=postgres`, and takes effect without a restart. It is never answered whole: only its first 7 and last 4 characters. A key set by an environment variable wins and is shown read only. Without `AGENT_LLM_DEFAULT`, the default model follows the keys: the recommended model of the first provider with one. Whoever can open the playground can change these keys: set `FRONTEND_USER` and `FRONTEND_PASSWORD` before exposing it.

| Provider id | Type | Key variable | Base URL | Live-verified |
| --- | --- | --- | --- | --- |
| `openai` | `openai-compatible` | `OPENAI_API_KEY` (or `LLM_API_KEY`) | `AGENT_LLM_BASE_URL`, default `https://api.openai.com/v1` | yes |
| `openrouter` | `openai-compatible` | `OPENROUTER_API_KEY` | `https://openrouter.ai/api/v1` | see [smoke test](development.md#smoke-test-with-real-providers) |
| `xai` (Grok) | `openai-compatible` | `XAI_API_KEY` | `https://api.x.ai/v1` | see [smoke test](development.md#smoke-test-with-real-providers) |
| `anthropic` | `anthropic` | `ANTHROPIC_API_KEY` | provider default | not yet ([smoke test](development.md#smoke-test-with-real-providers)) |
| `gemini` | `gemini` | `GEMINI_API_KEY` | provider default | not yet ([smoke test](development.md#smoke-test-with-real-providers)) |

Any other OpenAI-compatible API needs only configuration, e.g.:

```properties
agent.llm.providers.groq.type=openai-compatible
agent.llm.providers.groq.base-url=https://api.groq.com/openai/v1
agent.llm.providers.groq.api-key=${GROQ_API_KEY:}
```

Azure OpenAI, AWS Bedrock and models on your own servers: see [compatible providers](providers.md).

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

### Recommended models

The key of one provider is enough: the server picks the models.

| Provider | Writes assistants and tools | Default chat model |
| --- | --- | --- |
| OpenAI | `gpt-6.2-sol` | `gpt-5.4-mini` |
| Anthropic | `claude-sonnet-5-5` | `claude-haiku-5-5` |
| Gemini | `gemini-4-hydrogen` | `gemini-3.8-flash` |
| OpenRouter | `anthropic/claude-sonnet-5.5` | `anthropic/claude-haiku-5.5` |
| xAI | `grok-4.7` | `grok-4.7` |

With several keys, the first in this order is the default provider. `AGENT_LLM_DEFAULT` changes the default model, and the generation uses the recommended model of its provider. With another `AGENT_LLM_BASE_URL` (Ollama, a proxy), the generation uses the global model of `/model`. `POST /assistants/generate` and `POST /tools/generate` also take a `model`.

### General settings

| Variable | Default | Purpose |
| --- | --- | --- |
| `AGENT_LLM_DEFAULT` | the [recommended](#recommended-models) chat model of the first provider with a key | default model (`provider:model`) |
| `AGENT_LLM_TEMPERATURE` | `0.3` | default temperature (call > alias > this) |
| `AGENT_LLM_TIMEOUT` | `60s` | timeout per LLM call (overridable per provider); in a conversation, the longest wait for the next piece of the answer |
| `AGENT_LLM_MAX_RETRIES` | `2` | client retries (overridable per provider) |
| `AGENT_LLM_MAX_TOKENS` | `4096` | most tokens in each answer of a conversation (playground, `/v1` and channels), for every provider, Anthropic included; a cut answer ends the run as `incomplete` (`max_completion_tokens`). Reasoning counts too: raise it when a reasoning model gives cut or empty answers. `0` turns it off |
| `AGENT_STORE` | `memory` | where data is kept: `memory` (conversations and runs in memory, assistants and tools in `AGENT_DATA_DIR`) or `postgres` (everything in PostgreSQL, see [Storage](#storage)) |
| `DATABASE_URL` | (empty) | PostgreSQL for `AGENT_STORE=postgres`: `postgresql://user:password@host:port/db` (as Railway gives it) or `jdbc:postgresql://...`; the password is never logged |
| `AGENT_AUDIT_RETENTION` | `90d` | audit events older than this are deleted once a day |
| `AGENT_DATA_DIR` | `./data` | directory of `tools.json`, `assistants.json` and `channels.json`, and of the generated keys `playground.key` and `secrets.key` (all git-ignored); with `postgres`, the JSON files are only read for the first import. A backup of the directory takes the keys with the encrypted tokens |
| `AGENT_SECRETS_KEY` | (empty) | encrypts the Telegram bot tokens and the [flow connection](tool-flows.md) secrets: 32 bytes in base64. Empty = a key generated with the first [channel](telegram.md) in `secrets.key`, in the data directory |
| `AGENT_CHANNELS_RETENTION` | `30d` | channel messages finished longer ago than this are deleted once a day; the threads stay |
| `AGENT_FLOWS_ENABLED` | `true` | [tool flows](tool-flows.md); `false` = `/flows` and `/flow-connections` answer 404 and no flow is offered to the model |
| `AGENT_FLOWS_ALLOWED_HOSTS` | (empty) | hosts the HTTP node of a flow may call even on private or loopback addresses, comma-separated (exact names or IPs) |
| `AGENT_FLOWS_ENV` | (empty) | environment variables flows may read as `{{env.NAME}}`, comma-separated |
| `AGENT_FLOWS_EXECUTION_RETENTION` | `30d` | flow executions older than this are deleted once a day; other flow limits in [Tool flows](tool-flows.md#limits) |
| `AGENT_CHANNELS_MAX_AUDIO` | `10m` | longer audios sent to a channel are refused without calling the model |
| `AGENT_TIMEZONE` | `America/Sao_Paulo` | time zone of the date and time system tools |
| `AGENT_SYSTEM_TOOLS_MODE` | `all` | system tools in executions with an assistant: `all` = every one; `declared` = only those the assistant declares (see [System tools](sync-api.md#system-tools)) |
| `AGENT_ASSISTANTS_PERSIST` | `true` | `/v1` assistants saved in `data/assistants.json`; `false` keeps them in memory only (use for real/sensitive data) |
| `AGENT_MAX_TOOL_ROUNDS` | `10` | server-side tool rounds per user message before stopping |
| `PORT` | `8080` | HTTP port (platforms such as Railway set it) |
| `AGENT_<PROVIDER>_MODELS` | (empty) | models of that provider listed by `GET /models`, comma-separated (`AGENT_OPENAI_MODELS`, `AGENT_ANTHROPIC_MODELS`, `AGENT_GEMINI_MODELS`, `AGENT_OPENROUTER_MODELS`, `AGENT_XAI_MODELS`) |
| `AGENT_MODEL_SCORES` | `openrouter` | scores (intelligence, weekly top) and, when the provider gives none, the price of the models served directly by OpenAI, Anthropic, Gemini and xAI, from the same model on OpenRouter's public model list (no key); `off` = no such call |
| `AGENT_RUN_EXPIRES` | `600s` | how long a `/v1` run may wait in `requires_action` before it becomes `expired` |
| `AGENT_CHAT_SYSTEM_PROMPT` | (empty) | initial system prompt of `/chat` (changeable with `PUT /system-prompt`) |

`LLM_API_KEY`, `AGENT_LLM_MODEL` and `AGENT_LLM_BASE_URL` from older setups still work. Environment variables work as well as `.env`. Never commit keys.

### Storage

With the default `AGENT_STORE=memory`, conversations and runs live in memory (a restart loses them) and assistants and tools are saved in `AGENT_DATA_DIR`. With `AGENT_STORE=postgres` and `DATABASE_URL`, **everything** goes to PostgreSQL: assistants, tools, threads, messages, runs and the audit trail. A redeploy then keeps every conversation, and no volume is needed on the backend. Tables go to the connection's schema: `public`, or the one in `?currentSchema=` for a database shared with other systems ([deployment](../deployment.md#a-shared-database-one-schema-for-agent-server)).

- **Tables** are created by Flyway migrations at startup (`backend/src/main/resources/db/migration`).
- **First start on an empty database:** `assistants.json`, `tools.json`, the flows, their connections and the provider keys saved in the playground (`provider-keys.json`) from `AGENT_DATA_DIR` are imported with the same ids, so the `assistant_id` of existing flows keeps working. Without `tools.json`, the catalog starts with the seed. A table that already has rows is never imported into.
- **After a restart:** runs that were `queued` or `in_progress` become `failed` with `server_error` ("The server restarted while the run was in progress."); `cancelling` becomes `cancelled`; `requires_action` stays, and `submit_tool_outputs` resumes it.
- **Database down:** the server does not start (the message shows `DATABASE_URL` without the password); while running, routes that need it answer 503 `service_unavailable`, and `GET /health` stays up.
- **pgvector:** the compose image (`pgvector/pgvector:pg17`) has the `vector` extension for RAG later; the startup log says whether it is available. Nothing uses it yet.

```bash
# .env: AGENT_STORE=postgres and DATABASE_URL=postgresql://agent:agent@postgres:5432/agent
docker compose --profile postgres up --build
```

#### Audit trail

Every model call, tool call, run status change and change to assistants, tools and threads leaves an event, with `latency_ms` and tokens where they apply. Events never hold message text, tool arguments or results, instructions or keys: the caller is a 12-character hash of its API key. They outlive the thread they refer to and are deleted after `AGENT_AUDIT_RETENTION`. A program's calls to the conversation routes are `api_call` events (method, route, HTTP status and time; reads in a row of the run grouped into one), shown under Channels › **API** › **Calls** ([guide](telegram.md#calls)). With `memory`, the last 1,000 events are kept in memory, all types together: the `api_call` events (about 4 to 8 per run of a program) leave room for fewer model calls, so `GET /usage/costs` covers a shorter period. PostgreSQL keeps them all until the retention. This is where to look first when an answer is slow:

```bash
curl -s -H "Authorization: Bearer $KEY" "http://localhost:8080/audit/events?thread_id=$ID&type=llm_call"
# [{"id":12,"at":"2026-11-03T14:02:11Z","type":"llm_call","thread_id":"thread_...","model":"openai:gpt-5.4-mini",
#   "latency_ms":2140,"prompt_tokens":812,"completion_tokens":64,"total_tokens":876,"outcome":"tool_call",...}]
```

### Authentication

Every route requires `Authorization: Bearer <key>`, with a key listed in `AGENT_API_KEYS` (comma-separated; independent from the LLM provider keys) or the playground key. Only `GET /health` and CORS preflight (`OPTIONS`) are open.

- **`AGENT_CORS_ALLOWED_ORIGINS`:** web pages on other origins that may call the API from the browser, such as an API reference with a **Try it** console (comma-separated; patterns work: `https://you.github.io,http://localhost:*`). Only the origin, without a path: `https://moises-paschoalick.github.io`, not `.../ai-agent-server/`. Empty by default: then browsers on other origins are refused, while the playground (same origin) and programs outside a browser work as before. `docker compose` and `.env.example` set it to the project's [API docs](https://moises-paschoalick.github.io/ai-agent-server/docs/), so **Try it** reaches a local server; change or empty it in `.env`, then recreate the container (`docker compose up -d backend`). The key still goes in `Authorization`; CORS only lets the browser send it. A page on the internet calling `localhost` may also need the browser's permission to reach the local network.

- **`AGENT_API_KEYS`:** the keys of your own programs. Any random text of at least 24 characters works (the server refuses to start with a shorter one); `openssl rand -hex 24` is one way to make one.
- **Playground key:** the one the playground's proxy sends. It is `AGENT_API_KEY` or, without it, a key the backend generates once in `playground.key`, in the data directory (`AGENT_PLAYGROUND_KEY_FILE` changes the file), and the proxy reads. The dev server reads it only for a backend on the same machine, in `backend/data/` (an IDE that runs the backend from the repository root writes to `data/` instead: set `AGENT_PLAYGROUND_KEY_FILE` for both, or `AGENT_API_KEY`). Front and backend in separate services, without a shared disk, need `AGENT_API_KEY` with the same value on both. The playground shows it under **Configuration → API key**, to be copied into curl, scripts or the API docs: `GET /playground/api-key` answers it only to a request that carries it, which is what the proxy does, and 404 to a key of `AGENT_API_KEYS`. Whoever can open the playground can already use the API through it; protect a public one with `FRONTEND_USER` and `FRONTEND_PASSWORD`.

```bash
export KEY=<a key from AGENT_API_KEYS>   # used by the curl examples below
curl -s http://localhost:8080/health                                   # open: {"status":"UP"}
curl -s -H "Authorization: Bearer $KEY" http://localhost:8080/tools    # protected
```

Without a valid key the answer is 401 `{"error":{"message":"...","code":"invalid_api_key"}}` (under `/v1/` also `type` and `param`); a wrong key is shown masked (`sk-lo***xyz`). With `AGENT_API_KEYS` empty only the playground key is accepted; with no key at all (no variable and a key file that cannot be written) the server still starts, logs a warning and answers 401 on every protected route. The API is stateless: no session, cookie or CSRF token.
