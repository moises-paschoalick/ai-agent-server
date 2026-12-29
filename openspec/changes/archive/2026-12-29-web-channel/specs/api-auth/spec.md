## ADDED Requirements

### Requirement: Rotas públicas do canal Web
Requisições para `/public/channels/**` e `GET /public/web-chat.js` SHALL ser atendidas sem API key, com CORS aberto em `/public/channels/**` (qualquer origem, sem credenciais, métodos `GET` e `POST`, headers `Content-Type` e `X-Visitor-Token`). As demais rotas continuam exigindo a chave.

#### Scenario: Chat público sem chave
- **WHEN** o navegador envia `GET /public/channels/{id}` sem `Authorization`
- **THEN** a resposta não é 401

#### Scenario: Rota de administração continua fechada
- **WHEN** o navegador envia `GET /channels` sem `Authorization`
- **THEN** a resposta é 401
