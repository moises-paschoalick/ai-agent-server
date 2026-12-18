## ADDED Requirements

### Requirement: Webhook público do WhatsApp
`GET` e `POST` em `/public/whatsapp/{channelId}/webhook` SHALL ser atendidos sem API key; a autenticação do `POST` é a assinatura `X-Hub-Signature-256` do canal, e a do `GET` é o `verify_token`.

#### Scenario: Webhook sem chave
- **WHEN** a Meta envia uma notificação assinada sem `Authorization`
- **THEN** a resposta não é 401 por falta de API key
