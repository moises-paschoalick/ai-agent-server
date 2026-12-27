## MODIFIED Requirements

### Requirement: Rotas abertas
`GET /health` e requisições `OPTIONS` SHALL ser atendidas sem chave. `GET /health` responde 200 `{"status":"UP"}` sem chamar o modelo. As rotas do webhook do WhatsApp, em `/public/whatsapp/**`, também são atendidas sem chave: quem as protege é a verificação e a assinatura da Meta, com o segredo de cada canal. Fora desse caminho, nenhuma rota nova fica aberta.

#### Scenario: Health sem chave
- **WHEN** o cliente envia `GET /health` sem `Authorization`
- **THEN** a resposta é 200 com `{"status":"UP"}`

#### Scenario: Preflight
- **WHEN** o navegador envia `OPTIONS /chat` sem `Authorization`
- **THEN** a resposta não é 401

#### Scenario: Webhook do WhatsApp sem chave
- **WHEN** a Meta envia `POST /public/whatsapp/{channelId}/webhook` sem `Authorization` e com a assinatura válida
- **THEN** a resposta não é 401 por falta de chave

#### Scenario: Outro caminho em /public
- **WHEN** o cliente envia `GET /public/outra-coisa` sem `Authorization`
- **THEN** a resposta é 401
