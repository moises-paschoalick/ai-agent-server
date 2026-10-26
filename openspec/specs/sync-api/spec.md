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
O sistema SHALL devolver em `GET /threads/{id}/history` 200 com as mensagens visíveis da conversa (do usuário e respostas de texto do assistente), em ordem de criação, cada uma com `role` e `content`; tool calls e resultados de tool não aparecem.

#### Scenario: Thread nova sem mensagens
- **WHEN** o cliente consulta o histórico de uma thread recém-criada
- **THEN** a resposta é 200 com lista vazia

#### Scenario: Conversa com system tool
- **WHEN** o usuário envia uma mensagem, o modelo usa `get_current_datetime` e depois responde em texto
- **THEN** o histórico tem exatamente duas mensagens: a do usuário e a resposta em texto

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

### Requirement: Chat responde com o modelo
O sistema SHALL responder a `POST /chat` com `{"conversationId","prompt"}` gravando a mensagem do usuário, executando o motor do agente com o modelo padrão, as instruções de `agent.chat.system-prompt` (quando houver) e o catálogo de tools, e devolvendo 200 `{"text": "<resposta>"}`.

#### Scenario: Resposta do modelo
- **WHEN** o cliente envia `POST /chat` numa conversa existente e o modelo responde "Olá!"
- **THEN** a resposta é 200 com `{"text":"Olá!"}`

#### Scenario: System tool usada
- **WHEN** o modelo pede `get_current_datetime` e depois responde em texto
- **THEN** a resposta é 200 com o texto final do modelo

### Requirement: Tool do cliente no chat ainda não suportada
Enquanto o ciclo de tool do cliente não existir no contrato síncrono, quando o modelo pedir uma tool dinâmica o `POST /chat` SHALL responder 200 com um `text` informando o nome da tool pedida e que tools do cliente ainda não são suportadas neste endpoint.

#### Scenario: Modelo pede tool dinâmica
- **WHEN** o modelo pede `get_order_status`
- **THEN** a resposta é 200 com `text` contendo `get_order_status`

### Requirement: Limite de rodadas no chat
Quando a execução terminar pelo limite de rodadas, o `POST /chat` SHALL responder 200 com o aviso gravado no histórico como `text`.

#### Scenario: Limite atingido
- **WHEN** o motor termina incompleto por `max_tool_rounds`
- **THEN** a resposta é 200 com o aviso de limite em `text`

### Requirement: Erros do modelo no chat
Quando a execução terminar com falha, o `POST /chat` SHALL responder no formato de erro síncrono com 429 `rate_limit_exceeded`, 504 `timeout` ou 502 `server_error`, conforme o código da falha.

#### Scenario: Timeout
- **WHEN** a chamada ao modelo excede o tempo limite
- **THEN** a resposta é 504 com `code` `timeout`
