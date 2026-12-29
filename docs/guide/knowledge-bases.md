<p align="right"><strong>ENG</strong> | <a href="knowledge-bases.pt-BR.md">PT</a></p>

# Knowledge bases

[← Back to the README](../../README.md)

A knowledge base holds documents, such as a catalog or an exchange policy. Link it to an assistant, and the model searches it before answering, in the chat, in the API and in the channels.

```text
sending:       file -> text of each page -> chunks -> embeddings -> PostgreSQL (pgvector)
conversation:  question -> the model calls search_knowledge -> closest chunks -> answer
```

## What it needs

- **PostgreSQL with pgvector:** `AGENT_STORE=postgres` and `DATABASE_URL` ([Storage](configuration.md#storage)). The `postgres` service of `docker compose` already has the extension.
- **A provider with embeddings:** OpenAI, Gemini or an OpenAI-compatible server. Anthropic has none, but an assistant that answers with Claude can search a base indexed by another provider. See [Providers](providers.md).

Without them the server works as before, and the **Knowledge** screen says what is missing. If the database user cannot create the extension, an administrator runs this once in the database, and the server is restarted:

```sql
CREATE EXTENSION vector;
```

## In the panel

1. Open **Knowledge**, at the top of the chat, and click **New base**. The model reads the name and the description to know when to search: write what is in the documents ("Prices, sizes and products of the store").
2. Choose the **embedding model**. It cannot be changed later: to use another, create another base and send the documents again.
3. Send files (several at once, or dropped on the page) or paste a text. Each document goes from `in_progress` to `completed`, or to `failed` with the reason. **Retry** uses the stored file, with no new upload.
4. Try a question in **Test search**: it shows the chunks the model would get, with the document, the page and a score from 0 to 1.
5. In the assistant editor, tick the base under **Knowledge** and save.

The run log shows each search: the question the model wrote, the chunks it got and how long it took.

## Documents

| | |
| --- | --- |
| Types | PDF, TXT and Markdown (text in UTF-8), or pasted text |
| File | up to 20 MB, 500 pages and 1,000,000 characters |
| Pages that are images | scanned pages, covers and drawings are left out, and the screen says which; a PDF with only such pages fails. Text inside a figure of a page with text is not read either |
| Chunks | 600 tokens, repeating 100 of the previous one; a chunk never crosses pages of a PDF |
| Base | up to 20,000 chunks |
| Assistant | up to 10 bases, all with the same embedding model |

Websites, DOCX and spreadsheets are not read yet.

The original files are kept in the database, so they count in its size and in its backups. If the server restarts, indexing goes on. A document that was being indexed in 3 crashes of the server fails instead of going back to the queue; **Retry** starts the count again.

## The limit of chunks per assistant

The search compares the question with every chunk of the assistant's bases, so its time grows with their sum. The limit is 40,000 chunks per assistant (`AGENT_KNOWLEDGE_MAX_CHUNKS`):

- Linking a base that would pass the limit is refused.
- A new document in a base that is already linked is accepted. An assistant that passes the limit still searches everything, and the panel warns that it may be slow.

Time of the database query, median / 95th percentile, with 10 searches at the same time on a machine with 8 cores. The call that turns the question into an embedding is not included:

| Chunks | 1,536 dimensions | 3,072 dimensions |
| --- | --- | --- |
| 20,000 | 70 / 128 ms | not measured |
| 40,000 | 182 / 255 ms | 325 / 426 ms |
| 100,000 | 485 / 1,027 ms | not measured |
| 200,000 | 831 / 2,004 ms | not measured |

## How the model searches

- An assistant with bases gets a tool named `search_knowledge`, and the model decides when to call it. Say in the instructions when it must ("Search the documents before answering about prices"). The chat model must accept tools.
- If **Test search** finds the text and the assistant does not, look for `search_knowledge` in the run log. When it is not there, the model chose not to search: describe the base better (not just "Documents") and add that instruction.
- It gets 5 chunks by default, about 3,000 tokens, and they stay in the conversation. Change it in the tools JSON of the assistant: `{"type": "file_search", "file_search": {"max_num_results": 3}}`.
- The search is by meaning. Do not count on it for product codes: in our [test](../../tools/knowledge-recall/recall.py) with similar codes, none of 9 was found among the first 5 chunks, and the assistant may get another product's data. Ask by the product's name, and check in **Test search**. Search by exact word is planned.
- It answers questions; it does not read a whole document. "Summarize the book" or "transcribe everything" only gets the closest chunks, so ask about a subject or a chapter.
- If the search fails, the model is told so and the conversation goes on.

## In the API

The routes are under `/knowledge-bases` ([reference](../collection/api-reference.md)), and the same bases are the vector stores of `/v1`, with the same ids ([`file_search`](assistants-api.md#files-vector-stores-and-file_search)).

```bash
API=http://localhost:8947
AUTH="Authorization: Bearer $KEY"   # one of AGENT_API_KEYS

BASE=$(curl -s -H "$AUTH" -H "Content-Type: application/json" $API/knowledge-bases \
  -d '{"name": "Policies", "description": "Exchanges, delivery and payment"}' | jq -r .id)
printf 'Exchanges are accepted up to 30 days after the purchase.' > policies.txt
curl -s -H "$AUTH" -F file=@policies.txt $API/knowledge-bases/$BASE/documents
curl -s -H "$AUTH" $API/knowledge-bases/$BASE/documents   # until the status is completed
curl -s -H "$AUTH" -H "Content-Type: application/json" $API/v1/vector_stores/$BASE/search \
  -d '{"query": "how long do I have to exchange?"}'
```

## Costs

Indexing and each search call the embedding provider. These calls are in the **Costs** page with the others, and alone in its **Embeddings** section, which separates indexing from searches. A model outside the suggested list has no known price.

## Security

- **Whoever talks to an assistant can get what is in its bases.** Do not link internal documents to a public channel.
- The text of the documents and the questions go to the embedding provider, and the chunks found go to the provider of the chat model.
- A document may contain instructions for the model. The chunks are marked as reference content, which reduces the risk but does not remove it: send only documents you trust.

More in [Security](../security.md#knowledge-bases).

## Changes for existing clients

- `tool_resources.file_search.vector_store_ids` used to be ignored and is now checked: an id that does not exist here, such as one created at OpenAI, answers 400 naming the id.
- `search_knowledge` is now a reserved name. For an assistant with bases, a client tool with that name is no longer sent to the client.
