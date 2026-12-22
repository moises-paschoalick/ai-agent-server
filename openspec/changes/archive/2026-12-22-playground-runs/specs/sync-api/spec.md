## MODIFIED Requirements

### Requirement: Chat bloqueado por run ativa
Enquanto a thread tiver uma run ativa do /v1, `POST /chat` e `POST /tools/result` nessa thread SHALL responder 400 com `code` `invalid_request` e a mensagem `Can't add messages to <thread_id> while a run <run_id> is active.`, sem gravar nada nem chamar o modelo. As runs do playground (`metadata.source` `playground`) não contam para essa regra nem para a de uma run ativa por thread do /v1.

#### Scenario: Chat durante uma run
- **WHEN** a thread tem uma run do /v1 em `requires_action` e o cliente envia `POST /chat` nela
- **THEN** a resposta é 400 e o modelo não é chamado

#### Scenario: Chat depois de uma run do playground pausada
- **WHEN** a thread tem uma run do playground em `requires_action` e o cliente envia `POST /chat` nela
- **THEN** a mensagem é aceita, a run pausada vai para `cancelled`, as tool calls pendentes recebem o resultado de não executada e uma run nova do playground começa

## ADDED Requirements

### Requirement: Run do playground
Cada `POST /chat` aceito SHALL gravar uma run na thread com `metadata` `{"source":"playground"}`, o `assistant_id` da mensagem (ou null) e o modelo. Ela começa `in_progress` e termina nos estados de uma run do /v1: `completed`, `incomplete` (`max_tool_rounds`), `failed` com `last_error`, `cancelled` (o cliente do streaming desconectou) ou `requires_action` (tool do cliente). As respostas do `POST /chat` não mudam.

#### Scenario: Falha do modelo
- **WHEN** o modelo responde com erro a um `POST /chat`
- **THEN** a resposta é o erro de hoje e a run fica `failed` com `last_error`

### Requirement: Passos da run do playground
O `usage` da run do playground SHALL somar as chamadas ao modelo da run, e as mensagens e os eventos de auditoria da execução SHALL levar o id da run, de modo que `GET /v1/threads/{t}/runs/{r}/steps` mostre as tools chamadas, com argumentos, resultado, tipo e duração, como numa run do /v1.

#### Scenario: Mensagem com tool de fluxo
- **WHEN** o cliente envia `POST /chat` com `assistant_id` de um assistant com o fluxo publicado `consultar_pedido` e o modelo o chama
- **THEN** a resposta é a de hoje, a thread tem uma run `completed` com `metadata.source` `playground`, e os passos dela mostram a chamada de `consultar_pedido` com argumentos, resultado e tipo `flow`

### Requirement: Continuação da run do playground
`POST /tools/result` SHALL gravar o resultado na run do playground em `requires_action` da thread; quando a última tool call pendente recebe o resultado, a mesma run volta a `in_progress`, continua a execução e termina como em **Run do playground**, somando o uso. Enquanto faltam resultados, a run continua `requires_action`. A run do playground não expira: só uma mensagem nova, ou uma mensagem ou run do /v1 na thread, a encerram antes do resultado, como `cancelled`.

#### Scenario: Tool do cliente
- **WHEN** o modelo pede a tool do cliente `buscar_cep` num `POST /chat` e o cliente envia o resultado pelo `POST /tools/result`
- **THEN** a run passa por `requires_action`, depois termina `completed`, e os passos mostram `buscar_cep` com tipo `client` e o resultado enviado

### Requirement: Lista do playground
O sistema SHALL expor `GET /playground/messages?assistant_id=&limit=&before=`, com a API key, devolvendo `{"data":[...],"has_more"}` com as runs do playground, mais recentes primeiro. `limit` tem padrão 50 e máximo 100; `before` é o id da última run da página anterior, e um `before` desconhecido responde 400. `assistant_id` filtra pelo assistant; `assistant_id=none` lista os envios sem assistant.

#### Scenario: Página seguinte
- **WHEN** há 60 envios e o cliente lê a lista sem `limit` e depois com `before` igual ao último `run_id` recebido
- **THEN** a primeira página tem 50 itens e `has_more` true, e a segunda tem os 10 restantes e `has_more` false

### Requirement: Itens da lista do playground
Cada item de `GET /playground/messages` SHALL trazer os campos da run (`run_id`, `thread_id`, `assistant_id`, `status`, `model`, `created_at`, `completed_at`, `usage`, `last_error`, `incomplete_reason`); `input`, com o texto que começou a run (até 2000 caracteres, com `input_truncated`) e as contagens de imagens e arquivos; `tools` `{"count","failed","names"}`; e `answer`, o começo da resposta (até 300 caracteres) ou null.

#### Scenario: Tool com erro na lista
- **WHEN** um envio chamou `consultar_pedido`, cujo fluxo terminou em erro
- **THEN** o item tem `tools` `{"count":1,"failed":1,"names":["consultar_pedido"]}`; uma tool de sistema com erro ou uma tool não executada também conta como falha

#### Scenario: Envios de um assistant
- **WHEN** houve três envios no playground, dois com o assistant `asst_a` e um com `asst_b`, e o cliente lê `GET /playground/messages?assistant_id=asst_a`
- **THEN** a lista tem os dois envios de `asst_a`, o mais recente primeiro, cada um com o input, o status e o resumo das tools
