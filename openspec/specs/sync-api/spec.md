# sync-api Specification

## Purpose

Contrato HTTP síncrono consumido pelo front-web e pelos testes para criar e gerenciar conversas e conversar com o agente, sem autenticação e em JSON snake_case.

## Requirements

### Requirement: Criação de thread com id no formato do contrato
O sistema SHALL criar uma conversa vazia em `POST /threads` e devolver 200 com `{"conversation_id": "<id>"}`, em que `<id>` é `thread_` seguido de 24 caracteres alfanuméricos gerados de forma criptograficamente segura.

#### Scenario: Criar thread
- **WHEN** o cliente envia `POST /threads`
- **THEN** a resposta é 200 com `conversation_id` que casa com `^thread_[A-Za-z0-9]{24}$`

#### Scenario: Ids distintos
- **WHEN** o cliente cria duas threads seguidas
- **THEN** os dois `conversation_id` são diferentes

### Requirement: Listagem de threads
O sistema SHALL devolver em `GET /threads` 200 com a lista dos ids de todas as conversas existentes.

#### Scenario: Thread criada aparece na lista
- **WHEN** o cliente cria uma thread e chama `GET /threads`
- **THEN** a lista contém o `conversation_id` criado

### Requirement: Histórico de conversa existente
O sistema SHALL devolver em `GET /threads/{id}/history` 200 com as mensagens da conversa, em ordem de criação.

#### Scenario: Thread nova sem mensagens
- **WHEN** o cliente consulta o histórico de uma thread recém-criada
- **THEN** a resposta é 200 com lista vazia

### Requirement: Conversa inexistente responde 404
O sistema SHALL responder 404 no formato de erro síncrono, com `code` `not_found`, a qualquer operação sobre uma conversa que não existe, sem criá-la implicitamente.

#### Scenario: Histórico de id desconhecido
- **WHEN** o cliente envia `GET /threads/thread_inexistente/history`
- **THEN** a resposta é 404 com `{"error":{"message":"...","code":"not_found"}}`

#### Scenario: Chat em conversa inexistente
- **WHEN** o cliente envia `POST /chat` com um `conversationId` que não existe
- **THEN** a resposta é 404 com `code` `not_found`
- **AND** `GET /threads` não passa a conter esse id

### Requirement: Remoção de thread
O sistema SHALL remover a conversa em `DELETE /threads/{id}` e responder 200 com `{"message":"Thread deleted"}`; para id desconhecido SHALL responder 404 com `code` `not_found`.

#### Scenario: Remover thread existente
- **WHEN** o cliente cria uma thread e envia `DELETE /threads/{id}`
- **THEN** a resposta é 200 com `{"message":"Thread deleted"}`
- **AND** `GET /threads/{id}/history` passa a responder 404

#### Scenario: Remover thread inexistente
- **WHEN** o cliente envia `DELETE /threads/thread_inexistente`
- **THEN** a resposta é 404 com `code` `not_found`
