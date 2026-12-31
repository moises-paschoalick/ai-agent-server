<p align="right"><strong>ENG</strong> | <a href="deployment.pt-BR.md">PT</a></p>

# Deployment

[← Back to the README](../README.md)

## TL;DR

- **Cheapest:** the single image, one container with a volume at `/data`.
- **To keep conversations:** add PostgreSQL (`AGENT_STORE=postgres` and `DATABASE_URL`).
- **For the knowledge bases:** the database needs pgvector, which Railway's default PostgreSQL does not have.
- **Always:** set `FRONTEND_USER` and `FRONTEND_PASSWORD`, and run one instance.

---

Three ways to run Agent Server, from the cheapest to the most flexible. All of them run **one instance** (see [Scaling](#scaling)).

| Setup | Containers | Data | When |
| --- | --- | --- | --- |
| [Single image](#single-image) | 1 | `/data` volume | lowest cost: a small VPS, one Railway service, a home server |
| [Single image + PostgreSQL](#with-postgresql) | 1 + the database | PostgreSQL (bundled or your own server) | conversations must survive restarts, or you already run PostgreSQL |
| [Separate images](guide/running.md#docker) (`docker-compose.yml`) | 2 (+ the database) | either | frontend and backend on different hosts or domains |

---

## Single image

The `Dockerfile` at the repository root builds the backend and the playground into one image. Inside the container:

- **nginx** listens on `PORT` (default `8080`) and is the only open port;
- the **backend** listens on `127.0.0.1:BACKEND_PORT` (default `8081`) and can't be reached from outside the container;
- if either process stops, the container stops, so Docker or the platform restarts both.

```bash
docker build -t agent-server .
docker run -d --name agent-server -p 127.0.0.1:3947:8080 \
  -e OPENAI_API_KEY=sk-... \
  -e FRONTEND_USER=admin -e FRONTEND_PASSWORD=$(openssl rand -hex 12) \
  -v agent-server-data:/data \
  --restart unless-stopped \
  agent-server
```

The playground is at `http://localhost:3947`, and the API is on the same address. Inside the container nginx stays on `8080`; `127.0.0.1:3947` keeps the port on this machine, for a reverse proxy with https (Caddy, nginx, Traefik) in front of it. To publish it directly, use `-p 3947:8080`, with a strong `FRONTEND_PASSWORD`.

### Routes

| Path | Goes to | Authentication |
| --- | --- | --- |
| `/` (pages) | playground | login page, when `FRONTEND_USER` and `FRONTEND_PASSWORD` are set |
| `/api/*` | backend, called by the playground | login session; nginx adds the playground's key |
| `/v1/*` | backend (OpenAI-compatible API) | the client's `Authorization: Bearer <key>` |
| any request with `Authorization: Bearer ...` (`/chat`, `/tools`, `/audit/events`...) | backend, unchanged | the client's key |
| `/health` | backend | open |
| `/version` | backend: version and build time | the client's key |
| `/healthz` | nginx only | open |

So clients use the same URLs as on a standalone backend: `https://<host>/v1` for an OpenAI SDK, and `https://<host>/chat` for the sync API.

To check which version is deployed, open the playground's menu (version and build time at the bottom) or call `GET /version` with a key. See [Which version is running](guide/running.md#which-version-is-running).

### Variables

Every backend variable from the [configuration guide](guide/configuration.md#general-settings) works. The ones specific to this image:

| Variable | Default | Use |
| --- | --- | --- |
| `PORT` | `8080` | public port (nginx); platforms such as Railway set it |
| `BACKEND_PORT` | `8081` | internal port of the backend; change it only if it clashes with `PORT` |
| `AGENT_API_KEYS` | (empty) | keys for **external clients** (SDK, n8n, Node-RED), comma-separated; random text of at least 24 characters (`openssl rand -hex 24`). The playground does not need one |
| playground key | generated in memory at each start | key the playground's proxy uses; it is added to the accepted keys and marked as the playground's (`AGENT_PLAYGROUND_KEY`) automatically, is never written to `/data` and never leaves the container. `AGENT_API_KEY` from older setups is ignored with a warning |
| `FRONTEND_USER` / `FRONTEND_PASSWORD` | (empty) | login page of the playground. **Set both before exposing the container**: anyone who opens the playground can read, change and delete every assistant |
| `AGENT_DATA_DIR` | `/data` | where `assistants.json`, `tools.json`, `channels.json` and the generated `secrets.key` are saved. Back up the whole directory: the key goes with the encrypted bot tokens |
| `AGENT_SECRETS_KEY` | generated in `/data/secrets.key` with the first secret | key of the channel tokens and of the other [stored secrets](guide/configuration.md#keys). Set it (with the content of `secrets.key`) when `/data` does not persist, or to keep it out of the backups |
| `JAVA_OPTS` | `-XX:MaxRAMPercentage=60` | JVM options; the rest of the memory is left to nginx and the OS |

The image runs as a non-root user (uid `10001`) and ships no `.env`: settings come from environment variables only.

### What is kept in `/data`

With the default `AGENT_STORE=memory`:

- **kept** in `/data`: assistants (`assistants.json`), tools (`tools.json`), flows and their connections (`flows.json`, `flow-connections.json`), MCP servers (`mcp-servers.json`), provider keys saved in the playground (`provider-keys.json`) and channels (`channels.json`), with the tokens and secrets encrypted with `AGENT_SECRETS_KEY` or, without it, with the key generated in `secrets.key`;
- **lost on every restart or redeploy**: threads, messages, runs and the audit trail (the last 1,000 events are kept in memory). Clients get 404 for an old thread and start a new one.

If conversations must survive restarts, use [PostgreSQL](#with-postgresql).

Backup: copy the volume while the container is running, e.g. `docker run --rm -v agent-server-data:/data -v "$PWD":/backup alpine tar czf /backup/agent-server-data.tgz -C /data .`.

### The repository's compose on another machine

The repository's `docker-compose.yml` publishes the playground (`3947`) and the API (`8947`) on `127.0.0.1` only. Opened from another machine, by its IP, it does not answer. To reach it, either put a reverse proxy on the same machine, or set `AGENT_BIND=0.0.0.0` in `.env` after changing `FRONTEND_PASSWORD` (the default `admin` would be open to the whole network).

---

## With PostgreSQL

With `AGENT_STORE=postgres` and `DATABASE_URL`, **everything** goes to PostgreSQL: assistants, tools, threads, messages, runs and the audit trail. A restart or redeploy keeps every conversation. Tables are created by Flyway at startup. See [Storage](guide/configuration.md#storage) for what happens to runs that were in progress during a restart.

`DATABASE_URL` takes `postgresql://user:password@host:port/db` or `jdbc:postgresql://...`. Query parameters pass through to the JDBC driver, e.g. `?sslmode=require` for managed databases. The password is never logged.

**Moving from `/data` to PostgreSQL:** on the first start against an empty database, `assistants.json`, `tools.json`, the flows, their connections and the provider keys saved in the playground from `AGENT_DATA_DIR` are imported with the same ids, so the `assistant_id` in existing clients keeps working. Keep the `/data` volume mounted on that first start. The secrets and the provider keys come over still encrypted: keep the same secrets key (`secrets.key` in `/data`, or `AGENT_SECRETS_KEY`). After that, `/data` is no longer used.

### PostgreSQL next to the container

A `docker-compose.yml` on the server, for example:

```yaml
services:
  agent-server:
    image: agent-server        # built with: docker build -t agent-server .
    restart: unless-stopped
    ports: ["127.0.0.1:3947:8080"]   # reverse proxy in front; "3947:8080" publishes it directly
    environment:
      AGENT_STORE: postgres
      DATABASE_URL: postgresql://agent:${POSTGRES_PASSWORD}@postgres:5432/agent
      OPENAI_API_KEY: ${OPENAI_API_KEY}
      AGENT_API_KEYS: ${AGENT_API_KEYS}
      FRONTEND_USER: ${FRONTEND_USER}
      FRONTEND_PASSWORD: ${FRONTEND_PASSWORD}
    volumes: [agent-server-data:/data]
    depends_on:
      postgres: {condition: service_healthy}

  postgres:
    image: pgvector/pgvector:pg17
    restart: unless-stopped
    environment:
      POSTGRES_USER: agent
      POSTGRES_PASSWORD: ${POSTGRES_PASSWORD}
      POSTGRES_DB: agent
    volumes: [agent-server-pg:/var/lib/postgresql/data]
    healthcheck:
      test: ["CMD-SHELL", "pg_isready -U agent -d agent"]
      interval: 5s
      retries: 10

volumes:
  agent-server-data:
  agent-server-pg:
```

The database has no published port: only the container on the same network reaches it.

### Your own PostgreSQL server

The simplest is a database of its own: Agent Server then uses its `public` schema and touches no other database on the server. To share one database with other systems, give it a schema instead: see [A shared database](#a-shared-database-one-schema-for-agent-server). As a superuser on your server:

```sql
CREATE USER agent WITH PASSWORD '<strong password>';
CREATE DATABASE agent OWNER agent;
```

Then start the container with:

```bash
-e AGENT_STORE=postgres \
-e DATABASE_URL='postgresql://agent:<password>@db.example.com:5432/agent?sslmode=require'
```

- **Version:** tested with PostgreSQL 17. The tables use plain SQL and `json`, so any supported version should work.
- **pgvector:** needed only by the [knowledge bases](guide/knowledge-bases.md). The server creates the `vector` extension when it can; otherwise an administrator runs `CREATE EXTENSION vector;` and restarts the server.
- **Network:** the container must reach the server's port. Keep the database private, because it holds conversations and prompts.
- **Permissions:** the owner of the database is enough, since Flyway creates and changes the tables at startup.
- **Database down:** the server does not start; while running, routes that need it answer 503 and `GET /health` stays up.

### A shared database: one schema for Agent Server

To keep one database, such as the company's, Agent Server gets a schema of its own. It does not create the schema: the DBA does, once, and no superuser or extension is needed afterwards.

```sql
CREATE ROLE agent_user LOGIN PASSWORD '<strong password>';
CREATE SCHEMA agent AUTHORIZATION agent_user;
```

Then point `DATABASE_URL` at the schema with `currentSchema`:

```bash
-e AGENT_STORE=postgres \
-e DATABASE_URL='postgresql://agent_user:<password>@db.example.com:5432/company?currentSchema=agent&sslmode=require' \
-e AGENT_SECRETS_KEY='<32 bytes in base64: openssl rand -base64 32>'
```

- **Every table goes to `agent`**, the Flyway history included (`agent.flyway_schema_history`). The other schemas are not read nor changed, so the company's tables can have the same names as Agent Server's (`messages`, `tools`, `runs`...).
- **Without `currentSchema`** the server does not start: Flyway finds the company's tables in `public` and stops with `Found non-empty schema(s) "public" but no schema history table`, before creating anything.
- **A schema that does not exist** also stops the start, with `permission denied for database`: Flyway tries to create it and the user may not.
- **`agent_user` needs no rights on `public`** nor on any other schema.
- **`AGENT_SECRETS_KEY`:** the data is in the database, but the key that encrypts the channel tokens, the flow connection secrets, the MCP credentials and the provider keys saved in the playground is a file in the container (`secrets.key`). Set it, so a new container still reads them. When the playground runs as another service, it also needs a key of its own in `AGENT_API_KEYS` and `AGENT_PLAYGROUND_KEY` ([Two services](#two-services-the-api-alone-or-with-the-playground)).

Tested with PostgreSQL 16: a company table `public.messages` stayed untouched while the 15 tables of Agent Server were created in `agent`.

---

## Railway

The local ports (`3947` and `8947`) do not apply here: Railway sets `PORT`, and the images listen on it.

**Single image:** one service from this repository, root directory `/`. The root [`railway.json`](../railway.json) tells Railway to build the root `Dockerfile` (not to guess the build), to check `/health` and to restart on failure.

- Variables: the provider key, `FRONTEND_USER` and `FRONTEND_PASSWORD`, and `AGENT_API_KEYS` for programs that call the API; Telegram channels need nothing else, since the key of their tokens is generated in `/data/secrets.key`.
- Add a **volume** mounted at `/data`. Railway mounts volumes as root, so also set `RAILWAY_RUN_UID=0`: the container then starts as root, hands `/data` to its own user and runs the backend and nginx as that user.
- Health check path: `/health`.

**With PostgreSQL:** add a PostgreSQL service and set `AGENT_STORE=postgres` and `DATABASE_URL=${{Postgres.DATABASE_URL}}` on the Agent Server service; then the volume is optional (only for the first import from `/data`). Without a volume, set `AGENT_SECRETS_KEY` (32 random bytes in base64, always the same): a key generated in the container is lost at each deploy, and every channel token, connection secret, MCP credential and saved provider key would have to be typed again.

Keep one replica (see below).

### PostgreSQL with pgvector on Railway

Railway's default PostgreSQL has no `pgvector`. Everything else works on it, but **Knowledge** stays unavailable. To use the [knowledge bases](guide/knowledge-bases.md), run the database from the pgvector image:

1. Add a service from the Docker image `pgvector/pgvector:pg18`, named for example `pgvector`, with no public domain.
2. Mount a volume at `/var/lib/postgresql` (the path of version 18; up to 17 it is `/var/lib/postgresql/data`).
3. Set `POSTGRES_USER`, `POSTGRES_PASSWORD` (long and random) and `POSTGRES_DB` on it.
4. On the Agent Server service, set `DATABASE_URL=postgresql://<user>:<password>@pgvector.railway.internal:5432/<database>`.

The server creates the extension when it starts, and **Knowledge** says whether something is missing. To move from an existing database, make a backup and copy the data with `pg_dump` and `psql` before changing `DATABASE_URL`. These steps were not tested on Railway yet: the project's tests use version 17 of the image.

### Two services: the API alone, or with the playground

The backend image (`backend/Dockerfile`, root directory `backend`) accepts only `AGENT_API_KEYS`: `AGENT_PLAYGROUND_KEY_GENERATE` is `false` in it, so it never creates a key that no one asked for.

**API only** (programs, no playground):

- Backend: the provider key, `AGENT_API_KEYS` with one key per program, and the storage (`AGENT_STORE=postgres` and `DATABASE_URL`, or a volume at `/app/data`).
- No `FRONTEND_USER` or `FRONTEND_PASSWORD`: there is no login page to protect.

**API with the playground in another service** (`frontend/Dockerfile`, root directory `frontend`). Railway mounts a volume in one service only, so the frontend cannot read a key file of the backend: it gets the key by a variable.

1. Create a key only for the playground (`openssl rand -hex 24`). Do not reuse a program's key: the two would mix in the audit trail, and revoking one would cut the other.
2. Backend: add it to `AGENT_API_KEYS` (`AGENT_API_KEYS=<program key>,<playground key>`) and set `AGENT_PLAYGROUND_KEY=<playground key>`. On the backend this variable only marks which key of the list is the playground's, so its runs show under Channels › **Playground** and **Settings** can show the key; it adds no accepted key.
3. Frontend: `AGENT_PLAYGROUND_KEY=<playground key>` and `BACKEND_URL` with the backend's private address (`http://<backend service>.railway.internal:8080`).
4. Both: the same `FRONTEND_USER` and `FRONTEND_PASSWORD`, since the backend checks the login.

**Moving an older deploy:** on the backend, add the old `AGENT_API_KEY` value to `AGENT_API_KEYS`, set it as `AGENT_PLAYGROUND_KEY` and remove `AGENT_API_KEY`; on the frontend, rename `AGENT_API_KEY` to `AGENT_PLAYGROUND_KEY`. Until then the playground gets 401, and both logs warn about the old name. Programs that call the API are not affected.

### Template (MVP)

A Railway template with two services gives a working install in one click: **Agent Server** (this repository, root `/`) and **Postgres** (Railway's PostgreSQL, without [pgvector](#postgresql-with-pgvector-on-railway): the knowledge bases stay unavailable). Conversations survive redeploys, and the volume keeps the key of the encrypted bot tokens.

| Variable | Value in the template | Note |
| --- | --- | --- |
| `OPENAI_API_KEY` | asked at deploy | or the key of another provider (`OPENROUTER_API_KEY`, `ANTHROPIC_API_KEY`...) with `AGENT_LLM_DEFAULT` |
| `AGENT_LLM_DEFAULT` | `openai:gpt-5.4-mini` | default model, `provider:model` |
| `FRONTEND_USER` | `admin` | user of the playground's login page |
| `FRONTEND_PASSWORD` | `${{secret(24)}}` | generated; shown in the service's variables |
| `AGENT_API_KEYS` | `${{secret(48)}}` | key for programs that call the API (SDK, n8n, Node-RED) |
| `AGENT_STORE` | `postgres` | |
| `DATABASE_URL` | `${{Postgres.DATABASE_URL}}` | the database service must be named `Postgres` |
| `RAILWAY_RUN_UID` | `0` | the volume is mounted as root; the container hands it to its own user |

- Volume of the Agent Server service: mounted at `/data`. It keeps `secrets.key` (the key of the bot tokens), so `AGENT_SECRETS_KEY` is not needed.
- Public domain only on the Agent Server service, on port `8080` (the `PORT` Railway injects).
- `${{secret(n)}}` is Railway's template function for random values: check it in the template editor before publishing.
- Enable the PostgreSQL backups: the database is the only part a `git push` does not rebuild.

---

## Scaling

### Today: one instance

Run **exactly one instance**, with either store. The lock per thread, the run worker and the cancel flags live in the process memory. Two instances behind a load balancer would run the same thread twice, and a cancel sent to one would not reach a run on the other.

### Vertical: the way to grow now

Give the one instance more CPU and memory:

- **Memory:** the JVM takes `MaxRAMPercentage` of the container's memory (60% in the single image, 75% in `backend/Dockerfile`). Most of the time is spent waiting for the model, so 512 MB to 1 GB is enough to start.
- **Concurrency:** requests run on virtual threads, so many simultaneous conversations don't need more threads or CPU. The real limits are the provider's rate limits (429 shows up as `rate_limit_exceeded`) and its latency.
- **Signs that it's time:** latency in `/audit/events` growing while the provider's latency stays the same, or memory close to the limit.

### Separating frontend and backend

To put the playground on another host or domain, or to restart the backend without the playground, use the two images of [`docker-compose.yml`](../docker-compose.yml) (`backend/Dockerfile` and `frontend/Dockerfile`). The data is the same, so the switch only needs the same `/data` volume or the same `DATABASE_URL`, plus a key only for the playground in both services ([Two services](#two-services-the-api-alone-or-with-the-playground)).

### Horizontal: not supported yet

Several instances need PostgreSQL plus three changes in the backend, which are on the roadmap:

1. the lock per thread in the database (row lock or advisory lock) instead of in memory;
2. the run queue in the database (`SELECT ... FOR UPDATE SKIP LOCKED`), so any instance picks up a queued run;
3. cancel flags and run expiration read from the database.

Until then, more replicas give wrong results, not more capacity.
