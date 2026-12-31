<p align="right"><strong>ENG</strong> | <a href="architecture.pt-BR.md">PT</a></p>
 
# Architecture and design decisions

## TL;DR

- **One engine, three entry points:** `/chat`, `/v1` and the channels run the same agent loop.
- **A run is a state machine:** the lock of the thread covers only the changes of state, never the call to the model.
- **One instance only:** the locks and the queue are in memory.

---
 
This document explains how the Agent Server runs an agent and why it is built this way. For setup and usage, see the [README](../../README.md).
 
## Overview
 
```mermaid
flowchart LR
  C[Client] -->|POST /v1/threads/:id/runs| RS[RunService]
  RS -->|lock: save queued| ST[(RunStore)]
  RS -->|schedule| W[RunWorker<br/>virtual thread]
  W -->|lock: queued → in_progress| ST
  W -->|no lock| AR[AgentRunner<br/>agent loop]
  AR <--> LLM[Model router<br/>OpenAI, Anthropic, Gemini...]
  AR --> CS[(ConversationStore)]
  W -->|lock: outcome → status| ST
```
 
Three entry points share the same engine:
 
| Entry point | Routes | How it waits for the answer |
| --- | --- | --- |
| Sync API | `/chat`, `/tools/result` | The request waits (or streams with SSE) |
| `/v1` (OpenAI Assistants API) | `/v1/threads/{id}/runs` | The client polls the run |
| Channels (Telegram, WhatsApp, web chat) | `/public/whatsapp/`, `/public/channels/` | Telegram: the server long-polls and replies. WhatsApp: Meta calls the webhook and the server replies. Web chat: the widget polls the message |
 
## Run lifecycle
 
```mermaid
stateDiagram-v2
  [*] --> queued: create
  queued --> in_progress: worker takes it
  in_progress --> completed: model answered with text
  in_progress --> requires_action: model asked for a client tool
  requires_action --> queued: submit_tool_outputs
  requires_action --> expired: no outputs within 10 min
  in_progress --> incomplete: tool round limit
  in_progress --> failed: model or server error
  in_progress --> cancelling: cancel
  cancelling --> cancelled
  queued --> cancelled: cancel
  requires_action --> cancelled: cancel
```
 
1. **`RunService.prepare`** resolves the assistant and merges the run's overrides (model, instructions, tools, temperature, top_p) over it. The model is validated before anything is written.
2. **`RunService.create`**, under the thread lock: `RunGuard` rejects a second active run on the same thread, extra messages are appended, and the run is saved as `queued`. Then `RunWorker.schedule` hands it to a virtual thread.
3. **`RunWorker.execute`** moves the run to `in_progress` under the lock, **releases the lock**, and calls the `AgentRunner`.
4. When the loop returns, the worker takes the lock again and turns the outcome into a status.
5. **`submit_tool_outputs`** checks that it received exactly the expected call ids (none missing, none repeated), records the results, puts the run back to `queued` and schedules it again. The tool-round count continues where it stopped.
 
## Key decisions
 
### 1. The lock never covers a model call
 
Each thread has one `ReentrantLock` (`ThreadLocks`). It is held only to change state: `queued → in_progress`, and later to write the outcome. The call to the model, which can take tens of seconds, happens with the lock released.
 
**Why:** a slow model would otherwise block every read and write on that thread, including `GET` requests and `cancel`.
 
### 2. Every transition re-reads the state under the lock
 
The worker reads the run again after taking the lock and only proceeds if it is still `queued`. Writing the outcome works the same way: only `in_progress` or `cancelling` runs are updated.
 
**Why:** scheduling the same run twice, or a cancel arriving mid-run, can never run the loop twice or overwrite a final status. Scheduling is idempotent.
 
### 3. Runs interrupted by a restart are closed on startup
 
With `AGENT_STORE=postgres`, `RunRecovery` runs before the web server accepts requests. Runs left in `queued`, `in_progress` or `cancelling` become `failed` (or `cancelled`), and their pending tool calls are closed.
 
**Why:** without it, a run stuck in `in_progress` would make `RunGuard` reject every new run on that thread forever.
 
### 4. Typed outcomes
 
The loop returns a sealed `RunOutcome`: `MessageOutcome`, `ToolCallsOutcome`, `IncompleteOutcome`, `FailedOutcome` or `CancelledOutcome`. The worker maps them to statuses with an exhaustive `switch`.
 
**Why:** the compiler forces every way a run can end to be handled.
 
### 5. Where each kind of tool runs
 
| Kind | Runs where | Example | What the loop does |
| --- | --- | --- | --- |
| System | On the server | date, timezone, calculator | Runs it and continues |
| Internal | On the server, produces media | image generation | Stores the media; the history keeps only its id |
| Flow | On the server | order lookup by HTTP or SQL | Runs the flow's nodes and continues |
| MCP | In another service, called by the server | web search | Calls it and continues |
| Client (dynamic) | In the caller's system | `get_order_status` | Stops and returns `requires_action` |
 
**Why:** with a client tool, the caller's credentials and data never reach the server; flows and MCP trade that for an answer with no round trip, and their credentials are stored encrypted. An unknown tool becomes an error result for the model instead of failing the run.
 
### 6. Cancellation is cooperative
 
A `queued` or `requires_action` run is cancelled at once. An `in_progress` run gets a flag; the loop checks it before and after each model call.
 
### 7. Virtual threads
 
Runs execute on `Executors.newVirtualThreadPerTaskExecutor()`. Most of a run's time is spent waiting for the model, which is the case virtual threads are made for.
 
## Security decisions
 
- **API keys compared in constant time** (`MessageDigest.isEqual`), against every configured key without stopping at the first match.
- **Closed by default:** with `AGENT_API_KEYS` empty, every protected route answers 401.
- **Several keys at once**, so a key can be rotated without downtime.
- **Channel tokens and other stored secrets encrypted with AES-256-GCM** (`AGENT_SECRETS_KEY`), with a random nonce and the id of its owner (such as the channel) as associated data, so an encrypted token copied to another channel does not decrypt.
- **The playground never sees the API key:** nginx adds the `Authorization` header on the server side. The server accepts `AGENT_API_KEYS` and, locally and in Compose, a playground key it generates in a file the proxy reads. A playground in another service sends one of `AGENT_API_KEYS`, set as `AGENT_PLAYGROUND_KEY` on both (see [Keys](../guide/configuration.md#keys)).
- **Uploaded PDFs are treated as hostile:** at most 100 pages, 10 scanned pages, their own threads and a 30 s limit.
- **Errors:** unexpected failures reach the client as a generic `server_error`; the stack trace stays in the log.
 
## Known limits
 
| Limit | Impact | Possible direction |
| --- | --- | --- |
| Locks live in memory | Only one instance can run | Postgres advisory locks or `SELECT ... FOR UPDATE` |
| The whole history goes to the model | Cost grows per conversation; long threads can exceed the context window | Window of the last N messages, keeping tool call/result pairs together |
| One API key scope | A client key can also manage assistants, channels and audit | Separate client and admin keys |
| No token budget; only the web chat limits messages | An open Telegram or WhatsApp channel can be used to spend model credits | Per-contact rate limit and daily token cap per channel |
| `tool_choice` and `truncation_strategy` accepted but not applied | Documented in the [`/v1` differences](../guide/assistants-api.md#known-differences-from-openai) | — |
 