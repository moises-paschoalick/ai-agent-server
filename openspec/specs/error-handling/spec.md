# error-handling Specification

## Purpose

Define o formato e os códigos HTTP de todas as respostas de erro do servidor, para que clientes tratem falhas de forma previsível e nunca recebam HTML ou detalhes internos.

## Requirements

### Requirement: Formato de erro das rotas síncronas
Toda resposta de erro de rota fora de `/v1` SHALL ter `Content-Type` JSON e corpo `{"error":{"message":"<texto>","code":"<slug>"}}`.

#### Scenario: Erro de domínio
- **WHEN** uma rota síncrona falha por conversa inexistente
- **THEN** o corpo é `{"error":{"message":"...","code":"not_found"}}` com status 404

### Requirement: Mapeamento de status e code
O sistema SHALL mapear cada categoria de erro para um status e um `code` fixos: validação 400 `invalid_request`, não encontrado 404 `not_found`, conflito 409 `conflict`, rate limit do LLM 429 `rate_limit_exceeded`, falha do LLM 502 `server_error`, timeout do LLM 504 `timeout`, erro inesperado 500 `server_error`.

#### Scenario: Campos obrigatórios ausentes no chat
- **WHEN** o cliente envia `POST /chat` sem `prompt`
- **THEN** a resposta é 400 com `code` `invalid_request`

#### Scenario: Erro inesperado
- **WHEN** uma exceção não prevista ocorre ao atender uma rota síncrona
- **THEN** a resposta é 500 com `code` `server_error`
- **AND** a mensagem não expõe stack trace, nome de classe interna nem chave de API

### Requirement: Erros de protocolo HTTP em JSON
O sistema SHALL responder em JSON, no formato síncrono, a corpo JSON inválido (400 `invalid_request`), método não suportado (405 `method_not_allowed`) e rota inexistente (404 `not_found`), nunca com página HTML.

#### Scenario: JSON malformado
- **WHEN** o cliente envia `POST /chat` com corpo `{invalido`
- **THEN** a resposta é 400 JSON com `code` `invalid_request`

#### Scenario: Método não suportado
- **WHEN** o cliente envia `PUT /threads`
- **THEN** a resposta é 405 JSON com `code` `method_not_allowed`

#### Scenario: Rota inexistente
- **WHEN** o cliente envia `GET /rota-que-nao-existe` com `Accept: text/html`
- **THEN** a resposta é 404 JSON com `code` `not_found`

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
