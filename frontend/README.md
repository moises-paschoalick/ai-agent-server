# AgentCore Playground (frontend)

Web playground for the AgentCore sync API: chat with the agent, play the client side of a tool call (see the call and its arguments, send the result), and manage threads, tools, the system prompt and the model.

It came from the `front-web` folder of the earlier Python project (`ai-langchain-openrouter-agent`, commit `8928a54`) and was adapted to this backend in feature 011.

## Run in development

```bash
npm install
npm run dev        # http://localhost:3000
```

The app only calls `/api/...` on its own origin. The Vite dev server proxies `/api/*` to the backend and adds the API key there:

| Variable | Default | Meaning |
| --- | --- | --- |
| `BACKEND_URL` | `http://localhost:8080` | where the backend runs |
| `AGENT_API_KEY` | (empty) | one of the backend's `AGENT_API_KEYS`; sent as `Authorization: Bearer` by the proxy only |

Both come from the environment or from the repository's root `.env`. They are not `VITE_*` variables, so Vite never puts them in the browser bundle.

## Checks

```bash
npm run typecheck   # tsc --noEmit
npm test            # Vitest: API client and response mappers
npm run build       # dist/
```

## Container

`Dockerfile` builds the app and serves it with nginx (`nginx.conf.template`). nginx proxies `/api/` to `BACKEND_URL` with `AGENT_API_KEY`, and listens on `PORT` (default 80).

With `FRONTEND_USER` and `FRONTEND_PASSWORD` set, every page and `/api` need basic auth. Turn it on before exposing the frontend publicly: anyone who can open it can use the API through the proxy.

```bash
docker build -t agentcore-frontend .
docker run -p 3000:80 -e BACKEND_URL=http://host.docker.internal:8080 -e AGENT_API_KEY=... agentcore-frontend
```

From the repository root, `docker compose up --build` runs it together with the backend.
