<p align="right"><strong>ENG</strong> | <a href="README.pt-BR.md">PT</a></p>

<h1 align="center">Agent Server</h1>

<p align="center"><strong>Self-hosted server for AI agents, on any model</strong></p>
<p align="center">One API for assistants, conversations and tools, compatible with the OpenAI Assistants API.<br/>With a web playground and Telegram bots built in.</p>

<p align="center">
  <a href="https://github.com/moises-paschoalick/ai-agent-server/actions/workflows/ci.yml"><img src="https://github.com/moises-paschoalick/ai-agent-server/actions/workflows/ci.yml/badge.svg" alt="CI" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-Apache--2.0-blue?style=flat-square" alt="Apache 2.0 License" /></a>
  <img src="https://img.shields.io/badge/Java-21-e76f00?style=flat-square" alt="Java 21" />
  <img src="https://img.shields.io/badge/Spring%20Boot-4.1-6db33f?style=flat-square&logo=springboot&logoColor=white" alt="Spring Boot 4.1" />
  <img src="https://img.shields.io/badge/React-19-61dafb?style=flat-square&logo=react&logoColor=black" alt="React 19" />
</p>

<p align="center">
  <a href="#quick-start">Quick start</a> •
  <a href="#telegram">Telegram</a> •
  <a href="#api">API</a> •
  <a href="#architecture">Architecture</a> •
  <a href="#deploy">Deploy</a> •
  <a href="#documentation">Documentation</a>
</p>

<p align="center">🇧🇷 <a href="README.pt-BR.md"><strong>Leia em português</strong></a></p>

<p align="center">
  <img src=".github/assets/demo.gif" alt="Demo: a PDF is read in the playground, the client answers a tool call, and the same conversation goes on in Telegram" width="900" />
</p>

<p align="center"><sub>The playground with a real model and fictitious data; the Telegram side is simulated.</sub></p>

---

## Why Agent Server?

| | |
| --- | --- |
| 🔁 **Keep your Assistants API code** | Assistants, threads, messages and runs on `/v1`. Change the address, the key and the `assistant_id` ([differences](docs/guide/assistants-api.md#known-differences-from-openai)) |
| 🧠 **Any model** | OpenAI, Anthropic, Gemini, Grok, OpenRouter and any OpenAI-compatible API, chosen as `provider:model` |
| 🔧 **Tools that stay with you** | The server asks, your system runs the tool and answers. Your credentials never go to the agent |
| 💬 **Telegram without glue code** | Connect a bot to an assistant on the screen and follow every message, step by step |
| 📎 **Audio, images and PDF** | Send them in the playground, the API or Telegram. The text of audio and PDF stays in the conversation for the next questions |
| 🗄️ **Your data** | In memory with files, or everything in PostgreSQL, with an audit trail of model calls, tokens and latency |

## Quick start

You need Docker with Compose v2 and the key of one model provider: OpenAI, Anthropic or OpenRouter.

```bash
docker compose up --build
```

Open the playground and sign in with **admin** / **admin**. On the first run it asks for the provider's key (**Settings**, in the menu of the Configuration panel) and keeps it encrypted on the server. You can also put it in `.env` (`cp .env.example .env`, then `OPENAI_API_KEY`, `ANTHROPIC_API_KEY`...); a key there wins. The server generates the playground's key itself. For your own programs to call the API, add a key to `AGENT_API_KEYS` (at least 24 random characters: `openssl rand -hex 24`). Compose publishes both ports on this machine only; to open them to the network, set `AGENT_BIND=0.0.0.0` in `.env`, and change `FRONTEND_PASSWORD` first (empty `FRONTEND_USER` and `FRONTEND_PASSWORD` turn the login off).

| | |
| --- | --- |
| **Playground** | http://localhost:3947 |
| **API** | http://localhost:8947 |

The menu in the top-left corner of the **Configuration** panel has **Settings** (the providers' keys and the playground's API key) and **Sign out**.

<details>
<summary>Run without Docker</summary>

With Java 21 and Node.js 22, each one in its own terminal:

```bash
cd backend && ./gradlew bootRun
cd frontend && npm install && npm run dev
```

</details>

## Telegram

1. Create a bot with **@BotFather** on Telegram and copy its token.
2. In the playground, open **Channels**, create a channel with the token and an assistant, and click **Activate**.

```text
1. Message  →  2. Run  →  3. Output
```

No public address or webhook is needed. Each contact has their own thread, and you can switch it to another, such as a thread where you already sent a PDF from the playground. Audio, images, PDF and voice answers are turned on per channel. Without a required group, anyone who finds the bot is answered, and every message uses the model.

More in [Telegram channels](docs/guide/telegram.md).

**Tool flows:** in **2. Run**, a flow turns a tool into nodes the server runs itself (HTTP request, Postgres, Switch, Set), so the model gets API and database data with no `requires_action`. See [Tool flows](docs/guide/tool-flows.md).

**Knowledge bases:** in **Knowledge**, send PDF, TXT and Markdown files and link them to assistants: the model searches them before answering, in the chat, in the API (`file_search`) and in the channels. They need PostgreSQL with pgvector. See [Knowledge bases](docs/guide/knowledge-bases.md).

**MCP servers:** in **MCP**, connect services that publish tools, such as the web search of Exa, and tick in each assistant the ones the model may call. The server runs them in the chat, in the API and in the channels. See [MCP servers](docs/guide/mcp.md).

**Run log and databases:** clicking a message of a channel shows what its run did: each model call, the tools with arguments and results, and the nodes of a flow. The **Databases** tab of **2. Run** shows the tables of the flows' Postgres connections (Supabase included), read only. Messages sent from the playground are listed under **Playground** in **Channels**, with the same log, and the calls of programs (`/chat` and `/v1`) under **API**, with the key of each.

## API

Every route but `/health` takes `Authorization: Bearer <one of AGENT_API_KEYS>`.

### Sync API: one request, one answer

```bash
export KEY=<one of AGENT_API_KEYS>
ID=$(curl -s -X POST localhost:8947/threads -H "Authorization: Bearer $KEY" | jq -r .conversation_id)

curl -s localhost:8947/chat -H "Authorization: Bearer $KEY" -H "Content-Type: application/json" \
  -d "{\"conversation_id\":\"$ID\",\"prompt\":\"What is the status of order A-1001?\"}"
# {"type":"tool_call","tool":"get_order_status","tool_input":{"order_id":"A-1001"},"tool_call_id":"call_..."}

curl -s localhost:8947/tools/result -H "Authorization: Bearer $KEY" -H "Content-Type: application/json" \
  -d "{\"conversation_id\":\"$ID\",\"tool_name\":\"get_order_status\",\"tool_output\":\"shipped\"}"
# {"type":"message","content":"Your order A-1001 has been shipped.", ...}
```

Add `"stream": true` to get the text as it is written. See the [sync API](docs/guide/sync-api.md).

### `/v1`: compatible with the OpenAI Assistants API

1. Register the assistant: send its OpenAI export to `POST /v1/assistants`.
2. In your client, change the address to `https://<your-host>/v1`, the key to one of `AGENT_API_KEYS` and the `assistant_id` to the new one.

Runs work by polling, with `requires_action` and `submit_tool_outputs`. `GET /v1/threads/{thread_id}/runs/{run_id}/steps` shows what a run did. There is no streaming on `/v1`, and only `function` tools are accepted. See the [`/v1` API](docs/guide/assistants-api.md).

## Providers

| Provider | Model | Key |
| --- | --- | --- |
| OpenAI | `openai:...` | `OPENAI_API_KEY` |
| Anthropic | `anthropic:...` | `ANTHROPIC_API_KEY` |
| Google Gemini | `gemini:...` | `GEMINI_API_KEY` |
| xAI (Grok) | `xai:...` | `XAI_API_KEY` |
| OpenRouter | `openrouter:...` | `OPENROUTER_API_KEY` |

A provider is on when its key is set. Other OpenAI-compatible APIs need only configuration. Which ones were tested with a real key, aliases and defaults: [Providers](docs/guide/configuration.md#providers).

## Architecture

```mermaid
flowchart LR
  P[Playground] --> S
  C["Your client<br/>SDK, n8n, Node-RED"] --> V
  T[Telegram] <--> H
  subgraph A[Agent Server]
    S["Sync API<br/>/chat"] --> E[Agent engine]
    V["/v1 API<br/>runs"] --> E
    H[Channels] --> E
    E --> R[Model router]
    E --> D[(Memory or PostgreSQL)]
  end
  R --> M["OpenAI, Anthropic, Gemini,<br/>Grok, OpenRouter"]
```

<details>
<summary>Project structure</summary>

```text
backend/     Agent Server (Java 21, Spring Boot, LangChain4j, Gradle)
frontend/    Playground (React, Vite, Tailwind)
examples/    Clients: Java, n8n, Node-RED
e2e/         Node-RED end-to-end suite with a mock LLM, and the provider smoke test
docs/        Guide, API reference, master spec and features
openspec/    Specs and changes (OpenSpec)
Dockerfile   Single image: backend and playground in one container
```

Packages and tech stack: [Development](docs/guide/development.md).

</details>

## Deploy

The root `Dockerfile` puts the backend and the playground in one container, on one port:

```bash
docker build -t agent-server .
docker run -p 127.0.0.1:3947:8080 -v agent-server-data:/data \
  -e OPENAI_API_KEY=... -e AGENT_API_KEYS=... \
  -e FRONTEND_USER=admin -e FRONTEND_PASSWORD=... \
  agent-server
```

- **Port:** `127.0.0.1:3947` keeps it on this machine, for a reverse proxy with https in front. To publish it directly, drop `127.0.0.1:`.
- **Protect the playground:** set `FRONTEND_USER` and `FRONTEND_PASSWORD` before exposing it: it then opens on a login page. Whoever opens it can read, change and delete every assistant, and replace the providers' keys.
- **Keep the conversations:** use `AGENT_STORE=postgres`. With the default `memory`, a restart loses threads and runs.
- **Run one instance only:** more replicas are not supported yet.

Railway, PostgreSQL and scaling: [Deployment](docs/deployment.md).

## Documentation

| | |
| --- | --- |
| [Configuration](docs/guide/configuration.md) | variables, providers, models, storage, audit trail, authentication |
| [Running and deploying](docs/guide/running.md) | local run, playground, Docker, Node-RED network, Railway |
| [Telegram channels](docs/guide/telegram.md) | setup, threads, audio, images and PDF, moving a bot from Node-RED |
| [WhatsApp channels](docs/guide/whatsapp.md) | a WhatsApp Business number, the webhook, a local simulator, costs |
| [Tool flows](docs/guide/tool-flows.md) | tools the server runs: HTTP and Postgres nodes, connections, publishing, executions, table viewer, limits, coming from Node-RED |
| [Knowledge bases](docs/guide/knowledge-bases.md) | documents the assistants search before answering (RAG): requirements, sending files, limits, costs, security |
| [MCP servers](docs/guide/mcp.md) | tools of other services in the assistants: connecting, choosing, reviewing changes, limits, security |
| [Sync API](docs/guide/sync-api.md) | `/chat`, streaming, files, tools, errors |
| [`/v1` API](docs/guide/assistants-api.md) | routes, migration, runs, differences from OpenAI |
| [API reference](docs/collection/) | OpenAPI file and Postman collection |
| [Deployment](docs/deployment.md) | single image, PostgreSQL, scaling |
| [Development](docs/guide/development.md) | tech stack, tests, packages, roadmap |
| [Examples](examples/) | Python, Java, n8n and Node-RED clients |

## License

[Apache License 2.0](LICENSE).

Agent Server is an independent project, not affiliated with or endorsed by OpenAI. OpenAI and Assistants API are trademarks of OpenAI.
