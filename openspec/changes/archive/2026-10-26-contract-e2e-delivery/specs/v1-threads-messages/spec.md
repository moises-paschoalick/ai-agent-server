# Spec Delta

## MODIFIED Requirements

### Requirement: Criação de thread
O sistema SHALL criar uma thread em `POST /v1/threads` (corpo opcional `{"messages"?, "metadata"?}`) e responder 200 com `{"id":"thread_...","object":"thread","created_at","metadata","tool_resources":{}}`. Mensagens iniciais são gravadas em ordem, com as mesmas regras de `POST /v1/threads/{id}/messages`. `tool_resources` é sempre `{}`.

#### Scenario: Thread vazia
- **WHEN** o cliente envia `POST /v1/threads` sem corpo
- **THEN** a resposta é 200 com `id` casando `^thread_[A-Za-z0-9]{24}$`, `object` `thread`, `metadata` `{}` e `tool_resources` `{}`

#### Scenario: Thread com mensagens
- **WHEN** o cliente cria uma thread com duas mensagens de usuário
- **THEN** `GET /v1/threads/{id}/messages?order=asc` devolve as duas na ordem enviada

### Requirement: Objeto de mensagem
Cada mensagem SHALL ser representada como `{"id":"msg_...","object":"thread.message","created_at","thread_id","status","incomplete_details","completed_at","incomplete_at","role","content":[{"type":"text","text":{"value","annotations":[]}}],"assistant_id","run_id","attachments":[],"metadata"}`, com `assistant_id` e `run_id` `null` quando não houver; só mensagens visíveis (do usuário e respostas de texto) aparecem no /v1.

#### Scenario: Conversa do síncrono com system tool
- **WHEN** uma thread tem uma pergunta, uma tool call interna e a resposta em texto
- **THEN** `GET /v1/threads/{id}/messages` lista só a pergunta e a resposta

## ADDED Requirements

### Requirement: Status da mensagem
Toda mensagem do /v1 SHALL estar completa: `status` `completed`, `completed_at` igual a `created_at`, e `incomplete_details` e `incomplete_at` `null`.

#### Scenario: Campos de status da mensagem
- **WHEN** o cliente cria uma mensagem
- **THEN** a resposta tem `status` `completed`, `completed_at` igual a `created_at`, e `incomplete_details` e `incomplete_at` `null`
