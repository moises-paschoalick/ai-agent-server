# Spec Delta

## MODIFIED Requirements

### Requirement: Histórico de conversa existente
O sistema SHALL devolver em `GET /threads/{id}/history` 200 com as mensagens visíveis da conversa (do usuário e respostas de texto do assistente), em ordem de criação, cada uma com `role` e `content`; tool calls e resultados de tool não aparecem.

#### Scenario: Thread nova sem mensagens
- **WHEN** o cliente consulta o histórico de uma thread recém-criada
- **THEN** a resposta é 200 com lista vazia

#### Scenario: Conversa com system tool
- **WHEN** o usuário envia uma mensagem, o modelo usa `get_current_datetime` e depois responde em texto
- **THEN** o histórico tem exatamente duas mensagens: a do usuário e a resposta em texto

## ADDED Requirements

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
