# 007 — /v1: assistants, threads e messages

**Fase:** 6 · **Depende de:** 002, 004, 006 · **Change OpenSpec sugerida:** `v1-assistants-threads`
**Fonte:** `docs/prds/agentcore-master-spec.md` §8.3, §12.1–12.5, §14, PRD 002 RF-02/RF-04/RF-07
**Status:** concluída (change `archive/2026-10-26-v1-assistants-threads`) · D-13 confirmada · Q-2: assistants em disco por padrão

## Objetivo

Expor a parte "sem run" da API de Assistants no formato OpenAI: cadastro de assistants a partir de export, threads e mensagens com paginação, e erros no formato /v1.

## Escopo

**Dentro:** DTOs v1 (records snake_case), paginação, formato de erro /v1 no `ApiErrorAdvice`, `Assistant*`, `ThreadsController`, `MessagesController`.

**Fora:** runs (feature 008). A regra "mensagem com run ativa → 400" é implementada aqui como gancho e coberta na 008.

## Requisitos

| ID | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-V01 | Assistants | CRUD abaixo; aceita export como está; id/object/created_at ignorados; `model` validado pela feature 002 |
| RF-V03 | Threads e messages | Rotas abaixo; snake_case; paginação; só mensagens visíveis |
| RF-F04 (v1) | Erros /v1 | `ApiErrorAdvice` (pelo caminho) com `{"error":{"message","type","param","code"}}`; 404 de rota /v1 em JSON |

## Detalhes

**Regras gerais:** campos nulos serializados como `null` (`@JsonInclude(ALWAYS)`); campos desconhecidos e headers extras ignorados; datas em epoch segundos; listas `{"object":"list","data","first_id","last_id","has_more"}` com `limit` (1–100, padrão 20), `order` (`desc` padrão), `after`, `before`.

**Assistants:**

| Chamada | Comportamento |
| --- | --- |
| `POST /v1/assistants` | cria com `asst_` + 24 |
| `GET /v1/assistants` | lista paginada |
| `GET /v1/assistants/{id}` | 404 `No assistant found with id '<id>'.` |
| `POST /v1/assistants/{id}` | merge parcial |
| `DELETE /v1/assistants/{id}` | `{"id","object":"assistant.deleted","deleted":true}` |

- `code_interpreter` / `file_search` → 400 `Tool type '<tipo>' is not supported.`; `retrieval` ignorada.
- `response_format` diferente de `"auto"`/`{type:"text"}` aceito e ignorado.
- Assistant usa só as próprias tools + system tools.
- Persistência: `data/assistants.json` com escrita atômica, ou só memória com `agent.assistants.persist=false`.

**Threads:** `POST /v1/threads {messages?, metadata?}`, `GET`, `POST` (metadata), `DELETE` → `thread.deleted`; inexistente → 404 `No thread found with id '<id>'.`

**Messages:** `POST /v1/threads/{id}/messages {role, content, metadata?}` com `content` string ou `[{"type":"text","text":"..."}]`; `image_*` ou `attachments` não vazios → 400. `GET` lista (filtro `run_id`) e `GET` por id. Objeto completo no master §12.5.

**Erros /v1:** tabela de exceções no master §14.1; `ActiveRunException` → 400 com `code: null`.

## Arquivos afetados

- novos: `api/v1/*`, `api/v1/dto/*`, `assistants/*`, `errors/ApiErrorAdvice.java (formato escolhido pelo caminho)`

## Testes

- T-10: export com id/object/created_at descartados (CA-02).
- T-11: `code_interpreter` / `file_search` → 400; `retrieval` ignorada.
- T-12 (parte): rota /v1 inexistente → 404 JSON.
- Paginação: `limit`, `order`, `after`, `before`.
- Fixtures de contrato: assistant, thread, message, list, error.

## Questões abertas

- Q-2: respondida, `agent.assistants.persist=true` por padrão; `false` para dados reais.
