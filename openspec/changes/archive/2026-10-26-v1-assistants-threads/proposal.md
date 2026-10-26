# Proposal

## Why

O objetivo do projeto é que um cliente da OpenAI Assistants API (por exemplo um fluxo Node-RED) funcione contra este servidor trocando só a base URL, a chave e o `assistant_id`. Até aqui só existe o contrato síncrono. Esta change entrega a parte do `/v1` que não depende de runs: cadastro de assistants (inclusive a partir de um export da OpenAI), threads e mensagens, com paginação e erros no formato da OpenAI. As runs vêm na 008, sobre esta base. Ver `docs/features/007-v1-assistants-threads-messages.md` e o master spec, §12.1–12.5. Decisões desta change: D-13 confirmada (formato de erro escolhido pelo caminho); Q-2 (assistants em disco por padrão); tools de assistants validadas como as do `/tools`.

## What Changes

- `POST/GET /v1/assistants`, `GET/POST/DELETE /v1/assistants/{id}`:
  - aceita o JSON exportado da OpenAI como está, gerando id novo `asst_` + 24;
  - `code_interpreter` e `file_search` → 400; `retrieval` é ignorada;
  - tools `function` validadas com as regras do `/tools`;
  - `model` validado pelo roteamento de provedores.
- Assistants persistidos em `data/assistants.json` com escrita atômica; `AGENT_ASSISTANTS_PERSIST=false` deixa só em memória.
- `POST /v1/threads` (com `messages` e `metadata` opcionais) e `GET/POST/DELETE /v1/threads/{id}`, no mesmo `ConversationStore` do contrato síncrono (Q-10).
- `POST/GET /v1/threads/{id}/messages` e `GET /v1/threads/{id}/messages/{msg_id}`, no formato `thread.message`, só com mensagens visíveis; conteúdo de imagem ou anexos → 400.
- Listas `{"object":"list","data","first_id","last_id","has_more"}` com `limit`, `order`, `after` e `before`.
- Erros sob `/v1/` no formato `{"error":{"message","type","param","code"}}`, inclusive JSON inválido, 404 de rota e 405; as demais rotas mantêm o formato síncrono.
- Headers extras de versão/beta (por exemplo `OpenAI-Beta`) são aceitos e ignorados (CA-08).

Fora desta change: runs, `submit_tool_outputs`, cancel e expiração (008), incluindo a recusa de mensagem com run ativa; files, vector stores e streaming.

## Capabilities

### New Capabilities

- `v1-assistants`: cadastro, consulta, atualização parcial, remoção e persistência de assistants, com as regras de tools e model.
- `v1-threads-messages`: threads e mensagens do `/v1`, formato dos objetos, paginação e compatibilidade com headers extras.

### Modified Capabilities

- `error-handling`: passa a definir o formato de erro das rotas `/v1/`.

## Impact

- Código: novo pacote `api.v1` (controllers e DTOs em snake_case), pacote `assistants`; `ConversationStore` guarda `created_at` e `metadata` por thread; `StoredMessage` ganha `metadata`; o tratador de erros escolhe o formato pelo caminho.
- Configuração: `agent.assistants.persist` (`AGENT_ASSISTANTS_PERSIST`, padrão `true`).
- Contrato síncrono: sem mudança visível.
- Dependências: nenhuma nova.
