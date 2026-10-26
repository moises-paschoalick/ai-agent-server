# v1-threads-messages Specification

## Purpose

Threads e mensagens no formato da OpenAI Assistants API, sobre as mesmas conversas do contrato síncrono, para que clientes /v1 criem conversas, enviem mensagens e leiam as respostas com paginação.

## Requirements

### Requirement: Criação de thread
O sistema SHALL criar uma thread em `POST /v1/threads` (corpo opcional `{"messages"?, "metadata"?}`) e responder 200 com `{"id":"thread_...","object":"thread","created_at","metadata","tool_resources":{}}`. Mensagens iniciais são gravadas em ordem, com as mesmas regras de `POST /v1/threads/{id}/messages`. `tool_resources` é sempre `{}`.

#### Scenario: Thread vazia
- **WHEN** o cliente envia `POST /v1/threads` sem corpo
- **THEN** a resposta é 200 com `id` casando `^thread_[A-Za-z0-9]{24}$`, `object` `thread`, `metadata` `{}` e `tool_resources` `{}`

#### Scenario: Thread com mensagens
- **WHEN** o cliente cria uma thread com duas mensagens de usuário
- **THEN** `GET /v1/threads/{id}/messages?order=asc` devolve as duas na ordem enviada

### Requirement: Threads compartilhadas com o contrato síncrono
Threads SHALL ser as mesmas conversas do contrato síncrono: uma thread criada em `/threads` é acessível em `/v1/threads/{id}` e vice-versa.

#### Scenario: Thread criada no síncrono
- **WHEN** o cliente cria uma conversa em `POST /threads` e consulta `GET /v1/threads/{id}`
- **THEN** a resposta é 200 com `object` `thread`

### Requirement: Consulta, metadata e remoção de thread
O sistema SHALL responder `GET /v1/threads/{id}` com a thread, aceitar `POST /v1/threads/{id}` com `{"metadata"}` substituindo a metadata, e `DELETE /v1/threads/{id}` com `{"id","object":"thread.deleted","deleted":true}`. Thread inexistente → 404 `No thread found with id '<id>'.` Metadata segue os limites de 16 chaves, 64 caracteres por chave e 512 por valor.

#### Scenario: Atualizar metadata
- **WHEN** o cliente envia `POST /v1/threads/{id}` com `{"metadata":{"user":"u-1"}}`
- **THEN** a resposta é 200 com `metadata` `{"user":"u-1"}`

#### Scenario: Thread inexistente
- **WHEN** o cliente envia `GET /v1/threads/thread_nao_existe`
- **THEN** a resposta é 404 no formato /v1 com a mensagem `No thread found with id 'thread_nao_existe'.`

### Requirement: Criação de mensagem
`POST /v1/threads/{id}/messages` com `{"role":"user"|"assistant","content","metadata"?}` SHALL gravar a mensagem e responder 200 com o objeto `thread.message`. `content` é uma string ou uma lista de partes `{"type":"text","text":"..."}` (unidas por quebra de linha). Outro `role`, `content` vazio ou ausente, partes de imagem ou `attachments` não vazios → 400.

#### Scenario: Conteúdo como string
- **WHEN** o cliente envia `{"role":"user","content":"Olá"}`
- **THEN** a resposta é 200 com `content` `[{"type":"text","text":{"value":"Olá","annotations":[]}}]`

#### Scenario: Conteúdo em partes
- **WHEN** o cliente envia `content` `[{"type":"text","text":"a"},{"type":"text","text":"b"}]`
- **THEN** o valor gravado é `a\nb`

#### Scenario: Imagem
- **WHEN** o cliente envia uma parte `{"type":"image_url",...}`
- **THEN** a resposta é 400

### Requirement: Objeto de mensagem
Cada mensagem SHALL ser representada como `{"id":"msg_...","object":"thread.message","created_at","thread_id","status","incomplete_details","completed_at","incomplete_at","role","content":[{"type":"text","text":{"value","annotations":[]}}],"assistant_id","run_id","attachments":[],"metadata"}`, com `assistant_id` e `run_id` `null` quando não houver; só mensagens visíveis (do usuário e respostas de texto) aparecem no /v1.

#### Scenario: Conversa do síncrono com system tool
- **WHEN** uma thread tem uma pergunta, uma tool call interna e a resposta em texto
- **THEN** `GET /v1/threads/{id}/messages` lista só a pergunta e a resposta

### Requirement: Listagem e consulta de mensagens
`GET /v1/threads/{id}/messages` SHALL devolver a lista paginada de mensagens visíveis, da mais nova para a mais antiga por padrão, aceitando o filtro `run_id`; `GET /v1/threads/{id}/messages/{msg_id}` devolve uma mensagem ou 404 `No message found with id '<msg_id>'.`

#### Scenario: Última resposta
- **WHEN** a thread tem a pergunta e a resposta, e o cliente envia `GET /v1/threads/{id}/messages?limit=2`
- **THEN** `data[0].content[0].text.value` é a resposta

### Requirement: Paginação de listas do /v1
Listas do /v1 SHALL ter o formato `{"object":"list","data","first_id","last_id","has_more"}` e aceitar `limit` (1 a 100, padrão 20), `order` (`desc` padrão ou `asc`), `after` e `before` (ids do item a partir do qual paginar). `limit` fora da faixa ou `order` inválido → 400; lista vazia tem `first_id` e `last_id` `null`.

#### Scenario: Duas páginas
- **WHEN** há 3 mensagens e o cliente pede `limit=2`
- **THEN** a primeira página tem 2 itens e `has_more` `true`
- **AND** pedir `after=<last_id>` devolve o item restante com `has_more` `false`

#### Scenario: Limite inválido
- **WHEN** o cliente pede `limit=101`
- **THEN** a resposta é 400

### Requirement: Headers extras ignorados
Headers de versão ou organização enviados por clientes da OpenAI (por exemplo `OpenAI-Beta: assistants=v2`, `OpenAI-Organization`) SHALL ser aceitos e não alterar o resultado.

#### Scenario: OpenAI-Beta
- **WHEN** o cliente envia `POST /v1/threads` com `OpenAI-Beta: assistants=v2`
- **THEN** a resposta é a mesma de uma chamada sem o header

### Requirement: Mensagem com run ativa recusada
Enquanto a thread tiver uma run ativa, `POST /v1/threads/{id}/messages` SHALL responder 400 com a mensagem `Can't add messages to <thread_id> while a run <run_id> is active.` e não gravar a mensagem.

#### Scenario: Run em requires_action
- **WHEN** a thread tem uma run em `requires_action` e o cliente envia uma mensagem
- **THEN** a resposta é 400 citando a run ativa
- **AND** depois de cancelar a run, a mesma mensagem é aceita

### Requirement: Status da mensagem
Toda mensagem do /v1 SHALL estar completa: `status` `completed`, `completed_at` igual a `created_at`, e `incomplete_details` e `incomplete_at` `null`.

#### Scenario: Campos de status da mensagem
- **WHEN** o cliente cria uma mensagem
- **THEN** a resposta tem `status` `completed`, `completed_at` igual a `created_at`, e `incomplete_details` e `incomplete_at` `null`
