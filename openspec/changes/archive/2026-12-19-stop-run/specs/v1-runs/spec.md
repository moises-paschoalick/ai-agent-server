# Spec Delta

## MODIFIED Requirements

### Requirement: Cancelamento
`POST /v1/threads/{id}/runs/{run_id}/cancel` SHALL levar uma run `queued` ou `requires_action` direto a `cancelled` (com `cancelled_at`), e uma run `in_progress` a `cancelling` e depois a `cancelled`, interrompendo a geração do modelo; o texto recebido antes do pedido é gravado como mensagem incompleta, e o que chegar depois é descartado; tool calls pendentes recebem o resultado `Tool call cancelled.`. Run terminal → 400 `Cannot cancel run with status '<status>'.`

#### Scenario: Cancelar em requires_action
- **WHEN** o cliente cancela uma run em `requires_action`
- **THEN** a resposta é 200 com `status` `cancelled` e a tool call pendente recebe `Tool call cancelled.`

#### Scenario: Cancelar run terminal
- **WHEN** o cliente cancela uma run `completed`
- **THEN** a resposta é 400 com a mensagem `Cannot cancel run with status 'completed'.`

#### Scenario: Cancelar durante a geração
- **WHEN** o cliente cancela uma run `in_progress` enquanto o modelo gera uma resposta longa
- **THEN** a resposta é 200 com `status` `cancelling`, e a run chega a `cancelled` em até 2 segundos, sem esperar o fim da geração

#### Scenario: Cancelar uma run do playground
- **WHEN** o cliente cancela uma run do playground enquanto o modelo gera a resposta
- **THEN** a resposta é 200 sem esperar a geração, e a run chega a `cancelled`

## ADDED Requirements

### Requirement: Run cortada pelo limite de tokens
Quando a resposta do modelo parar no limite de tokens, a run SHALL terminar em `incomplete` com `incomplete_details.reason` `max_completion_tokens`, e o texto recebido fica na thread com o `run_id` da run.

#### Scenario: Limite de tokens
- **WHEN** o modelo para por atingir o limite de tokens da resposta
- **THEN** a run chega a `incomplete` com `incomplete_details.reason` `max_completion_tokens`, e a mensagem com o texto recebido tem o `run_id` da run
