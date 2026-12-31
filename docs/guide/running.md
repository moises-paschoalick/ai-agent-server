<p align="right"><strong>ENG</strong> | <a href="running.pt-BR.md">PT</a></p>

# Running and deploying

[← Back to the README](../../README.md)

## TL;DR

- **Fastest:** `docker compose up -d` and open `http://localhost:3947` (admin / admin). The API is on port `8947`.
- **Without Docker:** `./gradlew bootRun` in `backend/` and `npm run dev` in `frontend/`.
- **Before opening it to the network:** change `FRONTEND_PASSWORD`. Whoever opens the playground controls everything.
- **One instance only**, with either storage.

## Running

```bash
cd backend && ./gradlew bootRun     # API on http://localhost:8947 (or PORT)
cd frontend && npm install && npm run dev   # playground on http://localhost:3947
```

The frontend only calls `/api` on its own origin. Its dev server proxies `/api/*` to `BACKEND_URL` (default `http://localhost:8947`) and adds `Authorization: Bearer <playground key>` there, so the key never reaches the browser and the backend needs no CORS. The key is `AGENT_PLAYGROUND_KEY` (one of the backend's `AGENT_API_KEYS`) or, without it, the one the backend generated in `backend/data/playground.key`, read at each request: the two can start in any order, and nothing needs to be set. See [`frontend/README.md`](../../frontend/README.md).

At the top of the sidebar, the **Assistant** dropdown lists every `/v1` assistant, newest first, with buttons to create (+), edit (✎) and delete (🗑, asks for confirmation). Create opens a short onboarding: the name, what the assistant will do and the model (temperature, top_p, metadata and parallel tool calls under **More settings**). **Generate** asks that model for instructions and tools (`POST /assistants/generate`): it reuses published flows and system tools when they fit and drafts new tools otherwise. The review shows the instructions read-only and the tools with their origin, each one can be left out, and nothing is saved until **Create**; **Start blank** creates with the name only. Edit opens an editor with name, description, model, temperature, top_p, parallel tool calls, tools (JSON list in the OpenAI format, as in an export) and metadata, plus the copyable id and the JSON as saved. Instructions are edited only in the sidebar's **System Instructions**: the editor's **Edit instructions** opens them, and saving them while a conversation is open suggests a new chat, because the model also follows the answers already in the thread. It goes through the same `/v1` routes as any client. With an assistant picked, the model, system instructions and tools of the sidebar are that assistant's and save to it; "No assistant" shows the global settings. Every message goes with the picked `assistant_id`. The thread menu in the chat header lists every thread (`GET /threads/summaries`) grouped by the last assistant that answered, Node-RED threads included, with search; opening a thread picks that assistant, and picking an assistant opens its most recent thread. Threads used by a Telegram contact show the contact's name, and reloading the page opens the last thread again. Debug mode (`</>`) is at the right of the chat header. Anyone who opens the frontend can read, change and delete every assistant, so protect it before exposing it (see [Railway](#railway)).

The model selector lists the chat models of each active provider (`GET /v1/models`); models that only generate images are left out. The tabs come in the order **Text** (the default and the recommended one: models that reply in text only, whether or not they read images), **Image** (they read images), **OCR** (good at text in images and documents) and **All** (also the models that generate images). In each provider, the favorites come first, then the models that answer only in text, then those that also generate images. **Sort by** orders each group by **Best value** (the default: intelligence per dollar, with input and output prices weighted 3 to 1), **Quality** (the Artificial Analysis Intelligence Index, shown as "IQ" on the card), **Popular** (OpenRouter's weekly top) or **Price** (input + output per 1M tokens, shown on the card); models without that information go last, and the choice is remembered in the browser. Free models sit apart, in a closed **Free (for testing)** section: they usually have low limits and lower quality, and some providers may use the conversations. Scores and popularity come live from OpenRouter's model list, credited at the bottom of the selector; models served directly by OpenAI, Anthropic, Gemini or xAI get those of the same model on OpenRouter (see `AGENT_MODEL_SCORES`). Each answer shows its tokens and cost (US$, at the model's public price when the call was made, or "no price" when the model has none), and the chat header shows the cost and tokens of the open thread (`~` when part of it had no price). **Costs**, in the chat header, shows what the model calls cost: the total, input and output, the average per 1M tokens, and tables by model, by thread (click to open it) and by assistant, for Today, 7 days or 30 days (`GET /usage/costs`). With `AGENT_STORE=memory` the totals cover only the last 1,000 audit events. The transcription and speech fields suggest a curated list (`GET /models/audio`), recommended first. A model that also generates images carries an **image output** tag, and choosing it shows "This model also generates images, but only its text reply is used here.": the API uses only the text reply. A model that takes no tools carries a **no tools** tag: the system tools are left out of its runs, and an assistant (or the global settings) with tools of its own gets the error `tools_not_supported`, which the selector warns about before.

### Docker

**Single image** (one container, lowest hosting cost): the root `Dockerfile` puts the backend and the playground behind one nginx on one port, with data in `/data` or in PostgreSQL. See [`docs/deployment.md`](../deployment.md), which also covers using your own PostgreSQL server and scaling.

```bash
docker build -t agent-server .
docker run -p 127.0.0.1:3947:8080 -e OPENAI_API_KEY=... -e FRONTEND_USER=admin -e FRONTEND_PASSWORD=... -v agent-server-data:/data agent-server
```

**Separate images**, with Compose:

```bash
docker compose up -d             # reads .env if present; frontend on :3947 (login admin / admin), backend on :8947
```

Every `up` rebuilds the backend and frontend images (`pull_policy: build`), so after a `git pull` the containers never run the old code; with no change, the build comes from the cache in seconds.

The backend image (`backend/Dockerfile`) builds the jar and runs it on a Java 25 JRE as a non-root user, with a healthcheck on `/health`. It reads its settings from environment variables only; `.env`, `data/` and `build/` never go into the image. Tools and assistants are kept in the `agent-server-data` volume (`/app/data`), so they survive restarts; `docker compose down -v` removes them. The backend generates the playground key in the `agent-server-playground-key` volume (`AGENT_PLAYGROUND_KEY_GENERATE` is `true` in the compose; the backend image alone leaves it off), which the frontend mounts read-only: the frontend never sees the backend's data nor the key of the Telegram tokens. With `--profile postgres`, a `postgres` service (pgvector image, `agent-server-pg` volume, no published port) starts too; set `AGENT_STORE=postgres` and `DATABASE_URL` to use it (see [Storage](configuration.md#storage)). `AGENT_PORT` and `FRONTEND_PORT` change the host ports. Both are published on `127.0.0.1` only; `AGENT_BIND=0.0.0.0` opens them to the network (change `FRONTEND_PASSWORD` first).

The frontend image (`frontend/Dockerfile`) builds the playground and serves it with nginx, which proxies `/api/` to `BACKEND_URL` (scheme, host and port, with no path and no trailing slash) with `AGENT_PLAYGROUND_KEY` (one of the backend's `AGENT_API_KEYS`) or, without it, the key in `AGENT_PLAYGROUND_KEY_FILE` (default `/run/playground-key/playground.key`, a volume shared with the backend). Without either, the container logs a warning and `/api` gets the backend's 401. With `FRONTEND_USER` and `FRONTEND_PASSWORD` set, every page and `/api` need a sign-in on the login page (`/login.html`); the backend checks them, so it needs the same two variables.

Without Compose:

```bash
docker build -t agent-server backend
docker run -p 127.0.0.1:8947:8080 -e OPENAI_API_KEY=... -e AGENT_API_KEYS=... -v agent-server-data:/app/data agent-server
```

### Which version is running

- **Playground:** the menu in the top-left corner shows the version and when the frontend was built, in your time zone (`Agent Server v0.1.0`, `built 2026-12-22 15:40`). When the backend is on another version, the menu shows it too, highlighted: one of the two was not rebuilt.
- **API:** `GET /version` answers the backend's version and build time (ISO 8601, UTC). It needs an API key, unlike `/health`:

  ```bash
  curl -H "Authorization: Bearer <key>" http://localhost:8947/version
  # {"version":"0.1.0","built_at":"2026-12-22T18:40:00Z"}
  ```

- **Log:** the backend writes its version when it starts: `docker compose logs backend | grep "Starting AgentServer"`.

The build time is the clock of the machine that built the image. The commit is not shown: the Docker builds do not get the `.git` folder.

### Integration with Node-RED

A Node-RED of your own (or any other container) can call the server by name over a Docker network with a fixed name. [`docker-compose.integration.yml`](../../docker-compose.integration.yml) adds that network to backend and frontend; the main compose alone never uses it. The network is external: create it once, and a `down` of either side never removes it, so each side starts and stops on its own.

```bash
docker network create agent-server-net || true      # once; AGENT_NETWORK changes the name
docker compose -f docker-compose.yml -f docker-compose.integration.yml up --build
```

On the Node-RED side, join the same network and point the flows at the backend's service name. Flows written for the OpenAI Assistants API change only these values (see [Migrating a client from OpenAI](assistants-api.md#migrating-a-client-from-openai)):

```bash
docker run -d --name node-red-local --network agent-server-net -p 1880:1880 \
  -v "$PWD/node-red-data:/data" \
  -e ASSISTANTS_BASE_URL=http://backend:8080/v1 \
  -e ASSISTANTS_API_KEY=<one of AGENT_API_KEYS> \
  -e ASSISTANT_ID=asst_... \
  nodered/node-red:5.0.10-24
```

- **Base URL:** `http://backend:8080/v1` inside the network. `localhost` there is the Node-RED container itself; from the host it stays `http://localhost:8947/v1`.
- **Key:** one of `AGENT_API_KEYS`, sent as `Authorization: Bearer <key>`.
- **Port 3947 taken** (e.g. by another local tool): `FRONTEND_PORT=3948 docker compose -f docker-compose.yml -f docker-compose.integration.yml up --build`.
- **`network agent-server-net declared as external, but could not be found`:** run the `docker network create` above.

The flows of [`e2e/node-red/`](../../e2e/node-red/) and [`examples/node-red/`](../../examples/node-red/) work this way; the E2E suite itself runs on its own network with a mock LLM (see [`e2e/README.md`](../../e2e/README.md)).

### Railway

**One service** (single image): root directory `/`, a volume at `/data` and `RAILWAY_RUN_UID=0` (Railway mounts volumes as root), or PostgreSQL instead of the volume. See [`docs/deployment.md`](../deployment.md#railway).

Or **two services** from this repository:

1. **Backend**: root directory `backend`. Railway builds `backend/Dockerfile` and injects `PORT`, which the server uses. Set the variables from [`.env.example`](../../.env.example): at least the key of the default provider and, in `AGENT_API_KEYS`, a key only for the playground (`openssl rand -hex 24`), set also as `AGENT_PLAYGROUND_KEY`: the two services share no disk for a generated key (see [Two services](../deployment.md#two-services-the-api-alone-or-with-the-playground)). For data that survives redeploys, add a PostgreSQL service (for the [knowledge bases](knowledge-bases.md), one [with pgvector](../deployment.md#postgresql-with-pgvector-on-railway): the default one does not have it) and set `AGENT_STORE=postgres` and `DATABASE_URL=${{Postgres.DATABASE_URL}}` on the backend: everything, conversations included, goes there, and no volume is needed. Without a volume, also set `AGENT_SECRETS_KEY` (32 random bytes in base64) if you use Telegram channels, or their tokens must be typed again after each redeploy. Without PostgreSQL (`AGENT_STORE=memory`), add a volume at `/app/data`, or every redeploy erases tools and assistants; conversations are lost on every restart either way. Optional: the health check path `/health`.
2. **Frontend**: root directory `frontend`. Set `BACKEND_URL` to the backend's private address (e.g. `http://<backend-service>.railway.internal:<port>`), `AGENT_PLAYGROUND_KEY` to the backend's playground key and, before giving it a public domain, `FRONTEND_USER` and `FRONTEND_PASSWORD`: anyone who can open the frontend can use the API through its proxy and read, change or delete every assistant.

Run a **single instance**, with either store: the lock per thread, the run worker and the cancel flags are local to the process (see [Scaling](../deployment.md#scaling)). With `memory`, a restart also loses threads and runs (clients get 404 and start a new thread). Keep the database private: it holds conversations and prompts; the audit trail holds neither text nor keys.
