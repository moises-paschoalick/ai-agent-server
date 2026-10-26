# Spec Delta

## ADDED Requirements

### Requirement: Chat bloqueado por run ativa
Enquanto a thread tiver uma run ativa do /v1, `POST /chat` e `POST /tools/result` nessa thread SHALL responder 400 com `code` `invalid_request` e a mensagem `Can't add messages to <thread_id> while a run <run_id> is active.`, sem gravar nada nem chamar o modelo.

#### Scenario: Chat durante uma run
- **WHEN** a thread tem uma run em `requires_action` e o cliente envia `POST /chat` nela
- **THEN** a resposta é 400 e o modelo não é chamado
