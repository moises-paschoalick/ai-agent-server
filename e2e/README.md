# End-to-end tests (Node-RED)

Node-RED flows written for the OpenAI Assistants API, run against Agent Server. They prove that a client of the OpenAI API works here by changing only the base URL, the API key and the `assistant_id`.

Everything runs in containers with a mock LLM: no real key, no cost, and the same answers on every run. All names and data are fictitious.

## Run

```bash
docker compose -f docker-compose.e2e.yml up --build --exit-code-from e2e-runner
docker compose -f docker-compose.e2e.yml down -v
```

The first command exits with `0` only when every scenario passes. The runner prints one line per scenario:

```
e2e-runner-1  | PASS orders
e2e-runner-1  | PASS weather
e2e-runner-1  | PASS retry
e2e-runner-1  | E2E: all scenarios passed
```

A failing scenario prints `FAIL <scenario>: <failed checks>` plus the summary the flow returned, and the command exits with `1`.

## What starts

| Service | What it does |
| --- | --- |
| `mock-llm` | [`mock-llm/server.mjs`](mock-llm/server.mjs): OpenAI-compatible `/v1/chat/completions`, with and without streaming (the server always streams in conversations). Its answer depends only on the conversation: a question about an order (e.g. `A-1001`) gets a `get_order_status` call, a question about the weather in a city gets a `get_weather` call, a tool result gets a text quoting it. |
| `agent-server` | The server, built from the project `Dockerfile`, with the `openai` provider pointed at `mock-llm`. |
| `node-red` | Node-RED 5 (`nodered/node-red:5.0.10-24`, exact tag so a new release cannot change the result). Before starting, [`scripts/setup.mjs`](scripts/setup.mjs) registers the assistants in [`assistants/`](assistants/) and exports their ids as `ORDERS_ASSISTANT_ID` and `WEATHER_ASSISTANT_ID`. Then Node-RED starts with the three flows. |
| `e2e-runner` | [`scripts/run.mjs`](scripts/run.mjs): calls each flow and checks its result. |

Node-RED stays reachable at http://localhost:1880 while the stack is up (`E2E_NODE_RED_PORT` changes the port). To trigger a flow by hand, start the stack without the runner:

```bash
docker compose -f docker-compose.e2e.yml up -d --wait node-red
curl -s -X POST localhost:1880/e2e/orders
docker compose -f docker-compose.e2e.yml down -v
```

## Flows

Each flow is one tab, built only from native nodes (`http in`, `function`, `http request`, `switch`, `delay`, `http response`). It answers `POST /e2e/<scenario>` with a JSON summary. The steps follow the client contract (C1–C8 in the master spec).

| Flow | Steps | Summary |
| --- | --- | --- |
| [`orders-flow.json`](node-red/orders-flow.json) | create a thread with "What is the status of order A-1001?" → create run → poll → `requires_action` → run `get_order_status` on the client (`"shipped"`) → `submit_tool_outputs` → poll → `completed` → read the newest message | `status`, `tool`, `arguments`, `answer` |
| [`weather-flow.json`](node-red/weather-flow.json) | same cycle with "What is the weather in Lisbon?" and `get_weather` (enum `unit`), answering `"22 C, sunny"` | `status`, `tool`, `arguments`, `answer` |
| [`retry-flow.json`](node-red/retry-flow.json) | create run → wait for `requires_action` → post a message (refused, 400) → cancel the run → post the message again (accepted, 200) | `firstMessage`, `firstError`, `cancel`, `retryMessage` |

Polling waits 500 ms between calls and gives up after 40 polls (summary `status: "timeout"`).

## Connection settings

The flows were written for the OpenAI Assistants API (shut down on 2026-08-26). Connection settings live in one `config` function node per flow, and they come from environment variables only:

| Variable | Value in this suite |
| --- | --- |
| `ASSISTANTS_BASE_URL` | `http://agent-server:8080/v1` |
| `ASSISTANTS_API_KEY` | `e2e-key-0123456789abcdefghij` |
| `ORDERS_ASSISTANT_ID`, `WEATHER_ASSISTANT_ID` | ids created by `setup.mjs` |

No other part of the flows changes. The flows also send `OpenAI-Beta: assistants=v2`, which Agent Server accepts and ignores.
