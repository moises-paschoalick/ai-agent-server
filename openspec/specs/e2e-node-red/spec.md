# e2e-node-red Specification

## Purpose

Testar o `/v1` ponta a ponta com um cliente real da OpenAI Assistants API (Node-RED), em containers, com um LLM mock determinístico. Assim fica provado que um flow escrito para a OpenAI roda contra o Agent Server trocando só base URL, chave e `assistant_id`.

## Requirements

### Requirement: Ambiente E2E num comando
O comando `docker compose -f docker-compose.e2e.yml up --build --exit-code-from e2e-runner` SHALL subir o backend (mesmo `Dockerfile` da entrega), o LLM mock e o Node-RED com os flows, cadastrar os assistants fictícios e rodar os cenários. Ele termina com código 0 só se todos passarem. Depois das imagens baixadas, não precisa de chave real nem de internet.

#### Scenario: Tudo passa
- **WHEN** o comando roda numa máquina com Docker
- **THEN** ele termina com código 0 e o log do runner lista cada cenário como aprovado

#### Scenario: Um cenário falha
- **WHEN** a resposta final de um cenário difere da esperada
- **THEN** o comando termina com código diferente de 0 e o log nomeia o cenário e a diferença

### Requirement: LLM mock determinístico
O mock SHALL responder no formato de chat completions da OpenAI, decidindo a resposta pelo conteúdo da conversa recebida, e nunca pela ordem das chamadas:
- uma pergunta sobre pedido gera uma tool call `get_order_status` com o id citado;
- uma pergunta sobre o tempo gera uma tool call `get_weather` com a cidade e a unidade;
- quando a última mensagem é o resultado de uma tool, a resposta é um texto que inclui esse resultado.

O mock aceita qualquer chave.

#### Scenario: Ciclo de tool
- **WHEN** o backend envia "What is the status of order A-1001?" e depois o resultado "shipped"
- **THEN** o mock responde primeiro com `get_order_status` e `{"order_id":"A-1001"}` e depois com um texto que contém "shipped"

### Requirement: Flows fictícios parametrizados
Os flows `orders-flow.json`, `weather-flow.json` e `retry-flow.json` SHALL usar só nós nativos do Node-RED e ler a base URL, a chave e o id do assistant das variáveis `ASSISTANTS_BASE_URL`, `ASSISTANTS_API_KEY` e `ASSISTANT_ID` (ou de uma variável própria por flow, por exemplo `ORDERS_ASSISTANT_ID`). Eles não contêm nomes de clientes, dados reais nem chaves. Apontá-los para a OpenAI exige mudar só essas variáveis (CA-01).

#### Scenario: Nada fixo no flow
- **WHEN** se procura no JSON dos flows por URLs, chaves ou ids `asst_`
- **THEN** nenhum valor fixo é encontrado; todos vêm de variáveis

### Requirement: Cenários cobertos
O E2E SHALL cobrir:
- **orders:** thread, mensagem, run, polling até `requires_action`, execução de `get_order_status`, `submit_tool_outputs`, polling até `completed` e leitura da resposta em `messages`;
- **weather:** o mesmo ciclo com `get_weather` e um parâmetro de enum;
- **retry:** com uma run ativa, a mensagem é recusada com 400; depois do `cancel`, a run chega a `cancelled` e a mesma mensagem é aceita.

#### Scenario: Orders
- **WHEN** o runner dispara o flow de orders
- **THEN** o resultado tem `status` `completed` e a resposta do assistente contém o status do pedido devolvido pela tool

#### Scenario: Retry
- **WHEN** o runner dispara o flow de retry
- **THEN** o resultado registra o 400 da primeira mensagem, o `cancelled` da run e o 200 da nova tentativa

### Requirement: Versão do Node-RED no E2E
O E2E SHALL rodar os flows na imagem oficial `nodered/node-red` na versão 5, com tag exata (por exemplo `5.0.9`) para o resultado não mudar sozinho. Os mesmos flows, sem alteração, continuam passando.

#### Scenario: Node-RED 5
- **WHEN** o E2E roda
- **THEN** o container do Node-RED usa a imagem `nodered/node-red:5.0.9` e os cenários orders, weather e retry passam
