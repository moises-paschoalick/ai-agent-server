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
