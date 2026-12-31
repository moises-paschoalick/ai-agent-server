<p align="right"><a href="assistants-api.md">ENG</a> | <strong>PT</strong></p>

# API compatível com a OpenAI (`/v1`)

[← Voltar ao README](../../README.pt-BR.md)

## TL;DR

- **O que é:** a Assistants API da OpenAI no seu servidor. Troque a URL base, a chave e o `assistant_id`, e o cliente continua funcionando.
- **Funciona:** assistants, threads, messages, runs com polling, run steps, arquivos, vector stores e `file_search`.
- **Não funciona:** streaming no `/v1`, `code_interpreter`, `tool_choice` e `response_format`.

---

Clientes da Assistants API da OpenAI podem apontar para este servidor mudando só a URL base, a chave e o `assistant_id`. Assistants, threads, messages, runs (com polling) e run steps estão implementados; streaming, não. Cabeçalhos extras, como `OpenAI-Beta: assistants=v2`, são aceitos e ignorados.

| Método | Caminho | Descrição |
| --- | --- | --- |
| `POST` | `/v1/assistants` | cria; aceita uma exportação da OpenAI como ela é (novo id `asst_`; `code_interpreter` → 400, `retrieval` é ignorado) |
| `GET` | `/v1/assistants` | lista (`limit`, `order`, `after`, `before`) |
| `GET` / `POST` / `DELETE` | `/v1/assistants/{id}` | lê, altera parcialmente, apaga (`assistant.deleted`) |
| `POST` | `/v1/threads` | cria, opcionalmente com `messages` e `metadata` |
| `GET` / `POST` / `DELETE` | `/v1/threads/{id}` | lê, altera `metadata`, apaga (`thread.deleted`) |
| `POST` | `/v1/threads/{id}/messages` | `{"role":"user"\|"assistant","content":"..." ou partes de texto,"metadata"?}` |
| `GET` | `/v1/threads/{id}/messages` | lista as mensagens visíveis, da mais nova à mais antiga (`limit`, `order`, `after`, `before`, `run_id`) |
| `GET` | `/v1/threads/{id}/messages/{msg_id}` | uma mensagem |
| `POST` | `/v1/threads/{id}/runs` | inicia uma run: `assistant_id` e, opcionalmente, `model`, `instructions`, `additional_instructions`, `additional_messages`, `tools`, `parallel_tool_calls`, `temperature`, `top_p`, `metadata` (`stream:true` → 400) |
| `POST` | `/v1/threads/runs` | cria uma thread (`thread.messages`, `thread.metadata`) e inicia uma run nela |
| `GET` | `/v1/threads/{id}/runs` | lista as runs, da mais nova à mais antiga (`limit`, `order`, `after`, `before`) |
| `GET` | `/v1/threads/{id}/runs/{run_id}` | uma run (consulte esta rota no polling) |
| `POST` | `/v1/threads/{id}/runs/{run_id}/submit_tool_outputs` | `{"tool_outputs":[{"tool_call_id","output"}]}` para todas as chamadas pendentes |
| `POST` | `/v1/threads/{id}/runs/{run_id}/cancel` | cancela uma run ativa |
| `GET` | `/v1/threads/{id}/runs/{run_id}/steps` | o que a run fez: as tools chamadas com argumentos e resultados, e a resposta (run steps da OpenAI, mais modelo, tokens, latência e a execução de fluxo de cada tool) |

## Como migrar um cliente da OpenAI

Um cliente escrito para a Assistants API da OpenAI (um SDK, Node-RED, Postman...) migra em quatro passos:

1. **Cadastre o assistant** (envie antes os arquivos dele, se usa `file_search`: os ids de vector store da OpenAI não existem aqui): envie a exportação dele da OpenAI, ou o mesmo JSON usado para criá-lo, para `POST /v1/assistants`. O servidor o cria com um novo id `asst_`; em `model`, use um modelo deste servidor (por exemplo, `openai:gpt-5.4-mini`).
2. **Troque a URL base**: `https://api.openai.com/v1` → `https://<seu-host>/v1`.
3. **Troque a chave**: envie uma chave de `AGENT_API_KEYS` no lugar da chave da OpenAI (`Authorization: Bearer ...`).
4. **Troque o `assistant_id`**: use o id devolvido no passo 1.

Nada mais muda: são as mesmas chamadas, o mesmo polling e o mesmo `submit_tool_outputs`. Os [flows E2E](../../e2e/README.md) são um exemplo: foram escritos para a Assistants API da OpenAI e rodam neste servidor trocando só essas variáveis.

## Diferenças conhecidas em relação à OpenAI

- Sem streaming nas runs do `/v1` (`stream: true` → 400); o `/chat` síncrono tem streaming (veja [Streaming](sync-api.pt-BR.md#streaming)).
- As tools são `function`, [`file_search`](#arquivos-vector-stores-e-file_search) e `mcp`, que os assistants da OpenAI não têm: ela lista tools de um [servidor MCP](mcp.pt-BR.md#na-api) que este servidor executa; `code_interpreter` → 400 (`retrieval` é ignorado). `tool_resources` só tem `file_search`.
- `tool_choice`, `max_prompt_tokens`, `max_completion_tokens`, `truncation_strategy` e `response_format` nas runs são aceitos, mas não têm efeito (voltam como `auto`/`null`).
- As mensagens são só de texto; `attachments` e `annotations` são sempre vazios.
- Uma única instância. Com `AGENT_STORE=memory` (padrão), threads e runs se perdem no restart, e assistants e tools são salvos em `data/`; com `postgres`, tudo sobrevive (veja [Armazenamento](configuration.pt-BR.md#armazenamento)).
- Os erros seguem o formato da OpenAI, mas as mensagens e os valores de `code` são próprios deste servidor.

As threads são as mesmas conversas de `/threads` (uma thread criada de um lado funciona nos dois). As tools `function` do assistant seguem as mesmas regras de nome e schema de `/tools`.

```bash
# cadastra um assistant a partir de uma exportação da OpenAI (exemplo fictício)
curl -s -H "Authorization: Bearer $KEY" -X POST http://localhost:8947/v1/assistants \
  -H "Content-Type: application/json" -d '{
  "id": "asst_from_openai", "object": "assistant", "created_at": 1700000000,
  "name": "Orders support", "model": "openai:gpt-5.4-mini",
  "instructions": "Help customers with their orders.",
  "tools": [{"type": "function", "function": {"name": "get_order_status",
    "parameters": {"type": "object", "properties": {"order_id": {"type": "string"}}, "required": ["order_id"]}}}]
}'
# thread com uma primeira mensagem e, depois, as últimas mensagens
TID=$(curl -s -H "Authorization: Bearer $KEY" -X POST http://localhost:8947/v1/threads \
  -H "Content-Type: application/json" -d '{"messages":[{"role":"user","content":"Hi!"}]}' \
  | sed 's/.*"id":"\([^"]*\)".*/\1/')
curl -s -H "Authorization: Bearer $KEY" "http://localhost:8947/v1/threads/$TID/messages?limit=2"
```

## Arquivos, vector stores e file_search

Um assistant pode pesquisar os seus documentos antes de responder. Os vector stores do `/v1` são as bases de conhecimento do painel, com os mesmos ids. Eles precisam de `AGENT_STORE=postgres` com `pgvector` e de um provedor com embeddings; sem isso, estas rotas devolvem 400 `knowledge_unavailable`.

| Método | Caminho | Descrição |
| --- | --- | --- |
| `POST` / `GET` | `/v1/files` | envia um arquivo (multipart: `file`, `purpose=assistants`), lista |
| `GET` / `DELETE` | `/v1/files/{id}` | lê, apaga (também de todos os vector stores) |
| `GET` | `/v1/files/{id}/content` | baixa |
| `POST` / `GET` | `/v1/vector_stores` | cria (`name`, `file_ids`, `chunking_strategy`, `metadata`), lista |
| `GET` / `POST` / `DELETE` | `/v1/vector_stores/{id}` | lê, altera `name` e `metadata`, apaga (os arquivos ficam) |
| `POST` / `GET` | `/v1/vector_stores/{id}/files` | associa um arquivo (`file_id`), lista (`filter` por status) |
| `GET` / `DELETE` | `/v1/vector_stores/{id}/files/{file_id}` | status e `last_error`; desassocia |
| `POST` / `GET` | `/v1/vector_stores/{id}/file_batches`, `.../{batch_id}`, `.../{batch_id}/files` | associa até 100 arquivos de uma vez, consulta o lote, lista os arquivos dele |
| `POST` | `/v1/vector_stores/{id}/search` | os trechos mais próximos de uma `query` |

Os arquivos são PDF, TXT ou Markdown (UTF-8), de até 20 MB, 500 páginas e 1.000.000 de caracteres. Páginas escaneadas ficam de fora. Os arquivos são divididos em trechos de 600 tokens, com 100 repetidos, a não ser que `chunking_strategy` diga outra coisa.

Para um assistant pesquisar, adicione a tool `file_search` e ligue até 10 vector stores com o mesmo modelo de embedding. O modelo recebe uma tool chamada `search_knowledge` e decide quando usá-la, no `/v1`, no `/chat` e nos canais. `max_num_results` (padrão 5, até 50) e `ranking_options.score_threshold` limitam o que ele lê.

```bash
AUTH="Authorization: Bearer $KEY"; V1=http://localhost:8947/v1
printf 'Exchanges: up to 30 days after the purchase, with the receipt.' > policies.txt
FILE=$(curl -s -H "$AUTH" $V1/files -F purpose=assistants -F file=@policies.txt | jq -r .id)
STORE=$(curl -s -H "$AUTH" -H "Content-Type: application/json" $V1/vector_stores \
  -d "{\"name\":\"Policies\",\"file_ids\":[\"$FILE\"]}" | jq -r .id)
until [ "$(curl -s -H "$AUTH" $V1/vector_stores/$STORE | jq -r .status)" = completed ]; do sleep 1; done
curl -s -H "$AUTH" -H "Content-Type: application/json" $V1/vector_stores/$STORE/search -d '{"query":"how long to exchange?"}'
curl -s -H "$AUTH" -H "Content-Type: application/json" $V1/assistants -d "{
  \"model\": \"openai:gpt-5.4-mini\", \"name\": \"Store\", \"tools\": [{\"type\": \"file_search\"}],
  \"tool_resources\": {\"file_search\": {\"vector_store_ids\": [\"$STORE\"]}}}"
```

[`docs/examples/file_search.py`](../examples/file_search.py) faz o mesmo com o SDK oficial em Python e tem uma conversa.

Não há suporte a: `annotations` (a resposta não traz citações), vector stores ou `attachments` em threads e mensagens (400 na thread, ignorados na mensagem), `filters` e `attributes`, `expires_after` (ignorado) e cancelamento de lote.

## Runs

Uma run executa um assistant em uma thread, em segundo plano. `POST /runs` responde na hora com `status: "queued"`; o cliente consulta `GET /runs/{run_id}` até o status mudar:

| Status | Significado | O que o cliente faz |
| --- | --- | --- |
| `queued`, `in_progress` | esperando ou chamando o modelo | continua consultando |
| `requires_action` | o modelo pediu tools do cliente; `required_action.submit_tool_outputs.tool_calls` lista todas (`function.arguments` é uma string JSON) | executa as tools, faz `POST .../submit_tool_outputs` e continua consultando |
| `cancelling` | o cancelamento foi pedido enquanto o modelo respondia; o modelo para de escrever, e o texto até ali fica como uma mensagem `incomplete` | continua consultando |
| `completed` | pronto; a resposta é a mensagem mais nova da thread (com `run_id` e `assistant_id`) | `GET .../messages?limit=1` |
| `incomplete` | `incomplete_details.reason` diz o motivo: `max_tool_rounds` (`AGENT_MAX_TOOL_ROUNDS`) ou `max_completion_tokens` (a resposta chegou a `AGENT_LLM_MAX_TOKENS`) | |
| `failed` | a chamada ao modelo falhou (`last_error.code`, por exemplo `rate_limit_exceeded`) | |
| `cancelled`, `expired` | cancelada, ou parada em `requires_action` por mais tempo que `AGENT_RUN_EXPIRES` (padrão `600s`); as chamadas pendentes recebem `Tool call cancelled.` / `Tool call expired.` | |

A run usa os próprios `model`, `instructions`, `tools`, `temperature` e `top_p` quando informados; senão, os do assistant. `additional_instructions` são acrescentadas depois de uma linha em branco. Só as tools da run (ou do assistant) e as de sistema chegam ao modelo, nunca o catálogo global de `/tools`. `usage` soma todas as chamadas ao modelo da run e é preenchido quando ela termina. `tool_choice` é aceito e devolvido, mas não é aplicado.

**Chamadas paralelas de tools.** Com `parallel_tool_calls` ligado, o modelo pode pedir várias tools numa resposta (por exemplo dois fluxos), o que economiza uma chamada ao modelo por tool; desligado, pede uma tool por resposta. A run usa o próprio `parallel_tool_calls`; senão, o do assistant; senão, `true`. O `parallel_tool_calls` do assistant (ligado por padrão; não existe no objeto de assistant da OpenAI, que o tem só na run) vale também para o `/chat` e para os canais. As tools pedidas juntas continuam rodando uma depois da outra no servidor, na ordem pedida; as tools do cliente vão todas para `requires_action`. Desligue para modelos que erram os argumentos ao pedir várias tools. O Gemini não tem esse controle.

Uma thread tem no máximo uma run ativa: criar outra run ou acrescentar uma mensagem (`/v1` ou `/chat`, `/tools/result`) enquanto há uma ativa devolve 400 até a run terminar ou ser cancelada. Com `AGENT_STORE=memory`, as runs se perdem no restart (o cliente recebe 404); com `postgres`, sobrevivem a ele (veja [Armazenamento](configuration.pt-BR.md#armazenamento)).

```bash
AID=asst_...   # do POST /v1/assistants acima
H=(-H "Authorization: Bearer $KEY" -H "Content-Type: application/json")
TID=$(curl -s "${H[@]}" -X POST http://localhost:8947/v1/threads \
  -d '{"messages":[{"role":"user","content":"What is the status of order A-1001?"}]}' | jq -r .id)
RID=$(curl -s "${H[@]}" -X POST http://localhost:8947/v1/threads/$TID/runs \
  -d "{\"assistant_id\":\"$AID\"}" | jq -r .id)
# consulte até requires_action
curl -s "${H[@]}" http://localhost:8947/v1/threads/$TID/runs/$RID | jq '.status, .required_action'
# -> "requires_action", {"type":"submit_tool_outputs","submit_tool_outputs":{"tool_calls":[{"id":"call_...",
#    "type":"function","function":{"name":"get_order_status","arguments":"{\"order_id\":\"A-1001\"}"}}]}}
CALL=$(curl -s "${H[@]}" http://localhost:8947/v1/threads/$TID/runs/$RID | jq -r '.required_action.submit_tool_outputs.tool_calls[0].id')
curl -s "${H[@]}" -X POST http://localhost:8947/v1/threads/$TID/runs/$RID/submit_tool_outputs \
  -d "{\"tool_outputs\":[{\"tool_call_id\":\"$CALL\",\"output\":\"shipped\"}]}" | jq .status
# consulte até completed e leia a resposta
curl -s "${H[@]}" http://localhost:8947/v1/threads/$TID/runs/$RID | jq '.status, .usage'
curl -s "${H[@]}" "http://localhost:8947/v1/threads/$TID/messages?limit=1" | jq -r '.data[0].content[0].text.value'
# para cancelar: POST /v1/threads/$TID/runs/$RID/cancel
```
