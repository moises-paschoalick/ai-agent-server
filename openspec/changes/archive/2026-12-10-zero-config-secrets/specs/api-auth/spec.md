# Spec Delta

## MODIFIED Requirements

### Requirement: Rotas protegidas por API key
Toda rota, exceto as rotas abertas, SHALL exigir o header `Authorization: Bearer <chave>` com uma chave presente em `agent.api-keys` ou com a chave do playground. Sem o header, com outro esquema ou com chave desconhecida, a resposta é 401 e a requisição não chega ao endpoint.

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

#### Scenario: Chave do playground fora da lista
- **WHEN** `AGENT_API_KEYS` contém só `chave-a`, `AGENT_API_KEY` é `chave-b` e o cliente usa `chave-b`
- **THEN** a requisição é aceita

### Requirement: Sem chaves configuradas
Se `agent.api-keys` estiver vazio, a aplicação SHALL iniciar normalmente e aceitar só a chave do playground. Se também não houver chave do playground, porque ela não foi informada nem pôde ser gravada, a aplicação SHALL iniciar, registrar um aviso no log e responder 401 em todas as rotas protegidas. As rotas abertas continuam funcionando.

#### Scenario: Servidor sem chaves
- **WHEN** a aplicação sobe com `agent.api-keys` vazio e o cliente envia `GET /tools` com uma chave que não é a do playground
- **THEN** a resposta é 401 com `code` `invalid_api_key`
- **AND** `GET /health` responde 200

#### Scenario: Só o playground
- **WHEN** a aplicação sobe com `agent.api-keys` vazio e o proxy do front envia a chave do playground
- **THEN** a requisição é aceita

#### Scenario: Chave do playground não pôde ser gravada
- **WHEN** nenhuma chave está definida e o servidor não consegue gravar o arquivo da chave
- **THEN** o servidor sobe, o log avisa e cita `AGENT_API_KEY`, e as rotas protegidas respondem 401
