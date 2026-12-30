# Changelog

All notable changes to this project are documented here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and versions follow
[Semantic Versioning](https://semver.org/spec/v2.0.0.html). Each entry points to its pull request,
where the technical detail and the test plan are.

## [Unreleased]

### Added

- **Web chat:** a channel of type **Web chat** puts an assistant on your site with one `<script>` line, or on a page of its own, with starter prompts and a menu of options in the answers. Visitors need no key: each channel lists the sites that may use it (none by default, only its own page), with limits per IP, per visitor and per day ([guide](docs/guide/web-channel.md)).
- **Knowledge bases:** the **Knowledge** screen keeps documents (PDF, TXT, Markdown or pasted text) that the assistants search before answering, in the chat, in the API and in the channels, with a test search and the searches in the run log and in **Costs**. On `/v1`, they are the files, vector stores and `file_search` of the OpenAI API. They need PostgreSQL with pgvector and a provider with embeddings; without them, only this feature is unavailable ([guide](docs/guide/knowledge-bases.md)).
- **YouTube videos in the knowledge bases:** **Add YouTube video** in **Knowledge**, or `youtube_url` in `POST /knowledge-bases/{id}/documents`, turns the captions of a video into a document, with its title and link. An Apify service gets the captions and charges your account for each video, with a ceiling of US$ 0.05; it needs `APIFY_TOKEN` ([guide](docs/guide/knowledge-bases.md#youtube-videos)).
- **MCP servers:** the **MCP** screen connects services that publish tools over Streamable HTTP, such as the web search of Exa and the library documentation of Context7, and each assistant chooses which ones the model may call. The server runs them in the chat, `/chat`, `/v1` and the channels, with the server and the reason of a failure in the run log. The list of tools is the one you accepted: a change in the service waits for a review. In `/v1/assistants` they are items of type `mcp`. `AGENT_MCP_ENABLED=false` turns it off ([guide](docs/guide/mcp.md)).
- The playground's menu shows the running version and when it was built, and warns when the frontend and the backend are on different versions; `GET /version` answers the backend's, with an API key.
- **API** in the Channels screen: the runs that programs created (`POST /chat` with a key of `AGENT_API_KEYS`, and every `/v1` run), with the same row, run log and **Stop** as the Playground, which API was called and the end of the hash of the key, filtered by key and assistant. `GET /api-runs` answers the same list. Every new run records its origin, its entry and the hash of the key that created it.
- **Calls** in an API run: what the program did around it (creating the thread, adding messages, creating the run, polling it, sending tool results, reading the answer), with route, status and time, and the polls of the run grouped into one line. Recorded as `api_call` audit events, without bodies or message text; `GET /api-runs/{run_id}/calls` answers them. The playground's own calls stay out (its proxy sends `X-Agent-Client: playground`).
- **Calls** as a waterfall: the program's calls and what the server did in the run (model calls split into the time to the first token and the answer, server tools, and the time the program took to send a client tool's result) as bars on one time axis. `GET /api-runs/{run_id}/timeline` returns it.
- Security checks in the CI: CodeQL, Trivy (dependencies, images, settings and secrets) and ZAP against the running app, and a [security policy](SECURITY.md) with the private channel for reports. See [Automated checks](docs/security.md#automated-checks).

### Changed

- The pages of the playground and of the login send security headers: a Content Security Policy that accepts scripts only from the server, and no other site can show them in a frame. Both images hide the nginx version.
- The images install the system fixes published after their base image, and the Java ones no longer carry `pebble`, which was not used.
- The GitHub Actions are fixed by commit and the Docker images by digest; Dependabot keeps updating them.
- **Breaking:** `tool_resources.file_search.vector_store_ids`, ignored until now, must have ids of this server: one that does not exist here, such as an id of OpenAI, answers 400.
- **Breaking:** `search_knowledge` is a reserved tool name. In an assistant with knowledge bases, a client tool with that name no longer goes to the client.
- **Breaking:** the playground key on the frontend is now `AGENT_PLAYGROUND_KEY`, and it must be one of the backend's `AGENT_API_KEYS`. `AGENT_API_KEY` is no longer read: the backend and the frontend image log a warning, without the value. Locally and with `docker compose` nothing changes, since the key is generated. Front and backend as separate services: put a key only for the playground in `AGENT_API_KEYS` and in `AGENT_PLAYGROUND_KEY` on both ([deployment](docs/deployment.md#two-services-the-api-alone-or-with-the-playground)).
- The backend image and the single image no longer generate a playground key on disk (`AGENT_PLAYGROUND_KEY_GENERATE=false`): a backend alone in production accepts only `AGENT_API_KEYS`. The single image keeps its key in memory.
- `.env.example` lists only the provider keys and what changes in production; every other variable is in the [configuration guide](docs/guide/configuration.md), which has a new **Keys** section. Client examples use `API_KEY` for the key the program sends.
- **Breaking:** new local ports: the playground on `http://localhost:3947` and the API on `http://localhost:8947`, with `docker compose`, `./gradlew bootRun`, the jar and `npm run dev`. Inside the containers the backend stays on `8080` (`backend:8080`), and Railway still sets `PORT`. To keep the old ports with compose, set `FRONTEND_PORT=3000` and `AGENT_PORT=8080` in `.env`.
- **Breaking:** `docker compose` publishes both ports on `127.0.0.1` only, so other machines on the network no longer reach the playground. `AGENT_BIND=0.0.0.0` in `.env` opens them again; change `FRONTEND_PASSWORD` first.
- `docker compose up` rebuilds the backend and frontend images every time, also without `--build`, so an updated checkout never runs on old images.

### Fixed

- A channel stopped answering a contact for up to 10 minutes when the assistant called a client tool and no program sent its result. After `AGENT_CHANNELS_CLIENT_TOOL_WAIT` (30 seconds), the model is now told that the tool is not available and goes on. Results typed on the screen have that time too.
- A parameter of the wrong type in the address, such as `?limit=abc`, answered 500; it now answers 400 with the name of the parameter.
- Assistants with tools failed on OpenAI's GPT-5.6, GPT-6 Luna, GPT-6 Sol and GPT-6.1 Terra: those models refuse tools in Chat Completions while they reason, so calls with tools now go with the reasoning off. The models that take tools only in the Responses API (GPT-6 Astra and GPT-6.1 Sol or later) are listed with `supports_tools: false`, and a run with tools ends with `tools_not_supported` instead of a general error.
- With the login on, the frontend image refused every request above 1 MB, such as a chat message with larger images, with an HTTP 500: the check of the session kept nginx's default limit. It now has the 30 MB of `/api`.
- The `ttft_ms` of a model call in the audit trail was equal to its duration in `/v1` runs and in `/chat` without `stream`: the first piece was only timed when someone received the stream. It is now timed on every call (the answer of `/chat` is unchanged).
- The Playground list in Channels showed the `POST /chat` calls of programs as if they had been typed in the chat; it now lists only those made with the playground key.
- A `/v1` run created with `metadata` `{"source":"playground"}` was treated as a playground run, which let it skip the rule of one active run per thread.

## [0.1.0] - 2026-12-22

First release: an open-source agent server with an OpenAI Assistants-compatible API, a web playground,
Telegram channels and tool flows, for any LLM provider.

### Added

- **Assistants API on `/v1`:** assistants, threads, messages, runs and run steps compatible with the OpenAI
  Assistants API, so existing clients only change the address, the key and the `assistant_id`. Runs work by
  polling, with `requires_action` and `submit_tool_outputs`.
- **Sync API:** `POST /threads` and `POST /chat`, one request and one answer, with client tools returned as
  `tool_call` and an optional `"stream": true` that sends the text as it is written.
- **Any model:** OpenAI, Anthropic, Google Gemini, xAI Grok, OpenRouter and any OpenAI-compatible API, chosen as
  `provider:model`, with aliases, model discovery, recommended models per provider and a model ranking.
- **Tools:** client tools that your system runs (your credentials never go to the agent), system tools run by the
  server (date and time, image generation), a tool generator, and parallel tool calls.
- **Tool flows:** a visual editor where a tool becomes nodes the server runs itself (HTTP request, PostgreSQL,
  Switch, Set), with saved connections, executions and import and export.
- **Telegram channels:** connect a bot to an assistant from the playground, with a thread per contact, audio,
  images, PDF and voice answers, and the message → run → output steps shown for each message.
- **Files in the chat:** audio, images and PDF in the playground, the API and Telegram; the text of audio and PDF
  stays in the conversation.
- **Playground:** chat with streaming, assistants editor with onboarding, thread history, run log, database table
  viewer, costs view with token usage and estimated prices.
- **Login page** for the playground (`FRONTEND_USER` and `FRONTEND_PASSWORD`), with an HttpOnly session cookie and
  a limit on wrong passwords. `docker compose` turns it on with admin / admin by default (#64, #66).
- **Settings menu** with the OpenAI, Anthropic and OpenRouter keys, saved encrypted on the server and shown only
  by their first and last characters, and the playground's API key. Without any key the server still starts and
  the playground asks for one (#64).
- **Storage:** in memory with files, or everything in PostgreSQL (`AGENT_STORE=postgres`), migrated by Flyway,
  with an audit trail of model calls, tokens, latency and cost. A database shared with other systems works with a
  schema of its own (`?currentSchema=`) (#70).
- **Deployment:** a single image with the backend and the playground on one port, `docker compose` for local runs,
  and a guide for Railway.
- **Documentation:** guides in English and Portuguese, an OpenAPI spec, a Postman collection, an API reference
  with a Try it console, and a GitHub Pages site.

### Security

- Every route but `/health` requires `Authorization: Bearer <key>`, compared in constant time; keys shorter than
  24 characters stop the startup.
- Bot tokens, flow connection secrets and provider keys are encrypted with AES-GCM (`AGENT_SECRETS_KEY`).
- The HTTP node of tool flows blocks internal addresses unless allowed.
- The login attempt limit reads the client address past trusted proxies only (`AGENT_TRUSTED_PROXIES`), so it
  cannot be dodged by forging `X-Forwarded-For` (#67).

### Fixed

- The playground's proxy drops the browser's `Origin`, so the backend's CORS list no longer blocks it (#64).
- Moving from files to PostgreSQL also imports the provider keys saved in the playground (#68).

[Unreleased]: https://github.com/moises-paschoalick/ai-agent-server/compare/v0.1.0...HEAD
[0.1.0]: https://github.com/moises-paschoalick/ai-agent-server/releases/tag/v0.1.0
