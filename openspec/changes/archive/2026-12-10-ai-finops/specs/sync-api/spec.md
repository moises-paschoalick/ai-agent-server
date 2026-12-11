## ADDED Requirements

### Requirement: Tokens e custo na resposta do chat
O `metadata` das respostas `message` do chat, com e sem streaming, SHALL trazer, além de `total_tokens`, os campos `prompt_tokens`, `completion_tokens` e `cost_usd`: a soma de todas as chamadas ao modelo daquele turno, inclusive as rodadas de system tools. `cost_usd` SHALL ser `null` quando alguma chamada do turno teve custo desconhecido.

#### Scenario: Resposta com system tool no meio
- **WHEN** o modelo pede `calculate` e depois responde em texto, com preço conhecido
- **THEN** o `metadata` traz os tokens das duas chamadas somados e `cost_usd` com o custo das duas

#### Scenario: Modelo sem preço
- **WHEN** o modelo que respondeu não tem preço conhecido
- **THEN** o `metadata` traz os tokens e `cost_usd` `null`
