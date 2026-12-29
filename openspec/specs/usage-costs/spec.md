# usage-costs Specification

## Purpose

Estimated AI spend (FinOps for AI): the dollar cost of each model call, recorded at call time from the public price per token, and summed per message, per thread, per model, per assistant and in total, in the playground and in `GET /usage/costs`.

## Requirements

### Requirement: Custo de uma chamada ao modelo
O custo de cada chamada ao modelo SHALL ser calculado em dólares no momento da chamada: tokens de entrada × preço de entrada + tokens de saída × preço de saída, com o preço por 1M tokens que `GET /v1/models` informa para o modelo que respondeu (para um alias, o modelo de destino). Quando o preço do modelo é desconhecido ou o provedor não informa os tokens, o custo SHALL ficar desconhecido, e não zero. Um modelo de preço zero tem custo zero.

#### Scenario: Modelo com preço
- **WHEN** um modelo com preço de entrada 0,5 e de saída 3 (por 1M tokens) responde com 1.000 tokens de entrada e 200 de saída
- **THEN** o custo da chamada é 0,0011 dólar

#### Scenario: Modelo sem preço
- **WHEN** um modelo sem preço conhecido responde
- **THEN** o custo da chamada fica desconhecido e ela conta como chamada sem preço

#### Scenario: Preço mudou depois
- **WHEN** o preço de um modelo muda depois de uma chamada
- **THEN** o custo dessa chamada continua o calculado com o preço da hora em que foi feita

### Requirement: Totais de custo
O sistema SHALL responder a `GET /usage/costs`, com a mesma autenticação do contrato síncrono, com os totais das chamadas ao modelo de um período: `since` e `until` (ISO-8601, opcionais) e `thread_id` opcional. Sem `since`, o período começa 30 dias atrás; com `thread_id` e sem `since`, cobre toda a thread. Datas inválidas ou `since` depois de `until` SHALL responder 400 com `code` `invalid_request`. Os totais cobrem só os eventos que a auditoria ainda guarda.

#### Scenario: Uma thread
- **WHEN** o cliente envia `GET /usage/costs?thread_id=thread_abc`
- **THEN** os totais contam todas as chamadas dessa thread que a auditoria guarda, e só elas

#### Scenario: Período inválido
- **WHEN** o cliente envia `since` depois de `until`
- **THEN** a resposta é 400 com `code` `invalid_request`

### Requirement: Campos dos totais de custo
A resposta de `GET /usage/costs` SHALL trazer:
- `total`: `cost_usd`, `input_cost_usd`, `output_cost_usd`, `prompt_tokens`, `completion_tokens`, `calls`, `unpriced_calls` e `cost_per_million_tokens` (custo ÷ tokens das chamadas com preço × 1.000.000; `null` sem tokens com preço);
- `by_model`, `by_thread` e `by_assistant`: os mesmos campos por grupo, do mais caro ao mais barato, com o `id` do grupo (`null` para chamadas sem assistant).

#### Scenario: Total do período
- **WHEN** houve duas chamadas no período, de 0,002 e 0,001 dólar, e uma sem preço
- **THEN** `total.cost_usd` é 0,003, `total.calls` é 3 e `total.unpriced_calls` é 1

#### Scenario: Por modelo
- **WHEN** as chamadas do período usaram dois modelos
- **THEN** `by_model` traz um item por modelo, o mais caro primeiro, cada um com seus tokens e custo

### Requirement: Armazenamento nos totais de custo
A resposta de `GET /usage/costs` SHALL trazer `store`, `memory` ou `postgres`, para o cliente avisar quando os totais cobrem só os últimos eventos guardados em memória.

#### Scenario: Armazenamento em memória
- **WHEN** o servidor roda com `AGENT_STORE=memory`
- **THEN** a resposta traz `store` `memory`

### Requirement: Custo dos embeddings
`GET /usage/costs` SHALL somar as chamadas de embedding, da indexação e das buscas, aos totais e aos grupos, com tokens de entrada e saída zero. A indexação não tem thread nem assistant; a busca de uma execução tem os dois. Sem preço conhecido, a chamada conta em `unpriced_calls`. A resposta SHALL trazer também `embeddings`, só com essas chamadas: o total e `by_operation` (`index`, `search` e `check`).

#### Scenario: Só os embeddings
- **WHEN** houve chamadas ao modelo de chat, uma indexação e uma busca no período
- **THEN** `embeddings.total` soma só a indexação e a busca, `embeddings.by_operation` separa as duas, e `total` continua somando tudo

#### Scenario: Indexação no período
- **WHEN** um documento de 10.000 tokens é indexado com um modelo de 0,02 dólar por 1M tokens
- **THEN** `by_model` traz esse modelo com 10.000 tokens de entrada e custo de 0,0002 dólar

#### Scenario: Busca numa conversa
- **WHEN** o assistant "Loja" faz uma busca numa thread
- **THEN** `GET /usage/costs?thread_id=...` inclui a chamada de embedding dessa busca
