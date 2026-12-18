## ADDED Requirements

### Requirement: Canais WhatsApp no armazenamento
O sistema SHALL guardar canais WhatsApp nos dois armazenamentos, com credenciais cifradas e sem `bot_id`, e as mensagens recebidas com o id da mensagem do WhatsApp, sem duplicar uma mensagem reenviada pela Meta, inclusive depois de um restart.

#### Scenario: Reenvio depois do restart
- **WHEN** a Meta reenvia, depois de um restart, uma mensagem já gravada
- **THEN** a mensagem não é gravada de novo
