<p align="right"><strong>ENG</strong> | <a href="README.pt-BR.md">PT</a></p>

# Python

Agent Server clients in Python: `/v1` with the OpenAI SDK (`base_url` pointing at the server) and the synchronous contract with `requests`, including the SSE streaming from [`docs/streaming-sse.md`](../../docs/streaming-sse.md).

| File | What it does |
| --- | --- |
| [`orders.py`](orders.py) | asks for an order's status with the `get_order_status` tool, run in Python itself |
| [`bookstore.py`](bookstore.py) | asks whether a book is in stock and answers the `check_book_stock` tool with a fixed value |

```bash
python3.10 -m venv .venv && source .venv/bin/activate
pip install -r requirements.txt
export OPENAI_API_KEY="<AGENT_API_KEY>"
python orders.py "What is the status of order A-1001?"
```

Works with `openai==3.74.1` (the latest version tested that still has the Assistants API) and `openai==1.102.0`. To avoid depending on PyPI, keep the `1.102.0` wheels in `packages/` (`pip download openai==1.102.0 -d packages`) and install with `pip install --no-index --find-links packages openai==1.102.0`; the folder is not committed to git.

Replace `<ASSISTANT_ID>` in the file with the id of the assistant created in the Agent Server. The step by step, the setup of each assistant and the SQL for the sample databases are in the article [Testing an Assistants API clone with Python](../../docs/blog/clone-assistants-api-python.md).
