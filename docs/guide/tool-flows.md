<p align="right"><strong>ENG</strong> | <a href="tool-flows.pt-BR.md">PT</a></p>

# Tool flows

[← Back to the README](../../README.md)

## TL;DR

- **What it is:** a tool the server runs itself (call an API, query PostgreSQL), with no `requires_action`.
- **How:** **Channels** → **2. Run** → **New flow** → connect the nodes → **Test** → **Publish**.
- **Safe by default:** SQL with parameters and read only, internal addresses blocked, secrets encrypted.
- **The model runs the published version**, not the draft.

---

A tool flow is a tool the server runs itself. When the model calls it, the server runs the flow's nodes (call an API, query a database, choose a path, shape the answer) and hands the result back to the model in the same run. Nobody fills in tool outputs: there is no `requires_action`, on the channel, in the chat or on `/v1`.

Flows are built on the channel screen: open **Channels**, click **2. Run** in the diagram and use the **Flows** list. They are also plain JSON on the API (`/flows` and `/flow-connections`), and both ways edit the same thing.

## Nodes

| Node | What it does | Output |
| --- | --- | --- |
| **Tool (input)** (trigger) | The function the model sees: name, description and arguments. Every flow has one | `msg.payload` = the arguments, already checked against the schema |
| **HTTP request** | `GET`, `POST`, `PUT` or `DELETE` on a URL or on the path of a connection, with headers, body and timeout | `msg.statusCode`, `msg.headers`, `msg.payload` (JSON when the response is JSON). A 4xx or 5xx is not an error |
| **Postgres** | Runs a SQL query with named parameters (`:id`) on a connection. Read only by default | `msg.payload` = list of rows, `msg.rowCount`, `msg.truncated` |
| **Switch** | Compares a property with rules in order, one output per rule: `eq`, `neq`, `lt`, `lte`, `gt`, `gte`, `between`, `in`, `contains`, `regex`, `isEmpty`, `isNotEmpty`, `isType` and `else` (last). First match or all | the same `msg`, on the output of the rule |
| **Set** | Sets fields of `msg` (a fixed value or an expression) and removes fields | the changed `msg` |
| **Tool (output)** | Ends the flow. The value of its path (default `msg.payload`) is what the model receives | — |

**Expressions:** text fields accept `{{msg.payload.id}}`, `{{msg.payload.items[0].name}}` and `{{env.NAME}}` (only the variables listed in `AGENT_FLOWS_ENV`). A field that is only the expression keeps the type: a number stays a number. Inside a longer text it becomes text. A missing path is empty.

**Error output:** every node except the trigger and Tool output can turn on **Error output**. When the node fails (timeout, network, SQL error, blocked address), `msg` goes out through it with `msg.error.message` and `msg.error.node`. Without it, the flow stops and the model gets `{"error": "..."}`, and the run goes on, so the model can say it could not check.

## Example: looking up an order in an API

The assistant answers "where is my order?" by calling the shop's API.

1. **Connection.** In **2. Run**, click **New flow**, add an **HTTP request** node and, in **Connection**, click **+**. Name it `Shop API`, base URL `https://api.example.com`, authentication **Bearer** with the token. **Test** calls a path with `GET` and shows the status. The token is encrypted on the server and never shows up again, not in the flow, not in the executions.
2. **Trigger.** Click **Tool (input)**: name `get_order`, description "Looks up an order by its code and returns status, total and date. Use it when the customer asks about an order.", one argument `order_id`, type `string`, required.
3. **HTTP request:** method `GET`, connection `Shop API`, path `/orders/{{msg.payload.order_id}}`. Turn on **Error output**.
4. **Switch:** property `msg.statusCode`, rules `between 200 299` and `else`.
5. **Set** on the `else` output: `msg.payload` = `{"found": false, "message": "Order not found"}`. A second **Set** on the error output of the HTTP node: `msg.payload` = `{"found": false, "message": "Could not reach the shop: {{msg.error.message}}"}`.
6. **Tool (output)** after the first rule of the Switch and after both Set nodes.
7. **Test** (it saves the draft; there is no separate Save, and the first save declares `get_order` in the channel's assistant, out of the runs until published): the form asks for `order_id`, the nodes are painted green or red, the path taken is highlighted, and clicking a node shows what came in and what went out. The **Debug** tab lists the `msg.payload` of each node.
8. **Publish.** It saves and publishes the flow, and the assistant's copy of the function gets the trigger's description and arguments. From then on, a message on the channel such as "where is order A1002?" makes the model call `get_order`, and the answer comes with the data. With **Parallel tool calls** on in the assistant (the default), a message such as "test 500 and look up order A1002" can call two flows in one answer: they run one after the other and the model answers with both results. To check it without Telegram, send the message in the chat with that assistant and open **Channels** › **Playground**: the row shows whether `get_order` was called and how it went, and the run log shows its nodes.

The same flow as JSON, for `POST /flows`:

```json
{
  "name": "Order lookup",
  "trigger": {
    "name": "get_order",
    "description": "Looks up an order by its code and returns status, total and date.",
    "parameters": { "type": "object", "properties": { "order_id": { "type": "string" } }, "required": ["order_id"] }
  },
  "nodes": [
    { "id": "http_1", "type": "http-request", "error_port": true,
      "config": { "method": "GET", "connection": "fconn_...", "path": "/orders/{{msg.payload.order_id}}", "timeout_seconds": 10 } },
    { "id": "switch_1", "type": "switch",
      "config": { "property": "msg.statusCode", "mode": "first", "rules": [ { "op": "between", "value": 200, "value2": 299 }, { "op": "else" } ] } },
    { "id": "set_404", "type": "set",
      "config": { "operations": [ { "op": "set", "path": "msg.payload", "value": { "found": false, "message": "Order not found" } } ] } },
    { "id": "set_error", "type": "set",
      "config": { "operations": [ { "op": "set", "path": "msg.payload", "value": { "found": false, "message": "Could not reach the shop: {{msg.error.message}}" } } ] } },
    { "id": "output_1", "type": "tool-output", "config": { "path": "msg.payload" } }
  ],
  "edges": [
    { "source": "trigger", "source_port": "0", "target": "http_1" },
    { "source": "http_1", "source_port": "0", "target": "switch_1" },
    { "source": "http_1", "source_port": "error", "target": "set_error" },
    { "source": "switch_1", "source_port": "0", "target": "output_1" },
    { "source": "switch_1", "source_port": "1", "target": "set_404" },
    { "source": "set_404", "source_port": "0", "target": "output_1" },
    { "source": "set_error", "source_port": "0", "target": "output_1" }
  ]
}
```

Then `POST /flows/{id}/publish`, and declare the function in the assistant by name only, `{"type":"function","function":{"name":"get_order"}}` (the screen does this for you): the server fills in the flow's description and arguments.

### Variation: the same lookup in Postgres

Swap the HTTP node for a **Postgres** node on a Postgres connection (host, port, database, user, password and SSL; use a user that can only `SELECT`):

```sql
select id, status, total, created_at
from orders
where id = upper(:order_id)
```

with the parameter `order_id` ← `{{msg.payload.order_id}}`. The value goes to the database as a parameter, never pasted into the SQL, and a SQL with `{{` is refused on save. The Switch looks at `msg.rowCount` (`eq 0` → "not found", `else` → Tool output with the path `msg.payload[0]`).

Numbers come as JSON numbers, dates as ISO 8601 text, `json` and `jsonb` as objects. **Read only** is on by default: the query runs in a read-only transaction, and an `insert`, `update` or `delete` fails into the error output. Turn it off only on nodes that must write.

To see the tables and test the SELECT before writing the node, use the [table viewer](#table-viewer).

## Table viewer

Clicking **2. Run** on a channel opens the run workspace: an **Assistant & threads** tab, one tab per flow of the assistant (switching tabs keeps unsaved changes; a dot marks them) and a **Databases** tab with the tables of the Postgres connections the flows use, to write a node's SQL without another tool. Databases is read only and appears only with flows on.

- **The tree:** each connection opens into its schemas and tables (tables, views, materialized views and foreign tables), only the ones the connection's user can read. **New connection** creates one here; the flows see it too.
- **Structure:** columns with type, null, default and primary key, foreign keys and indexes.
- **Data:** pages of 50 rows, ordered by a click on the header (the primary key breaks ties), with filters by column (`=`, `≠`, `<`, `≤`, `>`, `≥`, `contains`, `is null`, `is not null`). The row count is the planner estimate; **Exact count** runs a `count(*)` under the statement timeout. A cell over 10 000 characters comes cut, marked with `…`; a click shows what arrived, with JSON formatted.
- **Copy as query:** copies the SELECT of what is on the screen in the node's format, with each filter value as a `:parameter`, ready to paste into a Postgres node.
- **SQL:** next to the connection, an editor for one `SELECT`, `WITH`, `TABLE`, `VALUES`, `EXPLAIN` or `SHOW` (Ctrl/⌘+Enter runs it). Anything else, or two statements, is refused before reaching the database, and the query runs in a read-only transaction anyway, with the same timeout and row limit as the node.
- **From the node:** **View tables**, below the connection of a Postgres node, shows the Databases tab on that connection; the flow stays open in its tab.

The viewer has its own pool (one connection per database connection) and clears the session after each SQL from the editor, so a `SET` there never reaches the flows. Each read is a `db_query` event in `GET /audit/events`, with the connection, the table and the number of rows, never the SQL, the filter values or the data.

## Connecting to Supabase

1. In the Supabase dashboard, open **Connect** and copy the **Session pooler** URI (`postgresql://postgres.<ref>:[PASSWORD]@aws-0-<region>.pooler.supabase.com:5432/postgres`). The direct host `db.<ref>.supabase.co` is IPv6 only unless the project has the IPv4 add-on, and many servers have no IPv6.
2. In the connection form, click **Supabase** (it fills in the pooler, port 5432 and SSL `require`) or paste the URI in **Paste connection string**: it is split into the fields, the password goes to the password field and the URI is not kept.
3. **Test** and save.

**Transaction pooler (6543):** it shares connections between clients, so it breaks prepared statements on the server. Pasting a URI on port 6543 checks **Transaction pooler** (`transaction_pooler: true`), and the driver then sends each query without preparing it. Check it by hand for PgBouncer in transaction mode elsewhere.

**A read-only role:** instead of `postgres`, give the flows a role that only reads what they need. In the Supabase SQL editor:

```sql
create role agent_reader login password 'a-long-random-password';
grant usage on schema public to agent_reader;
grant select on public.orders, public.customers to agent_reader;
alter role agent_reader set default_transaction_read_only = on;
```

The user in the pooler is then `agent_reader.<ref>`. Row Level Security applies to this role like to any other: give it policies, or grant it `bypassrls` only if it must see every row.

## Publishing, versions and the assistant

- **Draft and versions:** saving changes the draft. **Publish** freezes it as version 1, 2, 3…, and the model always runs the last published version. Editing a published flow does not change what the model runs until you publish again.
- **The assistant:** a flow runs for an assistant that declares a `function` with the flow's tool name. The first save of a new flow (by **Test** or **Publish**) adds it to the channel's assistant, and every flow published and declared works. Each flow has its own tool name: a name another flow uses, published or not, is refused, and an imported file named like a flow here comes in as `<name>_2`. **Publish** turns red while there are changes the runs do not use yet. In the playground sidebar, a flow tool has an edit button that opens the flow in the run workspace of a channel of that assistant. It is valid for every use of the assistant: this channel, other channels, the chat and `/v1`.
- **One definition, the flow's:** the name, description and arguments of the tool are edited only on the trigger. The server keeps the copy in every assistant that declares the flow equal to it: publishing updates the copies (and renames them when the trigger was renamed, in the same place of the list), deleting the flow removes them, and saving an assistant with a function named like a flow stores the flow's definition instead of the one sent. A never-published draft counts with its own trigger; once published, the copies follow the published version. In the sidebar and the assistant editor, flow tools show with a `flow` tag, read only.
- **Declared but not published:** a function that names a flow not published (a new draft, or one unpublished) is left out of the run: the model does not get it, and the run never waits in `requires_action` for it.
- **The catalog:** a published flow shows in `GET /tools` with `kind: "flow"`, and its name is reserved: a tool or another flow with the same name is refused with 409. **Unpublish** gives the name back.
- **Mixed turns:** when the model calls a flow and a client tool in the same turn, the flow runs on the server and only the client tool goes to `requires_action`.

## Executions and debugging

- **Executions** (in the editor) lists the runs, newest first: tests of the draft and calls from conversations, with the version, the duration, the status (success, error, limit) and a link to the thread. **Only errors** filters the failures. Opening one paints the path it took.
- **Debug:** the bug button on a node chooses which nodes show in the **Debug** tab (none chosen = all). It lists the `msg.payload`, or the whole `msg`, that came out of each node, in order.
- Each step keeps its input and output, cut at 64 KB, with connection secrets replaced by `***`. Executions are deleted after `AGENT_FLOWS_EXECUTION_RETENTION` (30 days), and with their thread.
- Every flow call is a `tool_call` event with `outcome: "flow"` and the duration in `latency_ms`, in `GET /audit/events`.

## Export and import

**Export**, in the menu at the top right of the run workspace, downloads the flow of the open tab as `<tool>.flow.json` with the flow as it is on the screen and, for each connection it uses, what recreates it: Postgres with host, port, database, user, SSL, provider and pooler; HTTP with base URL, authentication type, user or header name, and headers. Passwords, tokens and the value of the auth header never go in the file. **Import**, in the same menu, creates a new draft from that file (or from a `POST /flows` body), linking each node to the local connection with the same name and type. When a connection does not exist here, **Connections to set up** opens first: for each one, pick an existing connection of the same type, or **Create** it with the form filled from the file and type only the secret. The flow is created once all are set; files exported before name only the connection, so the form opens with the name and type.

**Delete**, in the same menu, removes the flow of the open tab from the server after a confirmation, published or not, and its tool leaves the assistants that declared it. Use it for drafts you no longer want: a declared draft keeps showing as a tab until it is deleted.

## Limits

| Variable | Default | Limit |
| --- | --- | --- |
| `AGENT_FLOWS_TIMEOUT` | `30s` | one execution, including the wait for a free slot |
| `AGENT_FLOWS_MAX_STEPS` | `200` | nodes run in one execution (stops loops) |
| `AGENT_FLOWS_MAX_MSG_BYTES` | `1MB` | the `msg` passed between nodes |
| `AGENT_FLOWS_MAX_CONCURRENT` | `20` | executions at the same time; the next ones wait |
| `AGENT_FLOWS_HTTP_TIMEOUT` | `10s` | one HTTP call, when the node sets none |
| `AGENT_FLOWS_HTTP_MAX_BYTES` | `1MB` | the response read by the HTTP node |
| `AGENT_FLOWS_POSTGRES_STATEMENT_TIMEOUT` | `5s` | one SQL command |
| `AGENT_FLOWS_POSTGRES_MAX_ROWS` | `1000` | rows returned (`msg.truncated` when there are more) |

Passing a limit ends the execution with an error the model receives (status `limit`). A node runs one at a time, in a single thread; there is no parallel branch. The same tool call never runs twice.

## Security

- **Blocked addresses (SSRF):** the HTTP node resolves the host, refuses loopback, private networks, link-local (including `169.254.169.254`, cloud metadata) and other non-routable addresses, and connects to the address it checked. Redirects (up to 5, only for `GET` and `HEAD`) are checked the same way. To call an API on your own network, list its host in `AGENT_FLOWS_ALLOWED_HOSTS` (exact names or IPs).
- **The server's database:** a Postgres connection to the same host, port and database as the server's `DATABASE_URL` is refused. Another database on the same server is allowed.
- **Secrets:** tokens and passwords are encrypted with the same key as the bot tokens (`AGENT_SECRETS_KEY` or `secrets.key`). The API only answers `secret_set: true`.
- **Who can create flows:** any API key. A flow reaches what the server reaches, so keep the server's network limited to what flows should call, or turn flows off with `AGENT_FLOWS_ENABLED=false` (the routes answer 404 and no flow is offered to the model). More in [Security](../security.md).
- **Repeated `POST`:** a flow runs once per tool call, but a channel **Retry** or a new run is a new call. A flow that creates something (an order, a payment) can do it twice: send an idempotency key the API understands, such as the order code.
- **The data the model sees:** whatever reaches the Tool output goes to the model provider. Shape it with Set and return only the fields the answer needs.

## Coming from Node-RED

| Node-RED | Tool flow |
| --- | --- |
| `http in` + `http response`, called by the run's `requires_action` | **Tool** trigger and **Tool output**, called by the model, no round trip |
| `http request` | **HTTP request**, with the connection's secret outside the flow |
| `switch`, `change` | **Switch**, **Set** (same idea of `msg.payload` and properties) |
| `postgresql` / `function` with SQL | **Postgres** with `:parameters` (the **Function** node is planned) |
| debug sidebar | **Debug** tab and **Executions** |
| `flows.json` export | **Export** / **Import** |

Differences: there is no JavaScript (`function`) yet, no flow or global context, and the expressions are only paths (`{{msg.a.b}}`), not JSONata. A flow runs one node at a time. A Node-RED flow that answers runs through `/v1` keeps working; moving it to a tool flow removes the round trip and the `requires_action` wait.
