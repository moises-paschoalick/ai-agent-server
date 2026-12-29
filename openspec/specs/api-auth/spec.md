# api-auth Specification

## Purpose

Protege a API com chaves do próprio servidor: define quais rotas exigem chave, como ela é enviada e validada, como a recusa é respondida e o que acontece quando nenhuma chave está configurada.

## Requirements

### Requirement: Rotas protegidas por API key
Toda rota, exceto as rotas abertas, SHALL exigir o header `Authorization: Bearer <chave>` com uma chave presente em `agent.api-keys` ou com a chave do playground gerada pelo servidor, quando a geração está ligada. Sem o header, com outro esquema ou com chave desconhecida, a resposta é 401 e a requisição não chega ao endpoint.

#### Scenario: Chave válida
- **WHEN** o cliente envia `GET /tools` com `Authorization: Bearer <chave configurada>`
- **THEN** a resposta é 200

#### Scenario: Sem header
- **WHEN** o cliente envia `POST /chat` sem `Authorization`
- **THEN** a resposta é 401 e nenhuma mensagem é gravada nem o modelo é chamado

#### Scenario: Chave errada
- **WHEN** o cliente envia `GET /ai/joke` com `Authorization: Bearer chave-errada`
- **THEN** a resposta é 401 e o modelo não é chamado

#### Scenario: Outro esquema
- **WHEN** o cliente envia `Authorization: Basic dXNlcjpwYXNz`
- **THEN** a resposta é 401

#### Scenario: Várias chaves
- **WHEN** `agent.api-keys` contém `chave-a,chave-b` e o cliente usa `chave-b`
- **THEN** a requisição é aceita

#### Scenario: Chave gerada fora da lista
- **WHEN** `AGENT_API_KEYS` contém só `chave-a`, a geração está ligada e o cliente usa a chave do arquivo gerado
- **THEN** a requisição é aceita

#### Scenario: Chave do playground fora da lista
- **WHEN** `AGENT_API_KEYS` contém só `chave-a`, a geração está desligada e o front envia `chave-b`
- **THEN** a resposta é 401: a chave do front precisa estar em `AGENT_API_KEYS`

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

### Requirement: Formato do 401
A recusa SHALL usar o formato de erro síncrono `{"error":{"message","code":"invalid_api_key"}}` e, para rotas sob `/v1/`, o formato /v1 `{"error":{"message","type":"invalid_request_error","param":null,"code":"invalid_api_key"}}`, sempre em JSON.

#### Scenario: Rota síncrona
- **WHEN** o cliente envia `GET /threads` sem chave
- **THEN** a resposta é 401 com `code` `invalid_api_key` e sem campo `type`

#### Scenario: Rota /v1
- **WHEN** o cliente envia `GET /v1/assistants` sem chave
- **THEN** a resposta é 401 com `type` `invalid_request_error`, `param` `null` e `code` `invalid_api_key`

### Requirement: Chave mascarada
Quando uma chave é recusada, a mensagem de erro e o log SHALL mostrar a chave mascarada: os 5 primeiros caracteres, `***` e os 3 últimos, ou apenas `***` se tiver 8 caracteres ou menos. A chave completa nunca aparece em resposta ou log.

#### Scenario: Chave longa
- **WHEN** o cliente envia a chave desconhecida `sk-local-abcdef-xyz`
- **THEN** a mensagem é `Incorrect API key provided: sk-lo***xyz`

#### Scenario: Chave curta
- **WHEN** o cliente envia a chave desconhecida `abc123`
- **THEN** a mensagem é `Incorrect API key provided: ***`

### Requirement: Sem chaves configuradas
Se `agent.api-keys` estiver vazio, a aplicação SHALL iniciar normalmente e aceitar só a chave do playground gerada. Se também não houver chave gerada, porque a geração está desligada ou o arquivo não pôde ser gravado, a aplicação SHALL iniciar, registrar um aviso no log que cita `AGENT_API_KEYS` e responder 401 em todas as rotas protegidas. As rotas abertas continuam funcionando.

#### Scenario: Servidor sem chaves
- **WHEN** a aplicação sobe com `agent.api-keys` vazio e o cliente envia `GET /tools` com uma chave que não é a do playground
- **THEN** a resposta é 401 com `code` `invalid_api_key`
- **AND** `GET /health` responde 200

#### Scenario: Só o playground
- **WHEN** a aplicação sobe com `agent.api-keys` vazio, a geração ligada, e o proxy do front envia a chave gerada
- **THEN** a requisição é aceita

#### Scenario: Nenhuma chave
- **WHEN** a geração está desligada e `AGENT_API_KEYS` está vazia
- **THEN** o servidor sobe, o log avisa e cita `AGENT_API_KEYS`, e as rotas protegidas respondem 401

#### Scenario: Chave do playground não pôde ser gravada
- **WHEN** a geração está ligada, `AGENT_API_KEYS` está vazia e o servidor não consegue gravar o arquivo da chave
- **THEN** o servidor sobe, o log avisa e cita `AGENT_API_KEYS`, e as rotas protegidas respondem 401

### Requirement: API sem sessão
A API SHALL ser stateless: nenhuma resposta cria sessão HTTP nem define cookie de sessão, e requisições de escrita com chave válida não exigem token CSRF.

#### Scenario: POST autenticado sem CSRF
- **WHEN** o cliente envia `POST /threads` com chave válida e sem token CSRF
- **THEN** a resposta é 200 e não há header `Set-Cookie`

### Requirement: Rotas públicas do canal Web
Requisições para `/public/channels/**` e `GET /public/web-chat.js` SHALL ser atendidas sem API key, com CORS aberto em `/public/channels/**` (qualquer origem, sem credenciais, métodos `GET` e `POST`, headers `Content-Type` e `X-Visitor-Token`). As demais rotas continuam exigindo a chave.

#### Scenario: Chat público sem chave
- **WHEN** o navegador envia `GET /public/channels/{id}` sem `Authorization`
- **THEN** a resposta não é 401

#### Scenario: Rota de administração continua fechada
- **WHEN** o navegador envia `GET /channels` sem `Authorization`
- **THEN** a resposta é 401
