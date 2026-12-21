# Spec Delta

## MODIFIED Requirements

### Requirement: Status da mensagem
Toda mensagem do /v1 SHALL ter `status` `completed`, `completed_at` igual a `created_at`, e `incomplete_details` e `incomplete_at` `null`, exceto a resposta interrompida ou cortada. Essa tem `status` `incomplete`, `completed_at` `null`, `incomplete_at` igual a `created_at` e `incomplete_details.reason` `run_cancelled` (interrompida) ou `max_tokens` (cortada pelo limite).

#### Scenario: Campos de status da mensagem
- **WHEN** o cliente cria uma mensagem
- **THEN** a resposta tem `status` `completed`, `completed_at` igual a `created_at`, e `incomplete_details` e `incomplete_at` `null`

#### Scenario: Resposta interrompida
- **WHEN** uma run é cancelada depois de o modelo gerar parte do texto
- **THEN** a mensagem com esse texto tem `status` `incomplete` e `incomplete_details.reason` `run_cancelled`

#### Scenario: Resposta cortada
- **WHEN** a resposta para no limite de tokens
- **THEN** a mensagem tem `status` `incomplete` e `incomplete_details.reason` `max_tokens`

