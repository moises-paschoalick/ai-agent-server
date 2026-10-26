# Spec Delta

## ADDED Requirements

### Requirement: Formato de erro das rotas /v1
Toda resposta de erro de rota sob `/v1/` SHALL ter `Content-Type` JSON e corpo `{"error":{"message":"<texto>","type":"<tipo>","param":<campo ou null>,"code":"<slug ou null>"}}`, em que `type` é `invalid_request_error` para erros do cliente (400, 404, 405, 409), `rate_limit_error` para 429 e `server_error` para 5xx. Os códigos de status e os `code` seguem o mesmo mapeamento das rotas síncronas.

#### Scenario: Recurso inexistente
- **WHEN** o cliente envia `GET /v1/threads/thread_nao_existe`
- **THEN** a resposta é 404 com `type` `invalid_request_error`, `param` `null` e `code` `not_found`

#### Scenario: Campo inválido
- **WHEN** o cliente cria um assistant sem `model`
- **THEN** a resposta é 400 com `type` `invalid_request_error` e `param` `model`

### Requirement: Erros de protocolo no /v1
JSON inválido, método não suportado e rota inexistente sob `/v1/` SHALL responder no formato de erro /v1 (400, 405 e 404), enquanto as mesmas situações fora de `/v1/` continuam no formato síncrono.

#### Scenario: Rota /v1 inexistente
- **WHEN** o cliente autenticado envia `GET /v1/nao-existe`
- **THEN** a resposta é 404 no formato /v1 com `code` `not_found`

#### Scenario: JSON malformado no /v1
- **WHEN** o cliente envia `POST /v1/assistants` com corpo `{invalido`
- **THEN** a resposta é 400 no formato /v1 com `type` `invalid_request_error`

#### Scenario: Rota síncrona mantém o formato
- **WHEN** o cliente envia `GET /threads/thread_nao_existe/history`
- **THEN** a resposta é 404 sem os campos `type` e `param`
