# api-run-calls Specification

## Purpose

Mostrar o que um programa fez em volta de cada run que criou pela API: as chamadas às rotas de conversa, com hora, rota, status e chave, e as consultas repetidas agrupadas, para entender uma integração sem ler o log do servidor.

## Requirements

### Requirement: Chamadas gravadas
Cada pedido aceito, que tenha uma thread, de um programa a uma rota de conversa (`/v1/threads` e o que vem abaixo, `/threads` e o que vem abaixo, `POST /chat`, `POST /tools/result`) SHALL gerar um evento `api_call` com a hora, o método, o modelo da rota (por exemplo `/v1/threads/{thread_id}/messages`), o status HTTP, a duração, a thread, a run quando houver e o hash da chave.

#### Scenario: Mensagem e run do /v1
- **WHEN** um programa adiciona uma mensagem a uma thread e cria uma run nela
- **THEN** existem dois eventos `api_call`: `POST /v1/threads/{thread_id}/messages` com a thread, e `POST /v1/threads/{thread_id}/runs` com a thread e a run criada

#### Scenario: Pedido recusado
- **WHEN** um programa cria uma run numa thread que já tem uma run ativa e recebe 400
- **THEN** existe um `api_call` com o status 400 e sem run

### Requirement: Dados que a chamada não guarda
Um evento `api_call` SHALL NOT conter o corpo do pedido ou da resposta, o texto das mensagens, os argumentos ou resultados das tools, os valores da query string nem a chave.

#### Scenario: Resultado de tool
- **WHEN** um programa envia `submit_tool_outputs` com o resultado "enviado, chega sexta"
- **THEN** o evento `api_call` dessa chamada não contém esse texto

### Requirement: Consultas agrupadas
Pedidos `GET` seguidos da mesma rota, da mesma thread e run e da mesma chave SHALL ser gravados como um evento só, com quantos foram, a primeira e a última hora e, para a run, o último status lido. O grupo SHALL ser gravado quando a mesma chave faz outra chamada na thread, quando passa 10 s sem um novo pedido do grupo, ou quando o servidor desliga.

#### Scenario: Programa esperando a run
- **WHEN** um programa consulta a run 14 vezes em 7 s até ela chegar a `requires_action` e então envia o resultado das tools
- **THEN** existe um `api_call` de `GET /v1/threads/{thread_id}/runs/{run_id}` com `count` 14, a primeira e a última hora e `run_status` `requires_action`, gravado antes do `api_call` do `submit_tool_outputs`

### Requirement: Chamadas da tela fora
Os pedidos que a tela do playground faz pelo seu proxy SHALL NOT gerar eventos `api_call`: o proxy os marca com o cabeçalho `X-Agent-Client: playground`. Um programa que use a chave do playground sem esse cabeçalho é gravado como os outros.

#### Scenario: Log aberto na tela
- **WHEN** o usuário abre o log de uma run em Channels, e a tela lê os passos dela
- **THEN** nenhum `api_call` é gravado para essa leitura

### Requirement: Chamadas de uma run
`GET /api-runs/{run_id}/calls`, com a chave, SHALL devolver os `api_call` de uma run da API, mais antigo primeiro: os da run, os sem run da mesma thread desde a run anterior até esta, e as leituras (`GET`) sem run logo depois dela, até a próxima chamada que não é leitura. Cada item traz `at`, `method`, `route`, `status`, `latency_ms`, `count`, `last_at` e `run_status`. Uma run que não é da API responde 404.

#### Scenario: Run com mensagens antes
- **WHEN** um programa criou a thread, adicionou duas mensagens, criou a run, consultou até `requires_action` e enviou o resultado
- **THEN** a resposta lista, nessa ordem, a criação da thread, as duas mensagens, a criação da run, o grupo de consultas e o envio do resultado

#### Scenario: Leitura da resposta
- **WHEN** depois que a run terminou, o programa leu as mensagens, adicionou outra e criou uma segunda run
- **THEN** a leitura das mensagens aparece no fim das chamadas da primeira run e não nas da segunda, e a mensagem nova aparece só nas da segunda

#### Scenario: Chamadas no mesmo instante
- **WHEN** a mensagem e a run foram criadas no mesmo milissegundo, ou duas runs da thread no mesmo segundo
- **THEN** nenhuma chamada se perde e cada run fica com as suas, pela ordem das chamadas
