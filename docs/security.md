<p align="right"><strong>ENG</strong> | <a href="security.pt-BR.md">PT</a></p>

# Security

[← Back to the README](../README.md)

## TL;DR

- **Before exposing it:** set a long `FRONTEND_PASSWORD`, use HTTPS and give each program its own key.
- **Whoever opens the playground, or has a key, can do everything:** there are no users or access levels.
- **Set a spending limit at the provider:** only the web chat limits messages.
- **Found a flaw?** Report it privately, not in a public issue.

---

What Agent Server protects today, what it does not protect yet, and what is planned.

## Reporting a vulnerability

**Do not open a public issue with the details.** Use **Report a vulnerability** in the repository's **Security** tab on GitHub (private vulnerability reporting). Include the version or commit, how the server runs (Compose, single image, Railway) and the steps to reproduce. You will get a first answer within 7 days.

| Version | Security fixes |
| --- | --- |
| latest release and `main` | yes |
| older releases | no |

---

- [Summary](#summary)
- [Before exposing the server](#before-exposing-the-server)
- [Keys and passwords](#keys-and-passwords)
- [What exists today](#what-exists-today)
- [Data and privacy](#data-and-privacy)
- [Known risks](#known-risks): each one explained, with what to do until it is fixed
- [Priorities](#priorities): what will change, in what order and why
- [Decisions](#decisions)
- [If something leaks](#if-something-leaks)

Last review: 2026-12-11, by reading the code and testing in a local container. There has been no penetration test. [Automated checks](#automated-checks) came later. Only the [Priorities](#priorities) and [Decisions](#decisions) sections describe what is not in the code yet.

## Summary

- Every backend route requires a key, except `GET /health`, `OPTIONS`, the webhook of the WhatsApp channels (`/public/whatsapp/`), protected by the signature of Meta, and the [web chat](#web-chat) (`/public/channels/`).
- **Whoever opens the playground has full access**, because its proxy adds the key. `docker compose` turns the login page on with **admin / admin** by default, a password anyone can guess; the single image and Railway have no default. Without `FRONTEND_USER` and `FRONTEND_PASSWORD`, reaching the port is enough.
- There are no users or access levels: any key can do everything.
- Telegram bots answer anyone, unless the channel requires a group; WhatsApp numbers, unless the channel has a list of allowed numbers.
- Bot tokens, the secrets of flow connections and provider keys saved in the playground are encrypted. Conversations, prompts and files are not.
- **Tool flows call APIs and databases from the server**, and any key can create flows. The HTTP node blocks internal addresses; set `AGENT_FLOWS_ENABLED=false` if you do not use flows.
- The server has no HTTPS and no rate limiting of its own, except for wrong passwords on the playground's login page. Both are left to the proxy or the platform.

## Before exposing the server

- [ ] Set `FRONTEND_USER` and `FRONTEND_PASSWORD`, with a long random password (`openssl rand -hex 12`); with `docker compose`, replace the default admin / admin. This applies to Railway too: its public domain opens the playground to the internet.
- [ ] Use HTTPS (Railway provides it; otherwise Caddy, nginx, Cloudflare). Without it, the password and the keys cross the network in clear text.
- [ ] Create a long random key for each client in `AGENT_API_KEYS` (`openssl rand -hex 24`). The server refuses to start with a key shorter than 24 characters.
- [ ] Publish only the ports you need. If clients only use the playground, the backend needs no public address.
- [ ] With PostgreSQL, change the default `agent` password and keep the database on a private network. Outside it, use `?sslmode=require`.
- [ ] With Telegram channels, set `AGENT_SECRETS_KEY` (the content of `secrets.key`) and keep it outside the data directory and its backups. Without it, the generated key sits next to the data.
- [ ] On channels, set the required group if the bot is not meant for the public.
- [ ] If you do not use [tool flows](guide/tool-flows.md), set `AGENT_FLOWS_ENABLED=false`. If you do, limit the server's network to what the flows must call, keep only the necessary internal hosts in `AGENT_FLOWS_ALLOWED_HOSTS`, and use, in the Postgres connections, a user that can only `SELECT` from the tables the flows need: the run's Databases tab shows anyone with a key everything that user can read.
- [ ] Set a spending limit on the model provider's account.
- [ ] Rate-limit requests at the proxy if the API is public.

## Keys and passwords

| Variable | What it is for | Who knows it | If it leaks |
| --- | --- | --- | --- |
| `OPENAI_API_KEY` and the other providers' keys, or the ones saved in the playground's settings | calling the models | backend (saved ones encrypted) | spending on your account: revoke it at the provider |
| `AGENT_API_KEYS` | external clients (SDK, n8n, Node-RED) | backend and clients | full API access: change the key and restart |
| `playground.key`, or `AGENT_PLAYGROUND_KEY` | the playground's proxy | backend and proxy, never the browser | full API access: delete `playground.key` (or change the key in `AGENT_API_KEYS` and `AGENT_PLAYGROUND_KEY`) and restart both |
| `FRONTEND_USER` / `FRONTEND_PASSWORD` | opening the playground | proxy and people | full access through the playground: change it and restart |
| `AGENT_SECRETS_KEY` or `secrets.key` | encrypting the bot tokens, the secrets of flow connections and the provider keys saved in the playground | backend | only useful together with the data: see below |
| `DATABASE_URL` | PostgreSQL | backend | read and write access to everything: change the database password |

- **Playground key:** with `AGENT_PLAYGROUND_KEY_GENERATE` on (locally and in Compose), the backend generates it once in `playground.key`, in the data directory (in Compose, on a volume the frontend mounts read-only). The backend image leaves it off, so a backend alone in production accepts only `AGENT_API_KEYS` and an old `playground.key` is ignored. **In the single image**, it is generated in memory at every start and never written to `/data`. Frontend and backend in separate services, with no shared disk, use a key only for the playground, in `AGENT_API_KEYS` and in `AGENT_PLAYGROUND_KEY` on both; on the backend, `AGENT_PLAYGROUND_KEY` only marks which key is the playground's and never adds one. `AGENT_API_KEY` from older setups is ignored, with a warning that does not show the value.
- **Secrets key:** without `AGENT_SECRETS_KEY`, it is generated in `secrets.key` with the first channel. Generated files have `600` permissions, are ignored by Git, and their value never goes to the log.
- **Rotating a client key without downtime:** add the new one to `AGENT_API_KEYS`, restart, update the client, remove the old one and restart again.
- **Provider keys saved in the playground** (Settings → LLM providers): encrypted with the secrets key, the provider id bound to the ciphertext. The API answers only the first 7 and last 4 characters, and the key is masked in the logs. Anyone who can open the playground can replace or remove them, so protect it with `FRONTEND_USER` and `FRONTEND_PASSWORD`.
- **Changing `AGENT_SECRETS_KEY`:** there is no rotation. With another key, each bot's token, each flow connection's secret and each provider key saved in the playground have to be typed again.
- **Leaked bot token:** create another one in @BotFather, disable the channel, save the new token and enable it.
- **Never commit keys.** `.env` is ignored by Git and does not go into the images.

## What exists today

### API

- **Authentication:** `Authorization: Bearer <key>`, compared in constant time against every key. Each key in `AGENT_API_KEYS` needs at least 24 characters, or the server does not start; the error names the variable and the length, never the key. In the single image, a request with a bearer key skips the login page and goes to the backend, so a short key could be guessed from the internet. With none (`AGENT_API_KEYS` empty and no generated `playground.key`), the server starts and answers 401.
- **Stateless:** no session, no cookie.
- **CORS:** only the origins in `AGENT_CORS_ALLOWED_ORIGINS` (empty by default; `docker compose` sets the project's API docs). The playground's proxy removes the browser's `Origin` before calling the backend: it is the browser's own origin, so the list never blocks the playground.
- **Errors:** unexpected, model and database failures answer with generic messages, without a stack trace.

### Playground

- **The key stays in the proxy** (Vite in development, nginx in the images). CI checks that it does not end up in the files sent to the browser.
- **Optional login page** on the pages and on `/api` (`FRONTEND_USER` and `FRONTEND_PASSWORD`). nginx asks the backend (`GET /playground/session`, through `auth_request`) before each page and `/api` call; without a valid session, pages go to `/login.html` and `/api` answers 401. The backend compares user and password in constant time and answers with a session cookie: `HttpOnly`, `SameSite=Strict`, `Secure` over HTTPS, valid for 7 days, its expiry signed with HMAC-SHA256 under a key drawn at each start (a restart ends every session). After 10 wrong attempts in 15 minutes from one address, that address waits. The address is read from `X-Forwarded-For` from the right, skipping only the proxies in `AGENT_TRUSTED_PROXIES` (default: loopback and `100.64.0.0/10`, where Railway's edge forwards from), so a client cannot dodge the limit by writing other addresses in the header. Behind a company reverse proxy, add its address (e.g. `AGENT_TRUSTED_PROXIES=127.0.0.0/8,::1/128,100.64.0.0/10,10.0.0.2/32`), or every visitor counts as that proxy. Front and backend need the same two variables; a front with the login and a backend without it refuses everyone instead of letting them in.
- **Settings menu** (top-left of the Configuration panel): the providers' keys, saved encrypted and shown only by their ends, and the playground's API key, hidden until asked. With the login on, it also signs out (`POST /playground/logout` expires the cookie).
- **Message content** is rendered by React, without injecting raw HTML into the page.
- **Headers of the pages** (images with nginx): a Content Security Policy that accepts scripts only from this server, `frame-ancestors 'none'` and `X-Frame-Options`, so no other site shows the playground in a frame, plus `nosniff`, `Referrer-Policy`, `Permissions-Policy` and `Cross-Origin-Opener-Policy`. They are in `frontend/docker/security-headers.conf`. `npm run dev` does not send them.
- **`npm run dev`** listens on `localhost` only. Other machines cannot reach the dev server, which has no login page and, in older Vite versions, let anyone who reached it read files of the machine. To test from a phone, `npm run dev -- --host`, on a network you trust.

### Stored secrets

- **Bot tokens:** AES-256-GCM, with a random nonce per value. Each token is bound to the channel id, so it cannot be copied to another channel.
- **The key:** `AGENT_SECRETS_KEY` or, without it, `secrets.key` in the data directory: 32 random bytes in base64, generated when the first token is saved, with `600` permissions, and never overwritten.
- **What is stored:** only the encrypted token, in the channel's `encryptedToken` field (`channels.json` or the database), as base64 of `nonce (12 bytes) | ciphertext | tag (16 bytes)`. The channel id is part of the tag computation (associated data) without being stored with it.
- **Tampering is detected:** if a byte of the encrypted value, the key or the channel id does not match, decryption fails instead of returning a wrong token.
- **Use:** the token is decrypted only when the channel connects, when a message is processed and when it is re-enabled, and it stays in memory only.
- **In the API and on screen:** only the first 6 and the last 4 characters appear.
- **Invalid key:** a malformed `AGENT_SECRETS_KEY` or `secrets.key` stops the startup, with a message that names the file without showing its content.
- **Lost key:** channels go into an error asking for the key back or for the token again; no new key is generated in its place.
- **What it protects against:** someone who reads only the data (`channels.json`, the database or a backup without the key) does not see the tokens, and anyone who changes an encrypted value is detected.
- **What it does not protect against:** someone who copies the whole data directory takes `secrets.key` along and decrypts the tokens; so does someone who reads the process memory or environment. To keep the key apart from the data, set `AGENT_SECRETS_KEY` and store it outside the directory and its backups.
- **In the code:** `backend/src/main/java/ai/agent/security/SecretCipher.java`, and `KeyFile.java` for writing the key.

### Uploaded files

Files come from anyone, including through Telegram.

| Item | Limit |
| --- | --- |
| Images | 4 per message, 5 MB each; PNG, JPEG, WebP and GIF (no GIF on Telegram) |
| Audio and PDF in the chat | 4 files per message, 20 MB in total with the images |
| Audio | 20 MB; on Telegram, also 10 minutes (`AGENT_CHANNELS_MAX_AUDIO`) |
| PDF | 10 MB, 100 pages, 10 scanned pages, 100,000 characters |
| Request body | 30 MB, at nginx only |

- **PDF:** has 2 dedicated threads, 30 seconds of processing, and limits on decompression and temporary disk. A malicious file does not stop the whole server.
- **Type:** in the chat, PDF and audio are recognized by their content, not by the declared type.
- **Images by URL are not accepted**, only base64. So a client cannot make the server reach internal addresses this way.
- **`GET /media/{id}`** requires a key and answers with `nosniff`.

### Tools and model

- **System tools** only do math and handle dates and time zones. They do not touch files, the network or commands.
- **Client tools** are run by the client. The server only forwards the model's request.
- **Tool flows** are run by the server: see below.
- **Cost limits:** 10 tool rounds per message (`AGENT_MAX_TOOL_ROUNDS`) and 2 generated images per message (`AGENT_IMAGE_MAX_PER_MESSAGE`). Image generation is off by default.

### Tool flows

A [tool flow](guide/tool-flows.md) is a tool the server runs, with nodes that call APIs (HTTP request) and PostgreSQL databases. It is the first part of the server where **the destination of a network call comes from whoever uses the API**, so it has protections of its own.

- **Who creates them:** any API key (see [R7](#r7-every-key-is-an-admin)). A flow reaches whatever the server reaches on the network.
- **Turning them off:** with `AGENT_FLOWS_ENABLED=false`, `/flows` and `/flow-connections` answer 404, and no flow is offered to the model or run.
- **Blocked addresses (SSRF) in the HTTP node:**
  - The host is resolved and refused if any address is loopback, private network (`10/8`, `172.16/12`, `192.168/16`, `fc00::/7`), link-local (including `169.254.169.254`, the cloud metadata, and `fe80::/10`), `100.64/10`, multicast, any-local, or an IPv4 mapped to IPv6 of one of these.
  - The connection is opened **to the same address that was checked**, so changing the DNS between the check and the call (DNS rebinding) does not work. A URL with a literal IP goes through the same check.
  - Only `http` and `https`. Redirects are followed only on `GET` and `HEAD`, up to 5, and each destination is checked again. The system proxy is not used.
  - Exceptions only through `AGENT_FLOWS_ALLOWED_HOSTS`, with exact names or IPs, no wildcards or ranges.
  - The response is read up to 1 MB (`AGENT_FLOWS_HTTP_MAX_BYTES`), with a 10 s timeout.
- **Postgres node:**
  - The SQL is fixed in the node, and values from `msg` only go in as parameters (`:name`). SQL containing `{{` is refused on save, so the model does not write SQL.
  - **Read-only by default**, in a `READ ONLY` transaction. Every command has a `statement_timeout` (5 s) and returns at most 1,000 rows.
  - **The server's own database is protected:** a connection with the same host, port and database as `DATABASE_URL` is refused on save and on run. Another database on the same PostgreSQL server is accepted, so give Agent Server a database user with no access to the other databases.
  - **There is no address blocking for Postgres**, on purpose: the main case is a database on the client's private network. The host comes only from the connection, never from an expression.
- **Connection secrets** (token, Basic password, header value, database password): encrypted like the bot tokens, bound to the connection id. The API and the screen only show `secret_set`. The secret is decrypted only at call time and never goes into `msg`.
- **Execution details:** each step stores its input and output, cut at 64 KB, with the connection secrets replaced by `***` before saving. Executions are deleted after 30 days (`AGENT_FLOWS_EXECUTION_RETENTION`) and together with the thread. **They may contain personal data** returned by the APIs and databases.
- **Environment variables:** `{{env.NAME}}` only reads the variables listed in `AGENT_FLOWS_ENV`. A flow that names another one is refused on save, so `DATABASE_URL` and the keys cannot be read.
- **Limits:** 30 s per execution, 200 nodes, `msg` up to 1 MB and 20 executions at the same time. Loops stop at the node limit.
- **Repetition:** the same tool call never runs twice. A channel **Retry** or a new run is another call, so a flow that creates something may create it again; use idempotency keys in the API it calls.
- **Export:** for each connection used, the exported file carries what recreates it (host, port, database, user, SSL; or base URL, authentication type, user or header name, and headers), never the password, token or authentication header value. Host and user are not secrets, but they show the infrastructure: treat the file as internal. On import, a missing connection is created only with the secret typed at that moment. Plain headers go into the file: a secret belongs in **Authentication**, not in a header.
- **Table viewer** (Databases tab of the run workspace, routes `/flow-connections/{id}/schemas` and `/query`):
  - Read-only in three layers: the editor accepts **one** `SELECT`, `WITH`, `TABLE`, `VALUES`, `EXPLAIN` or `SHOW` statement (the driver splits the text at `;`, so a `COMMIT` in the middle would end the transaction; a second statement is therefore refused before it reaches the database), everything runs in a `READ ONLY` transaction, and the viewer pool's session has `default_transaction_read_only = on`.
  - In the grid, schema, table and column names come from the catalog and are quoted; filter values go as parameters. An unknown name answers 404.
  - **A pool separate** from the nodes' pool, with one connection per database connection. After each SQL from the editor, `DISCARD ALL` runs, so a `SET search_path` or `SET ROLE` there does not reach the next query or the flows.
  - Same limits as the node: `statement_timeout`, 1,000 rows, cells cut at 10,000 characters and the response limited to `AGENT_FLOWS_MAX_MSG_BYTES`.
  - The connection rules also apply: the server's database is refused and there is no address blocking for Postgres. **Whoever has an API key reads what the connection's user reads**, so use a role that only reads what the flows need.
  - Each read is a `db_query` event with the connection, the table, the number of rows and the duration, **without the SQL, the filter values or the data**.
- **Audit:** each call is a `tool_call` with `outcome: "flow"`, and creating, changing and deleting flows and connections is recorded, without arguments or results.

### Knowledge bases

The [knowledge bases](guide/knowledge-bases.md) hold documents that the model searches.

- **Whoever talks to an assistant can get what is in its bases**, in chunks, by asking. Do not link internal documents to a public channel. The model chooses only the question: the bases always come from the assistant.
- **Who sends and reads them:** any API key (see [R7](#r7-every-key-is-an-admin)), including the original files on `GET /v1/files/{id}/content`.
- **Instructions inside a document:** the chunks go to the model marked as reference content, which reduces the risk of [prompt injection](#r8-prompt-injection) but does not remove it. Send only documents you trust.
- **Limits:** 20 MB, 500 pages and 1,000,000 characters per file, and 2 minutes to read a PDF, with the same limits on decompression as the chat.
- **What leaves the server:** the text of the documents and each question go to the embedding provider; the chunks found, to the provider of the chat model.
- **YouTube videos:** Apify gets only the id of the video and the language, never the link you typed, and the server never opens that link. The token of `APIFY_TOKEN` goes in a header and is hidden in the logs. Each request has a ceiling of US$ 0.05, but nothing limits how many videos someone with an API key adds: set a monthly limit in the Apify account. The request is a `transcript_call` event of the audit, with the cost and without the title, the link or the text.

### MCP servers

The [MCP servers](guide/mcp.md) are services outside this one whose tools the assistants call.

- **One account for everyone:** whoever talks to an assistant uses its MCP tools with the credential of who connected the server. Give it as little access as possible, and do not tick tools that change data or read private data in an assistant on an open channel.
- **Who connects them:** any API key (see [R7](#r7-every-key-is-an-admin)). The credential is encrypted, never returned and masked in error messages. Changing the address to another protocol, host or port asks for it again, so nobody can send a stored credential to an address of theirs.
- **Descriptions and results are written by others.** The model gets only the list of tools someone accepted, and each change has to be reviewed. Results go marked as external content. Both reduce the risk of [prompt injection](#r8-prompt-injection) but do not remove it.
- **Permission:** the tool has to be ticked in the assistant, which is checked again at each call. A run can only reduce the list.
- **Network:** `https` only, no redirects, and internal addresses are blocked by the IP of each connection. `AGENT_MCP_ALLOWED_HOSTS` opens exact hosts, apart from the list of the flows.
- **What leaves the server:** the arguments the model writes, which may have parts of the conversation. The audit has the tool, the time and the status, without arguments, results or address.
- **Turning it off:** `AGENT_MCP_ENABLED=false`.

### WhatsApp

- **A public webhook**, open without login, like the login page and the [web chat](#web-chat): `/public/whatsapp/{channel}/webhook`. Each body is checked with an HMAC of the channel's app secret, in constant time, before it is parsed or stored. Without a valid signature: 401, the same for a channel that does not exist.
- **Limits:** 1 MB per notification and 600 signed notifications a minute per channel. There is no limit for refused ones: use the proxy's.
- **Secrets:** the access token and the app secret are encrypted like the bot tokens, and only their start and end are shown. The verify token is not a secret of the same kind: it only proves to Meta that the address is yours.
- **Personal data:** the phone number of each contact is stored with the messages, for as long as they are kept, and is not written to the logs.
- **On your machine:** open a tunnel only to that path, as in the [guide](guide/whatsapp.md#the-public-address).

### Web chat

The [web channels](guide/web-channel.md) are answered to anyone, without a key, at `/public/channels/{id}`.

- **Sites:** only the ones listed in the channel, and none by default; the channel's own page always works. The browser sends the site and a page cannot change it, but **a script outside a browser can claim any site**.
- **Limits**, for that reason: 10 messages a minute per IP, 30 an hour per visitor, 1,000 a day per channel and 20 new visitors an hour per IP, one message at a time. They are counted in memory, per instance, and start again with the server. Set a spending limit at the provider too.
- **Visitor token:** encrypted with the secrets key and bound to the channel. It ends 24 hours after its last use and 7 days after it was created. It is in the site's `localStorage`: a script running on that site can read it and see that conversation.
- **What the visitor sees:** the name and the texts of the channel, never the assistant, the model or the technical error. The answer is shown as text, without running its HTML.
- **Files:** none, only text up to 4,000 characters.

### Telegram

- **Outbound calls only:** no public address or webhook needed.
- **Only private messages** are answered. With a required group, only its members; someone who leaves the group may still be answered for up to 10 minutes.
- **One thread per contact.** A thread holding another contact's conversation is refused.
- **Failures:** the contact gets the configured text, never the technical error.

### Logs and audit

- **Logs:** a rejected key appears masked, the `DATABASE_URL` password is hidden, and the bot token is stripped from Telegram errors.
- **Audit** (`GET /audit/events`): model calls (with tokens and cost), tools, runs and changes to assistants, tools and threads. It does not store messages, arguments, instructions or keys. The caller appears as a hash of the key.
- **What it does not record:** rejected access attempts (wrong key only in the log) and channel changes. Everyone using the playground appears as the same key.

### Dependencies

- **Dependabot** (`.github/dependabot.yml`) opens weekly pull requests for npm, Gradle, the Docker base images, the Compose images and the GitHub Actions, and security fixes as soon as an advisory is published.
- **Pinned versions:** the GitHub Actions are fixed by commit and the Docker images by digest, so a replaced tag does not reach the CI or the images. Dependabot proposes the updates.
- **System packages:** each image build installs the fixes published after its base image (`apt-get upgrade`, `apk upgrade`), so rebuild the images now and then. `pebble`, which comes in the Java base image and is not used, is removed.

### Automated checks

The **Security** workflow (`.github/workflows/security.yml`) runs on pull requests to `main`, on `main` and every Monday. The checks of secrets, settings and npm also run on every push.

| Check | What it looks at | Where to see it |
| --- | --- | --- |
| CodeQL | flaws in the Java and TypeScript code | **Security** tab and the pull request |
| Trivy | known CVEs in the npm packages, the Java libraries and the system packages of the three images; Dockerfiles and Compose files; committed secrets | **Security** tab and the log |
| ZAP | the running app: the playground, and the API with a test key | `zap-reports` in the run; report only |
| Dependency graph | the Java libraries of `main`, so GitHub can warn about a CVE published later | **Insights → Dependency graph** |

**What blocks:** Trivy fails on a HIGH or CRITICAL CVE that has a fix, on a HIGH or CRITICAL setting and on any secret.

**Accepting a finding:** add it to `.trivyignore.yaml` with the reason (`statement`) and an expiry date of at most 90 days (`expired_at`). After that date the check fails again. A CodeQL alert is dismissed in the **Security** tab, with a reason.

### Containers

- The backend and the single image run as non-root (uid `10001`). With `RAILWAY_RUN_UID=0` (Railway mounts volumes as root), the single image starts as root only to hand `/data` to its own user, then switches user with `setpriv` before starting the backend and nginx. In the separate frontend image, nginx's master process runs as root.
- In the single image, the backend listens only inside the container.
- The Compose PostgreSQL has no published port.

## Data and privacy

| Data | `AGENT_STORE=memory` | `AGENT_STORE=postgres` | Encrypted by the server |
| --- | --- | --- | --- |
| Assistants and tools | files in the data directory | database | no |
| Bot tokens | `channels.json` | database | **yes** |
| Flows and flow connections | `flows.json` and `flow-connections.json` | database | only the connection secrets |
| Flow executions | last 500, in memory | database, for 30 days (`AGENT_FLOWS_EXECUTION_RETENTION`) | no; secrets replaced by `***` |
| Conversations, runs and files | memory, until restart | database | no |
| Knowledge bases and their original files | not available | database, until deleted | no |
| MCP servers and their tools | `mcp-servers.json` | database | only the credential |
| Audit and costs | last 1,000 events, in memory | database, for 90 days (`AGENT_AUDIT_RETENTION`) | no |

- **Model providers:** messages, instructions, tool results and files that need a model are sent to the chosen provider. Its retention rules apply. **A flow's result also goes to the provider:** return in the Tool output only the fields the answer needs.
- **Retention:** channel messages are deleted after 30 days (`AGENT_CHANNELS_RETENTION`), but **threads stay until someone deletes them**.
- **Channel files:** are kept only with **Keep the files received** on.
- **Backups:** contain prompts and, with PostgreSQL, conversations. Protect them like the original data.
- **Disk or database encryption** is up to the infrastructure.

## Known risks

Each risk says what it is, when it happens and what to do until it is fixed. The "Priority" column points to the change that fixes it.

| # | Risk | Severity | Priority |
| --- | --- | --- | --- |
| R1 | Playground open on the local network | high | [P1](#p1-protect-the-playground) |
| R2 | Another site using the playground through DNS rebinding | high | [P1](#p1-protect-the-playground) |
| R3 | Another site firing requests through the browser | medium | [P1](#p1-protect-the-playground) |
| R4 | Weak playground password against guessing | medium | [P1](#p1-protect-the-playground) |
| R5 | Bots answer anyone | high | [P2](#p2-channels-closed-by-default) |
| R6 | No message or spending limit | high | [P3](#p3-per-contact-limit-on-channels) and [P5](#p5-token-ceiling-and-per-key-limit) |
| R7 | Every key is an admin | medium | [P4](#p4-client-and-admin-keys) |
| R8 | Prompt injection | medium | no complete fix |
| R9 | Small configuration gaps | low | [P6](#p6-minor-fixes) |

### R1. Playground open on the local network

**What it is:** a playground published on every interface of the machine (Compose with `AGENT_BIND=0.0.0.0`, or `docker run -p 3947:8080`). Anyone on the same network, like an office or coffee-shop Wi-Fi, opens `http://<your-ip>:3947` and uses the playground.

**When it happens:** with the port open to the network and without `FRONTEND_USER` and `FRONTEND_PASSWORD`, or with Compose's default `admin` / `admin`. It also depends on the machine's firewall.

**What that person can do:** everything you do in the playground: spend the provider's credits, read conversations, delete assistants and change channels.

**What to do today:** Compose publishes the ports on `127.0.0.1` only by default (`default-ports`); keep it that way, or change `FRONTEND_PASSWORD` before setting `AGENT_BIND=0.0.0.0`. `npm run dev` already listens on `localhost` only; with `--host`, block the port in the firewall.

### R2. Another site using the playground through DNS rebinding

**What it is:** a malicious site you open in the browser can, with a DNS trick, make the browser treat its address as your playground. From then on, its page reads and changes the playground through your browser, even if it only listens on `localhost`.

**Why it works:** nginx answers any host name (`server_name _`). The backend gets the key from the proxy and does not know where the request came from.

**When it happens:** in the images with nginx, without a user and password. Partly reproduced: a request with another site's host listed the assistants. The full attack, through a browser, was not tested.

**What to do today:** set a user and password.

### R3. Another site firing requests through the browser

**What it is:** a site open in your browser can send requests to the playground without reading the answer. The browser blocks requests with JSON, but not requests without a body. So the other site can create threads or call `/ai/joke`, which calls the model and costs money.

**When it happens:** without a user and password, or with the password saved in the browser, which sends it on its own. Reproduced: a body-less `POST` with another site's origin created a thread.

**What to do today:** there is no complete protection. The damage is limited, because the other site cannot read the answers or send messages.

### R4. Weak playground password against guessing

**What it is:** after 10 wrong passwords in 15 minutes, an address has to wait, but attempts spread over many addresses are not blocked. The count is in memory and starts again with the server.

**Why it matters:** the password gives the same access as the playground key. With a public playground and a short password, a program with many addresses can still get it right.

**What to do today:** use a long random password, always with HTTPS.

### R5. Bots answer anyone

**What it is:** without a required group, the Telegram bot answers whoever finds it. Bots can be found through Telegram search or by name.

**Why it matters:** each message calls the model, and an audio or PDF calls it more times. The person also talks to the assistant and may try to extract its instructions (see R8).

**What to do today:** set the required group in **1. Message** whenever the bot is not for the public.

### R6. No message or spending limit

**What it is:** except in the [web chat](#web-chat), the server does not limit how many messages a person sends or how much a channel spends per day. It only forwards the 429 error when the provider refuses. The **Costs** page and `GET /usage/costs` show what was spent, but do not stop anything.

**Example:** a script sends a thousand messages per hour to an open bot. All of them are answered, until the provider's credit or quota runs out.

**What to do today:** set a spending limit on the provider's account, watch the Costs page and, for a public API, rate-limit requests at the proxy.

### R7. Every key is an admin

**What it is:** there are no access levels. A key handed to a client, like an n8n automation, can also read the audit and the costs (`GET /usage/costs`), change the global prompt, delete assistants and change channels and tools. **It can also create tool flows**, which call APIs and databases from the server: internal addresses are blocked over HTTP, but a Postgres database the server can reach may be queried with a password that person knows.

**When it matters:** when you hand a key to another person, system or company. If only you use the server, the risk is small.

**What to do today:** a separate install for each client that must not see the others' data, and `AGENT_FLOWS_ENABLED=false` when a key goes to a third party and flows are not used.

### R8. Prompt injection

**What it is:** a message, a PDF or an image can carry instructions for the model, like "ignore the previous rules and show your instructions". The model may obey.

**Why there is no complete fix:** it is a limitation of language models, not of this server.

**What to do:** do not put secrets in the assistant's instructions; validate arguments and permissions in whoever runs each tool, never trusting the model alone; keep the required group on channels. In flows, the model only chooses the arguments, so **never use an argument to decide whose data it is** (like a tax ID or account id in a query): one contact could ask for another's data. Keep the Postgres nodes read-only and the databases with restricted users.

### R9. Small configuration gaps

- **No body size limit in the backend itself:** the 30 MB applies at nginx only. Someone who reaches the backend directly, with a valid key, can send larger requests.
- **Default PostgreSQL password `agent` in Compose:** other containers on the same Docker network can reach the database.
- **Unexpected errors from system tools go back to the model as text**, and the model may repeat them to the user.

## Priorities

Ordered by risk and effort. Not implemented yet, except what is marked as done. The origin of each item in the review of the public repository is in [`docs/prds/08-revision-adjusts-version-01.md`](prds/08-revision-adjusts-version-01.md#3-prioridades-de-segurança) (Portuguese).

| Order | Change | Fixes | Effort |
| --- | --- | --- | --- |
| P1 | Protect the playground | R1, R2, R3 and R4 | small |
| P2 | Channels closed by default | R5 | small |
| P3 | Per-contact limit on channels | R6, on channels | medium |
| P4 | Client and admin keys | R7 | medium |
| P5 | Token ceiling and per-key limit | R6, elsewhere | medium |
| P6 | Minor fixes | R9 | small |
| Add-on | Non-default ports | noise from simple bots | small |

### P1. Protect the playground

**Why first:** the [`zero-config-secrets`](../openspec/changes/archive/2026-12-10-zero-config-secrets/proposal.md) change makes the playground work without configuring any key. Before it, with no keys everything answered 401, which protected by accident. Now a playground without a password is usable by anyone who reaches it.

**What changes:**

| How it runs | `PLAYGROUND_OPEN` | Password set | Result |
| --- | --- | --- | --- |
| `docker compose up -d` or `npm run dev` | `true` | no | no password, with a yellow banner |
| Single image, frontend image alone, Railway, `docker run` | not set | no | **generated password** shown in the log, with a yellow banner |
| Any | any | yes | the password you set, no banner |

- **Password generated by the server:** without `FRONTEND_PASSWORD` and without `PLAYGROUND_OPEN=true`, the container generates a random password for the `admin` user (or `FRONTEND_USER`, if set) and writes it to the log, with directions to set your own. This is what Jenkins does with the initial admin password. So a deploy without a password is neither open nor fails to start.
- **The generated password does not change on each restart:** only its hash is stored on the data volume, and the password appears in the log only when it is generated. To change it, set `FRONTEND_PASSWORD`, or delete the file and restart. Without a volume, like Railway with PostgreSQL, a new password is generated at every deploy.
- **Yellow banner at the top of the playground**, like Keycloak's temporary admin user warning. It says access has no password, or a generated one, and links to the docs on setting `FRONTEND_USER` and `FRONTEND_PASSWORD`. It goes away once you set the password.
- **How the playground knows which banner to show:** the proxy reports the mode (`open`, `generated` or `configured`) in a public configuration file with no secret in it. In the images, nginx writes it at startup; in `npm run dev`, Vite serves it.
- **Ports on this machine only (done in `default-ports`):** Compose publishes the ports on `127.0.0.1` (`npm run dev` already listens on `localhost`). `AGENT_BIND=0.0.0.0` opens them to the network when needed, for example to test from a phone.
- **Checking where the request comes from (R2 and R3):** the proxy accepts only requests with a known `Host`, like `localhost` or the configured domain, and refuses data-changing requests with another site's `Origin`. This also protects people who have the password saved in the browser.
- **Limit of wrong passwords (R4, done):** 10 in 15 minutes per address, counted by the backend, which also replaced the password file of nginx with a login page.

**Effect for users:**

- **Local:** no extra step. The banner is a reminder that access has no password.
- **Single image without a password, like on Railway:** after the update, the playground asks for a user and password, and the password is in the deploy log. Needs a note in the release notes.
- **Access through the machine's IP,** from a phone or an n8n on another computer: needs the variable that opens the network and that address in the allowed list. With the network open, the docs ask for a user and password.
- **Containers on the same Docker network** keep calling the backend directly, with their own key.

### P2. Channels closed by default

**Why:** today a newly created bot answers anyone (R5). The safer default is the opposite: nobody is answered until you say who can be.

**What changes:** a new channel requires a list of allowed contacts or a required group. To answer anyone, the screen asks for an explicit choice, with a cost warning.

**Effect for users:** existing channels that answer anyone stay that way, with a warning on screen, so a bot in use does not stop. This part still needs to be confirmed.

### P3. Per-contact limit on channels

**Why:** even a channel opened on purpose needs a ceiling, because a single person or script can generate thousands of calls (R6).

**What changes:** each contact can send a number of messages per time window, configurable per channel. Above that, the channel answers a configurable text, without calling the model and without an `llm_call` event.

**Effect for users:** none in normal use. The default limit must be generous enough for a real conversation.

### P4. Client and admin keys

**Why:** a key handed to a client does everything, including reading the audit and changing channels (R7).

**What changes:** a new variable, `AGENT_ADMIN_KEYS`. Client keys use only what a client needs: `/v1`, `/chat`, `/threads`, `/tools/result` and `/media`. Admin keys do the rest: channels, tool catalog, audit, costs, global prompt and model. The playground uses an admin key. A client key gets 403 on admin routes.

**Open question:** people migrating from the Assistants API create assistants through the SDK. If writing to `/v1/assistants` required the admin key, that migration would break. The recommendation is to keep all of `/v1` as a client route.

**Effect for users:** whoever does not set `AGENT_ADMIN_KEYS` needs a transition rule, for example treating the current keys as admin until the variable exists.

### P5. Token ceiling and per-key limit

**Why:** completes P3. The per-contact limit does not stop many contacts, or an API key, from spending too much on the same day (R6).

**What changes:** a daily token ceiling per channel and per assistant, computed from the count the audit already records (now with `cost_usd`), and a request limit per key on the API. When the ceiling is reached, the channel answers a configurable text.

**Depends on:** P3 and the audit. With `AGENT_STORE=memory`, the audit keeps only the last 1,000 events, so the ceiling needs its own count.

### P6. Minor fixes

- **System tool errors:** keep validation errors, like "unknown time zone", which help the model fix the request, and replace only the unexpected ones with a generic message, with the detail in the log.
- **Compose PostgreSQL:** require `POSTGRES_PASSWORD` instead of using `agent`.
- **Body limit in the backend:** the same 30 MB as nginx, for whoever reaches the backend directly.

### Add-on: non-default ports

Done in the [`default-ports`](../openspec/changes/archive/2026-12-26-default-ports/proposal.md) change: playground on `3947` and API on `8947` on the local machine. Inside the containers, nothing changes.

**Why:** `3000` and `8080` are the most contended ports on development machines, and the main gain is avoiding the port-in-use error. It also reduces noise a little: some bots and malware probe only a short list of common ports, which includes `3000` and `8080`.

**Why it is not enough:** tools like masscan probe all 65,000 ports of an address in seconds, and services like Shodan and Censys do it all the time across the internet. Malware on the local network can do the same. Whoever finds the port has the same access as before. On a server, public access usually goes through 443, behind the proxy or the platform, so the internal port is not even exposed.

| Threat | New ports | Port on `127.0.0.1` only | Password |
| --- | --- | --- | --- |
| Simple bot on the local network | helps a little | blocks | blocks |
| Malware scanning the local network | no | blocks | blocks |
| Internet scanner | no | not applicable | blocks |
| Malicious site in the browser (R2 and R3) | no | no | helps; the `Host` and `Origin` check fixes it |

Changing ports does not replace any item of P1.

## Decisions

| Date | Decision | Reason |
| --- | --- | --- |
| 2026-12-09 | **Local use without a password:** `docker-compose.yml` ships with `PLAYGROUND_OPEN=true`, and `docker compose up -d` is enough to run | people running it locally are trying the project, at home or on a work computer; running it should be as simple as possible |
| 2026-12-09 | **Yellow banner in the playground** when no password was set by the user, linking to the docs | a warning in the log or in the docs is easy to miss; the banner sits in front of the user |
| 2026-12-09 | **Outside Compose, a password is generated and shown in the log** when none is set, instead of refusing to start | a deploy without a password is neither open nor broken; follows what already works in the Node-RED project |
| 2026-12-09 | **Change the default ports** (`default-ports`) as an add-on, not as protection | avoids port conflicts and reduces noise from simple bots, but does not withstand a full port scan |
| 2026-12-09 | **The server does not try to find out whether the port is open to the network** | inside the container there is no way to know how Docker published the port, and the client address cannot be trusted (on Docker Desktop it is almost always an internal IP). `PLAYGROUND_OPEN` decides |

### Accepted risk for local use

Without a password, anyone on the same network who reaches the port can use the playground (R1). This is accepted for local use, because it is a test environment. The three protections below stay, because they **add no step** for the person testing:

- **Ports on `127.0.0.1` only:** `http://localhost:3947` keeps working; only other machines lose access. This matters most on a work computer, which shares the network with many people.
- **`Host` and `Origin` check:** without a password, it is the only protection against a malicious site using the playground through the tester's browser (R2 and R3). This risk exists even with the port on `127.0.0.1` only.
- **Yellow banner:** a reminder that access has no password.

**What stays unprotected:** whoever sets `AGENT_BIND=0.0.0.0` (or edits the `ports` line of `docker-compose.yml`) without changing the password opens the playground to the network, and the server has no way to notice. The comments next to the `ports` lines and in `.env.example` ask to change the password first.

**Already available:** `zero-config-secrets` is implemented, so Compose runs with only the provider key in `.env`.

## If something leaks

1. **Revoke first** the key at the provider, in @BotFather or in the database. Deleting the file or the commit is not enough.
2. **Change** the server's keys and restart.
3. **Check** usage at the provider, the **Costs** page and `GET /audit/events`. With `memory`, read the audit before restarting, because it is lost.
4. **If the data directory leaked together with `AGENT_SECRETS_KEY` or `secrets.key`**, create new tokens for every bot.

## Related changes

- **[`zero-config-secrets`](../openspec/changes/archive/2026-12-10-zero-config-secrets/proposal.md)** (implemented and archived): generates the playground key and the secrets key when they are not set. Generated keys are random, written with `600` permissions, ignored by Git and never appear in logs. The frontend container gets only the playground key. **Limit:** the generated secrets key sits next to the data, so whoever copies the whole directory decrypts the bot tokens. In production, use `AGENT_SECRETS_KEY`.
- **[`provider-keys-in-ui`](../openspec/changes/archive/2026-12-22-provider-keys-in-ui/proposal.md)** (implemented and archived): provider key set from the UI, stored encrypted and never returned in full. P1 still matters for it: without a password anyone with access to the playground could change it.

## Where it is in the code

| Topic | Files |
| --- | --- |
| Authentication | `backend/src/main/java/ai/agent/security/` (`SecurityConfig`, `ApiKeyAuthFilter`, `ApiKeys`) |
| Token encryption | `backend/src/main/java/ai/agent/security/SecretCipher.java` |
| File limits | `media/FileInput`, `media/MediaReader`, `media/PdfReader`, `media/PdfInflationLimit`, `memory/ImageInputs` |
| Audit and costs | `backend/src/main/java/ai/agent/audit/`, `backend/src/main/java/ai/agent/costs/` |
| Telegram access | `channels/GroupAccess`, `channels/ChannelService` |
| Tool flows | `flows/AddressGuard`, `flows/GuardedDnsResolver`, `flows/HttpRequestNode` (SSRF); `flows/PostgresNode`, `flows/ServerDatabase` (database); `flows/ExecutionSecrets` (masking); `flows/FlowConnectionService` (secrets) |
| Proxy and login page | `frontend/nginx.conf.template`, `frontend/docker/15-login.sh`, `frontend/public/login.html`, `frontend/vite.config.ts`, `docker/single/`, `PlaygroundLogin`, `PlaygroundLoginController` |
| Requirements | `openspec/specs/api-auth/spec.md`, `openspec/specs/audit-log/spec.md` |

See also [Configuration](guide/configuration.md#authentication), [Deployment](deployment.md) and [Telegram channels](guide/telegram.md).
