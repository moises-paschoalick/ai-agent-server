# Spec Delta

## MODIFIED Requirements

### Requirement: Gravação e desconexão no streaming
Com `stream: true`, a mensagem completa do assistente SHALL ser gravada, como na resposta sem streaming. Se o cliente desconecta antes do fim:
- a geração é cancelada;
- a thread é liberada para a próxima mensagem;
- o texto já recebido é gravado como resposta interrompida, com `incomplete_reason` `run_cancelled`.

#### Scenario: Cliente desconecta
- **WHEN** o cliente fecha a conexão depois do primeiro `delta`
- **THEN** a geração para, `GET /threads/{id}/history` termina com o texto recebido, marcado com `incomplete_reason` `run_cancelled`, e um novo `POST /chat` na thread é aceito

#### Scenario: Cliente desconecta sem texto
- **WHEN** o cliente fecha a conexão antes de o modelo gerar texto
- **THEN** o histórico termina na mensagem do usuário

## ADDED Requirements

### Requirement: Parar a resposta da thread
`POST /threads/{id}/stop` SHALL parar a run do playground ativa na thread e responder 200 sem esperar o fim dela, com `{"run_id","stopped":true}`. Sem run do playground ativa, a resposta é 200 com `{"run_id":null,"stopped":false}` e nada muda. Thread inexistente responde 404.

#### Scenario: Parar durante a geração
- **WHEN** um `POST /chat` está gerando a resposta e o cliente envia `POST /threads/{id}/stop`
- **THEN** a resposta é 200 com `stopped` `true`, a run termina `cancelled` e um novo `POST /chat` na thread é aceito

#### Scenario: Resposta já terminada
- **WHEN** o cliente envia o pedido logo depois de a resposta terminar
- **THEN** a resposta é 200 com `stopped` `false` e a conversa não muda

#### Scenario: Esperando o resultado de uma tool
- **WHEN** a run do playground espera o resultado de uma tool do cliente e o cliente envia o pedido
- **THEN** a run termina `cancelled` e a tool call recebe um resultado de cancelamento

### Requirement: Resposta parada no chat
Quando a resposta de um `POST /chat` ou `POST /tools/result` for parada, ele SHALL terminar com 200 e uma resposta `message`, com o texto recebido até ali em `content` e `incomplete_reason` `run_cancelled`. Com `stream: true`, é o evento `message` final.

#### Scenario: Sem streaming
- **WHEN** o cliente envia `POST /chat` sem `stream` e a resposta é parada depois de parte do texto
- **THEN** o `POST /chat` responde 200 com esse texto e `incomplete_reason` `run_cancelled`

#### Scenario: Com streaming
- **WHEN** a resposta é parada depois de dois `delta`
- **THEN** o stream termina com um `message` cujo `content` é o texto dos dois, com `incomplete_reason` `run_cancelled`

### Requirement: Motivo de uma resposta incompleta
As respostas `message` do chat e os itens de `GET /threads/{id}/history` SHALL trazer `incomplete_reason`: `run_cancelled` na resposta interrompida, `max_completion_tokens` na cortada pelo limite e `null` nas demais.

#### Scenario: Resposta cortada
- **WHEN** o modelo para no limite de tokens
- **THEN** a resposta é 200 com o texto recebido e `incomplete_reason` `max_completion_tokens`, e o histórico traz o mesmo motivo

#### Scenario: Conversa antiga
- **WHEN** o cliente lê o histórico de uma conversa gravada antes desta mudança
- **THEN** todas as mensagens têm `incomplete_reason` `null`
