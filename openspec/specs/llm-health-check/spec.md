# llm-health-check Specification

## Purpose

Verifica rapidamente se o modelo de linguagem configurado está respondendo, pedindo uma piada sobre uma combinação sorteada de adjetivo e tema e informando qual modelo respondeu e em quanto tempo.

## Requirements

### Requirement: Health check sem parâmetros
O sistema SHALL responder a `GET /ai/joke` sorteando um adjetivo e um tema do dicionário, pedindo ao modelo uma piada em português e devolvendo 200 com JSON `{"adjective","content","joke","provider","model","latency_ms"}`.

#### Scenario: Chamada sem parâmetros
- **WHEN** o cliente envia `GET /ai/joke` e o modelo responde
- **THEN** a resposta é 200 com `adjective` e `content` presentes no dicionário
- **AND** `joke` contém o texto devolvido pelo modelo
- **AND** `provider` contém o id do provedor padrão
- **AND** `model` contém o nome do modelo informado pelo provedor
- **AND** `latency_ms` é um inteiro maior ou igual a zero

### Requirement: Termos opcionais no POST
O sistema SHALL aceitar em `POST /ai/joke` os campos opcionais `adjective` e `content`, usando os valores informados e sorteando do dicionário os que estiverem ausentes ou em branco; a resposta tem o mesmo formato do `GET`.

#### Scenario: Os dois termos informados
- **WHEN** o cliente envia `POST /ai/joke` com `{"adjective":"filosófica","content":"segunda-feira"}`
- **THEN** a resposta é 200 com `adjective` igual a `filosófica` e `content` igual a `segunda-feira`
- **AND** o pedido enviado ao modelo contém os dois termos

#### Scenario: Um termo em branco
- **WHEN** o cliente envia `POST /ai/joke` com `{"adjective":"dramática","content":""}`
- **THEN** a resposta é 200 com `adjective` igual a `dramática` e `content` sorteado do dicionário

#### Scenario: Body vazio
- **WHEN** o cliente envia `POST /ai/joke` com `{}`
- **THEN** a resposta é 200 com os dois termos sorteados do dicionário

### Requirement: Limite de tamanho dos termos
O sistema SHALL rejeitar com 400 e `code` `invalid_request` um `adjective` ou `content` com mais de 100 caracteres, sem chamar o modelo.

#### Scenario: Termo longo demais
- **WHEN** o cliente envia `POST /ai/joke` com `content` de 101 caracteres
- **THEN** a resposta é 400 com `code` `invalid_request`
- **AND** o modelo não é chamado

### Requirement: Dicionário de termos
O dicionário SHALL conter pelo menos 20 adjetivos e 20 temas, sem duplicatas, todos fictícios e genéricos, sem nomes reais de pessoas, clientes ou empresas.

#### Scenario: Tamanho mínimo
- **WHEN** a aplicação carrega o dicionário
- **THEN** há pelo menos 20 adjetivos e 20 temas distintos

### Requirement: Falha do modelo visível
Quando a chamada ao modelo falhar, o sistema SHALL responder no formato de erro síncrono com 429 `rate_limit_exceeded` para limite de requisições, 504 `timeout` para tempo esgotado e 502 `server_error` para os demais erros, sem expor a chave de API.

#### Scenario: Limite de requisições
- **WHEN** o provedor recusa a chamada por limite de requisições
- **THEN** a resposta é 429 com `code` `rate_limit_exceeded`

#### Scenario: Tempo esgotado
- **WHEN** a chamada ao provedor excede o tempo limite
- **THEN** a resposta é 504 com `code` `timeout`

#### Scenario: Outro erro do provedor
- **WHEN** o provedor devolve erro de autenticação ou erro interno
- **THEN** a resposta é 502 com `code` `server_error`
- **AND** o corpo não contém a chave de API

### Requirement: Escolha do modelo no health check
O sistema SHALL aceitar em `GET /ai/joke` e `POST /ai/joke` o parâmetro de query opcional `model`, resolvido pelas mesmas regras do campo `model` dos provedores, para verificar um provedor ou modelo específico. Sem o parâmetro, usa o modelo padrão.

#### Scenario: Provedor específico
- **WHEN** o cliente envia `GET /ai/joke?model=openrouter:meta-llama/llama-3.3-70b-instruct:free` e o provedor `openrouter` está ativo
- **THEN** a chamada vai para o provedor `openrouter`
- **AND** a resposta é 200 com `provider` igual a `openrouter`

#### Scenario: Provedor inativo
- **WHEN** o cliente envia `GET /ai/joke?model=anthropic:claude-sonnet-4-5` e o provedor `anthropic` está sem chave
- **THEN** a resposta é 400 com `code` `invalid_request` e a mensagem `Provider 'anthropic' is not configured.`
- **AND** nenhum provedor é chamado

#### Scenario: Parâmetro longo demais
- **WHEN** o cliente envia `GET /ai/joke` com `model` de mais de 200 caracteres
- **THEN** a resposta é 400 com `code` `invalid_request`
