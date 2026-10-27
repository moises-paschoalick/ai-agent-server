# sync-api Specification

## Purpose

Contrato HTTP síncrono consumido pelo front-web e pelos testes para criar e gerenciar conversas e conversar com o agente, protegido por API key (ver `api-auth`) e em JSON snake_case.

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
- **WHEN** o cliente envia `POST /chat` com um `conversation_id` que não existe
- **THEN** a resposta é 404 com `code` `not_found`
- **AND** `GET /threads` não passa a conter esse id

#### Scenario: Resultado de tool em conversa inexistente
- **WHEN** o cliente envia `POST /tools/result` com um `conversation_id` que não existe
- **THEN** a resposta é 404 com `code` `not_found` e o modelo não é chamado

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
O sistema SHALL responder a `POST /chat` com `{"conversation_id","prompt"}` (ambos obrigatórios, senão 400) gravando a mensagem do usuário e executando o motor do agente com o modelo e o prompt de sistema globais e o catálogo de tools. Uma resposta em texto devolve 200 `{"type":"message","content":"<texto>","metadata":{"latency_ms","total_tokens","model"}}`.

#### Scenario: Resposta do modelo
- **WHEN** o cliente envia `POST /chat` numa conversa existente e o modelo responde "Olá!"
- **THEN** a resposta é 200 com `type` `message` e `content` "Olá!"
- **AND** `metadata` traz `latency_ms` maior ou igual a zero, `total_tokens` e o `model` que respondeu

#### Scenario: System tool usada
- **WHEN** o modelo pede `get_current_datetime` e depois responde em texto
- **THEN** a resposta é 200 com `type` `message` e o texto final do modelo

#### Scenario: Campo antigo
- **WHEN** o cliente envia `{"conversationId":"thread_x","prompt":"oi"}`
- **THEN** a resposta é 400 com `code` `invalid_request`

### Requirement: Limite de rodadas no chat
Quando a execução terminar pelo limite de rodadas, o `POST /chat` e o `POST /tools/result` SHALL responder 200 com `type` `message` e o aviso gravado no histórico como `content`. As rodadas contam desde a última mensagem do usuário, incluindo as retomadas por `/tools/result`.

#### Scenario: Limite atingido
- **WHEN** o motor termina incompleto por `max_tool_rounds`
- **THEN** a resposta é 200 com `type` `message` e o aviso de limite em `content`

### Requirement: Erros do modelo no chat
Quando a execução terminar com falha, o `POST /chat` e o `POST /tools/result` SHALL responder no formato de erro síncrono com 429 `rate_limit_exceeded`, 504 `timeout` ou 502 `server_error`, conforme o código da falha.

#### Scenario: Timeout
- **WHEN** a chamada ao modelo excede o tempo limite
- **THEN** a resposta é 504 com `code` `timeout`

### Requirement: Pedido de tool do cliente
Quando o modelo pedir uma tool dinâmica, o `POST /chat` SHALL responder 200 `{"type":"tool_call","tool":"<nome>","tool_input":<argumentos como objeto JSON>,"tool_call_id":"<id>"}`, deixando a tool call pendente na conversa.

#### Scenario: Tool do cliente
- **WHEN** o modelo pede `get_order_status` com argumentos `{"order_id":"A-1001"}`
- **THEN** a resposta é 200 com `type` `tool_call`, `tool` `get_order_status`, `tool_input` `{"order_id":"A-1001"}` e um `tool_call_id`

#### Scenario: Usuário segue sem devolver o resultado
- **WHEN** há uma tool call pendente e o cliente envia uma nova mensagem em `POST /chat`
- **THEN** a pendente é fechada com `Tool call not executed.` e a conversa continua normalmente

### Requirement: Resultado de tool do cliente
O sistema SHALL aceitar `POST /tools/result` com `{"conversation_id","tool_name","tool_output","tool_call_id"?}`, gravar `tool_output` como resultado da tool call pendente e retomar a conversa, respondendo no mesmo formato do `/chat`. `tool_output` vazio (`""`) é válido; ausente ou nulo responde 400.

#### Scenario: Ciclo completo
- **WHEN** o `/chat` devolveu `tool_call` de `get_order_status` e o cliente envia `POST /tools/result` com `tool_output` "shipped" e o modelo então responde "Seu pedido foi enviado."
- **THEN** a resposta é 200 com `type` `message` e `content` "Seu pedido foi enviado."
- **AND** o modelo recebeu o resultado "shipped" associado à tool call

#### Scenario: Saída vazia
- **WHEN** o cliente envia `tool_output` `""`
- **THEN** o resultado vazio é gravado e a conversa é retomada

#### Scenario: Saída ausente
- **WHEN** o cliente envia `POST /tools/result` sem `tool_output`
- **THEN** a resposta é 400 com `code` `invalid_request`

### Requirement: Escolha da tool call pendente
Sem `tool_call_id`, o resultado SHALL ser associado à tool call pendente mais antiga. Um `tool_call_id` que não esteja pendente, ou a ausência de tool calls pendentes, responde 409 `conflict`; um `tool_name` diferente do nome da tool call escolhida responde 400.

#### Scenario: Sem id
- **WHEN** há uma tool call pendente e o cliente envia o resultado sem `tool_call_id`
- **THEN** o resultado é associado a ela

#### Scenario: Id repetido
- **WHEN** o cliente envia de novo um resultado para um `tool_call_id` que já recebeu resultado
- **THEN** a resposta é 409 com `code` `conflict`

#### Scenario: Nome diferente
- **WHEN** a pendente é `get_order_status` e o cliente envia `tool_name` `get_weather`
- **THEN** a resposta é 400 com `code` `invalid_request`

### Requirement: Várias tools do cliente entregues uma por vez
Quando o modelo pedir N tools dinâmicas no mesmo turno, o sistema SHALL entregar uma `tool_call` por resposta, em ordem, e só chamar o modelo de novo depois que todas tiverem resultado.

#### Scenario: Duas tools no mesmo turno
- **WHEN** o modelo pede `get_weather` e `get_order_status` na mesma resposta
- **THEN** o `/chat` devolve `tool_call` de `get_weather`
- **AND** o resultado de `get_weather` em `/tools/result` devolve `tool_call` de `get_order_status` sem chamar o modelo
- **AND** o resultado de `get_order_status` chama o modelo uma vez, com os dois resultados

### Requirement: Prompt de sistema global
O sistema SHALL expor `GET /system-prompt` → `{"system_prompt":"<texto>"}` e aceitar `PUT /system-prompt` com `{"system_prompt":"<texto>"}`, que passa a valer para as próximas chamadas do `/chat` até o próximo reinício. O valor inicial vem de `agent.chat.system-prompt`; texto vazio significa sem prompt de sistema; ausente, nulo ou acima de 20.000 caracteres responde 400.

#### Scenario: Trocar o prompt
- **WHEN** o cliente envia `PUT /system-prompt` com "Responda como um pirata." e depois `POST /chat`
- **THEN** o modelo recebe "Responda como um pirata." como mensagem de sistema

### Requirement: Modelo global
O sistema SHALL expor `GET /model` → `{"model":"<valor>"}` e aceitar `PUT /model` com `{"model":"<valor>"}` nos formatos de modelo dos provedores, que passa a valer para as próximas chamadas do `/chat` até o próximo reinício. O valor inicial é `agent.llm.default`; vazio volta ao padrão; provedor declarado sem chave responde 400 com a mensagem `Provider '<id>' is not configured.`

#### Scenario: Trocar o modelo
- **WHEN** o cliente envia `PUT /model` com `stub:outro` e depois `POST /chat`
- **THEN** a chamada vai para o modelo `outro` do provedor `stub`

#### Scenario: Provedor inativo
- **WHEN** o cliente envia `PUT /model` com `anthropic:claude-sonnet-4-5` e o provedor `anthropic` está sem chave
- **THEN** a resposta é 400 e `GET /model` continua com o valor anterior

### Requirement: Chat bloqueado por run ativa
Enquanto a thread tiver uma run ativa do /v1, `POST /chat` e `POST /tools/result` nessa thread SHALL responder 400 com `code` `invalid_request` e a mensagem `Can't add messages to <thread_id> while a run <run_id> is active.`, sem gravar nada nem chamar o modelo.

#### Scenario: Chat durante uma run
- **WHEN** a thread tem uma run em `requires_action` e o cliente envia `POST /chat` nela
- **THEN** a resposta é 400 e o modelo não é chamado

### Requirement: Lista de modelos
O sistema SHALL expor `GET /models` → lista de strings, sem duplicatas, nesta ordem:
1. o modelo padrão (`agent.llm.default`);
2. os aliases configurados;
3. os modelos declarados em `agent.llm.providers.<id>.models` de cada provedor ativo, no formato `<id>:<modelo>`.

Provedores sem chave não entram. Como as demais rotas, exige a API key.

#### Scenario: Padrão, alias e provedor
- **WHEN** o padrão é `openai:gpt-5.4-mini`, existe o alias `fast` e o provedor ativo `openai` declara `gpt-5.4-mini` e `gpt-5.4`
- **THEN** `GET /models` devolve `["openai:gpt-5.4-mini","fast","openai:gpt-5.4"]`

#### Scenario: Provedor inativo
- **WHEN** o provedor `anthropic` declara modelos mas está sem chave
- **THEN** nenhum modelo `anthropic:` aparece na lista
