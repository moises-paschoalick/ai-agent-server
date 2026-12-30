<p align="right"><strong>ENG</strong> | <a href="README.pt-BR.md">PT</a></p>

# Examples

Agent Server client examples, one per language or tool. They use the server's two APIs:
- **`/v1`:** compatible with the OpenAI Assistants API (threads, messages, runs).
- **Synchronous contract:** `/chat`, `/tools/result` and SSE streaming (see [`docs/streaming-sse.md`](../docs/streaming-sse.md)).

| Folder | Contents |
| --- | --- |
| [`python/`](python/) | Python clients with the official OpenAI SDK: [`orders.py`](python/orders.py) and [`bookstore.py`](python/bookstore.py), step by step in the article [Testing an Assistants API clone with Python](../docs/blog/clone-assistants-api-python.md) |
| [`n8n-flows/`](n8n-flows/) | n8n flows to import |
| [`node-red/`](node-red/) | Node-RED flows |
| [`js/`](js/) | JavaScript clients (browser and Node) |
| [`java/`](java/) | Java clients |
| [`web-chat/`](web-chat/) | landing page with the chat of a Web channel |

**Rules for the examples:**
- No example carries a key, token, phone number or any other real data.
- Values that depend on each installation are placeholders: `<ASSISTANT_ID>`, `<API_KEY>`, `<BASE_URL>`.
- Exported flows (n8n, Node-RED) are cleaned before they come in: the `pinData` with data from real runs, the credential ids and the tokens written straight into the nodes are removed.
