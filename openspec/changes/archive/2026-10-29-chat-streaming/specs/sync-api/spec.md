# Spec Delta

## ADDED Requirements

### Requirement: Resposta em streaming
`POST /chat` e `POST /tools/result` SHALL aceitar o campo opcional `stream` (booleano).
- Com `stream: true`, a resposta é 200 `text/event-stream`: eventos `delta` `{"content"}` com os pedaços do texto, em ordem, e no fim exatamente um evento `message`, `tool_call` ou `error`.
- O `message` e o `tool_call` trazem o mesmo objeto da resposta sem streaming.
- A concatenação dos `delta` é igual ao `content` do `message`.
- Sem o campo, ou com `false`, a resposta é a de hoje.

#### Scenario: Texto em pedaços
- **WHEN** o cliente envia `POST /chat` com `stream: true` e o modelo gera "Olá" e " mundo"
- **THEN** a resposta é `text/event-stream` com dois `delta` ("Olá", " mundo") seguidos de um `message` com `content` "Olá mundo"

#### Scenario: Tool do cliente
- **WHEN** o cliente envia `POST /chat` com `stream: true` e o modelo pede `get_order_status`
- **THEN** o stream termina com um evento `tool_call` igual à resposta sem streaming

#### Scenario: System tool no meio
- **WHEN** o modelo pede `calculate` e depois responde em texto, com `stream: true`
- **THEN** os `delta` da resposta final chegam no mesmo stream e o `message` é igual ao da resposta sem streaming

### Requirement: Erros no streaming
Com `stream: true`:
- os erros de validação, de thread inexistente, de run ativa, de modelo inválido e do modelo antes de qualquer texto SHALL responder com o mesmo status HTTP e JSON da resposta sem streaming, sem abrir o stream;
- uma falha do modelo depois de o stream começar SHALL gerar um evento `error` `{"code","message"}`, com o código do mapeamento do `/chat` (`timeout`, `rate_limit_exceeded`, `server_error`), e encerrar o stream.

#### Scenario: Thread inexistente
- **WHEN** o cliente envia `POST /chat` com `stream: true` para uma thread que não existe
- **THEN** a resposta é 404 JSON, sem `text/event-stream`

#### Scenario: Falha antes de qualquer texto
- **WHEN** o cliente envia `POST /chat` com `stream: true` e o modelo responde 429 antes de gerar texto
- **THEN** a resposta é 429 JSON com `code` `rate_limit_exceeded`, como sem streaming

#### Scenario: Falha no meio
- **WHEN** o modelo envia um pedaço e depois falha por timeout
- **THEN** o stream tem um `delta`, depois um `error` com `code` `timeout`, e termina

### Requirement: Gravação e desconexão no streaming
Com `stream: true`, só a mensagem completa do assistente SHALL ser gravada, como na resposta sem streaming. Se o cliente desconecta antes do fim:
- a geração é cancelada;
- a thread é liberada para a próxima mensagem;
- nenhuma resposta parcial é gravada.

#### Scenario: Cliente desconecta
- **WHEN** o cliente fecha a conexão depois do primeiro `delta`
- **THEN** a geração para, `GET /threads/{id}/history` termina na mensagem do usuário e um novo `POST /chat` na thread é aceito

### Requirement: Tempo até o primeiro pedaço
O `metadata` das respostas `message` SHALL trazer `ttft_ms`, com e sem streaming:
- com streaming, é o tempo do pedido até o primeiro `delta`;
- sem streaming, é igual a `latency_ms`.

#### Scenario: TTFT com streaming
- **WHEN** o cliente envia `POST /chat` com `stream: true` e o modelo demora para terminar
- **THEN** o `message` final tem `ttft_ms` menor que `latency_ms`
