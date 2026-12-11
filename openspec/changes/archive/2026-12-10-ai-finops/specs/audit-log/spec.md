## ADDED Requirements

### Requirement: Custo na chamada ao modelo
Cada evento `llm_call` SHALL guardar `cost_usd`, o custo da chamada calculado no momento em que ela foi feita, ou `null` quando o custo é desconhecido. `GET /audit/events` SHALL devolver o campo em todos os eventos (`null` fora de `llm_call`). Eventos gravados antes da mudança ficam com `cost_usd` `null`.

#### Scenario: Chamada com preço
- **WHEN** uma mensagem pelo `/chat` recebe resposta de um modelo com preço conhecido
- **THEN** o evento `llm_call` dessa chamada tem `cost_usd` maior que zero, junto dos tokens

#### Scenario: Chamada sem preço
- **WHEN** o modelo que respondeu não tem preço conhecido
- **THEN** o evento `llm_call` tem os tokens e `cost_usd` `null`
