# api-runs Specification

## Purpose

Saber por onde cada run chegou (playground, API ou canal) e qual chave a criou, e listar as runs que chegaram pela API, para depurar as integrações dos sistemas clientes.

## Requirements

### Requirement: Origem de cada run
Toda run criada SHALL registrar a origem: `playground` para um `POST /chat` com a chave do playground; `api` para um `POST /chat` com outra chave aceita e para toda run do `/v1`, qualquer que seja a chave; `channel` para a run de uma mensagem de canal. A origem não depende do `metadata` enviado pelo cliente.

#### Scenario: Programa cliente no /chat
- **WHEN** um programa envia `POST /chat` com uma chave de `AGENT_API_KEYS`
- **THEN** a run gravada tem a origem `api`

#### Scenario: Playground no /chat
- **WHEN** o playground envia `POST /chat`, com a chave do playground que o proxy acrescenta
- **THEN** a run gravada tem a origem `playground`

#### Scenario: Run do /v1
- **WHEN** um programa cria uma run com `POST /v1/threads/{id}/runs` e uma chave de `AGENT_API_KEYS`, mesmo com `metadata` `{"source":"playground"}`
- **THEN** a run tem a origem `api`

#### Scenario: SDK da OpenAI com a chave do playground
- **WHEN** um script usa o SDK da OpenAI com `base_url` no `/v1` do servidor e a chave do playground, e cria uma run com `runs.create_and_poll`
- **THEN** a run tem a origem `api`, e não `playground`

#### Scenario: Mensagem de canal
- **WHEN** um contato manda uma mensagem ao bot do Telegram
- **THEN** a run criada para ela tem a origem `channel`

### Requirement: Chave que criou a run
A run de origem `playground` ou `api` SHALL registrar o hash da chave que a criou: os 12 primeiros caracteres hexadecimais do SHA-256 da chave, o mesmo da auditoria. A chave nunca é gravada nem devolvida. A run de um canal não tem chave.

#### Scenario: Duas integrações
- **WHEN** dois programas, cada um com a sua chave de `AGENT_API_KEYS`, criam runs
- **THEN** as runs de cada programa têm o mesmo hash, diferente do hash das runs do outro, e nenhuma resposta contém a chave

### Requirement: Lista da API
O sistema SHALL expor `GET /api-runs?assistant_id=&caller=&limit=&before=`, com a API key, devolvendo `{"data":[...],"has_more"}` com as runs de origem `api`, mais recentes primeiro. `limit` tem padrão 50 e máximo 100; `before` é o id da última run da página anterior, e um `before` que não é de uma run da API responde 400. `assistant_id` filtra pelo assistant (`none`: sem assistant); `caller` filtra pelo hash da chave.

#### Scenario: Página seguinte
- **WHEN** há 60 runs da API e o cliente lê a lista sem `limit` e depois com `before` igual ao último `run_id` recebido
- **THEN** a primeira página tem 50 itens e `has_more` true, e a segunda tem os 10 restantes e `has_more` false

#### Scenario: Uma integração só
- **WHEN** dois programas criaram runs e o cliente lê `GET /api-runs?caller=<hash do primeiro>`
- **THEN** a lista tem só as runs do primeiro programa

#### Scenario: Sem as runs do playground e dos canais
- **WHEN** houve um envio no playground, uma mensagem de canal e um `POST /chat` de um programa
- **THEN** `GET /api-runs` lista só a run do programa

### Requirement: Itens da lista da API
Cada item de `GET /api-runs` SHALL trazer os mesmos campos de um item da lista do playground (campos da run, `input`, `tools` e `answer`), mais `entry`, `chat` para uma run do `POST /chat` e `v1` para uma run do `/v1`; `caller`, o hash da chave; e `playground_key`, true quando a chave é a do playground. Numa run do `/v1`, `input` é a última mensagem do usuário na thread quando a run foi criada, ou null se não havia.

#### Scenario: Run do /v1 com tool
- **WHEN** um programa adiciona a mensagem "busque o pedido A1002" a uma thread e cria uma run que chama `consultar_pedido`
- **THEN** o item tem `entry` `v1`, `input.text` "busque o pedido A1002", o hash da chave em `caller` e `tools` com `consultar_pedido`

#### Scenario: Run criada com a thread
- **WHEN** um programa usa `POST /v1/threads/runs` com a mensagem "oi" na thread nova
- **THEN** o item tem `entry` `v1` e `input.text` "oi"

### Requirement: Mensagens anteriores respondidas pela run
O `input` de cada item das listas da API e do playground SHALL trazer `message_id` e `earlier_messages`: quantas mensagens do usuário antes da do `input` a run também responde, contando desde a resposta anterior do assistant ou o começo da thread. Numa run do `POST /chat` é 0.

#### Scenario: Várias mensagens antes da run
- **WHEN** um programa adiciona três mensagens do usuário a uma thread sem respostas e cria uma run
- **THEN** o item tem a terceira em `input.text` e `input.earlier_messages` 2

#### Scenario: Uma mensagem por run
- **WHEN** um programa manda duas mensagens pelo `POST /chat`, uma depois da resposta da outra
- **THEN** os dois itens têm `input.earlier_messages` 0

### Requirement: Runs gravadas antes da origem
Uma run gravada antes de existir a origem SHALL ser tratada assim: com `metadata.source` `playground`, como de origem `playground`; sem ele, sem origem, e fora das listas do playground e da API.

#### Scenario: Envio antigo
- **GIVEN** uma run do `POST /chat` gravada antes desta mudança, sem origem
- **WHEN** o cliente lê `GET /playground/messages` e `GET /api-runs`
- **THEN** a run aparece na lista do playground e não aparece na da API
