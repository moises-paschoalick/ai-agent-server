# Spec Delta

## ADDED Requirements

### Requirement: Mensagem com run ativa recusada
Enquanto a thread tiver uma run ativa, `POST /v1/threads/{id}/messages` SHALL responder 400 com a mensagem `Can't add messages to <thread_id> while a run <run_id> is active.` e não gravar a mensagem.

#### Scenario: Run em requires_action
- **WHEN** a thread tem uma run em `requires_action` e o cliente envia uma mensagem
- **THEN** a resposta é 400 citando a run ativa
- **AND** depois de cancelar a run, a mesma mensagem é aceita
