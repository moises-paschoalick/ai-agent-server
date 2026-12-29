[Leia em português](README.pt-BR.md)

# Agent Server

Run AI agents on your own infrastructure. Build and test assistants in the web playground, call them from your application, or connect them to Telegram, WhatsApp, or a chat on your site.

* Choose models from OpenAI, Anthropic, Gemini, OpenRouter, and other providers that support the OpenAI API.
* Use the synchronous `/chat` API with streaming or the `/v1` endpoints for Assistants API clients. See the [compatibility guide](docs/guide/assistants-api.md).
* Run tools in your application or build flows that run on the server that connect to HTTP APIs and PostgreSQL.
* Answer from your own documents: assistants search [knowledge bases](docs/guide/knowledge-bases.md) of PDF, TXT, and Markdown files. This needs PostgreSQL with pgvector.
* Connect [MCP servers](docs/guide/mcp.md), such as Exa for web search, and choose which of their tools each assistant can call.

![Demo showing a PDF in the playground, a tool call handled by the client, and the conversation continuing in a Telegram simulation](.github/assets/demo.gif)

## Install with a coding agent

Copy and paste this prompt into Codex, Claude Code, or another coding agent with terminal access on the machine where you want to run Agent Server.

```text
Install and start Agent Server locally for me. Use the current checkout if it is
already a clone of https://github.com/moises-paschoalick/ai-agent-server.
Otherwise, clone that repository into a new directory.

Check that Git, Docker, and Compose v2 are available and that Docker is running.
If a prerequisite is missing, tell me what to install or start. Read
docker-compose.yml and .env.example to identify the settings for this checkout.
Preserve any existing .env, local changes, and Docker volumes. Configure the
published ports to bind only to 127.0.0.1, using local settings or a separate
Compose override. Check the effective Compose configuration before starting.

Run docker compose up -d --build with the selected configuration. Check that
the API's GET /health responds successfully and the playground opens. Report
both URLs and tell me how to sign in if login is enabled. Ask me to enter my
model provider key under Configuration → Settings in the playground. Keep
credentials out of the conversation and report any setup blockers.
```

## Quick start

With Docker and Compose v2, run this from the repository root.

```bash
docker compose up -d --build
```

Open the playground at http://localhost:3947, sign in with `admin` / `admin`, and add a model provider key under **Configuration → Settings**. The API is at http://localhost:8947. For external API clients, set `AGENT_API_KEYS` in `.env` using [`.env.example`](.env.example) as a reference.

Both ports bind to localhost by default. See the [running guide](docs/guide/running.md) before opening access on the network.

## Documentation

* [Configuration and providers](docs/guide/configuration.md) · [Deployment](docs/deployment.md) · [Development](docs/guide/development.md)
* [Synchronous API](docs/guide/sync-api.md) · [Assistants API compatibility](docs/guide/assistants-api.md) · [OpenAPI and Postman](docs/collection/)
* [Telegram](docs/guide/telegram.md) · [WhatsApp](docs/guide/whatsapp.md) · [Web chat](docs/guide/web-channel.md) · [Tool flows](docs/guide/tool-flows.md) · [Knowledge bases](docs/guide/knowledge-bases.md) · [MCP servers](docs/guide/mcp.md) · [Client examples](examples/)

[Apache License 2.0](LICENSE)
