# Spec Delta

## MODIFIED Requirements

### Requirement: Health check sem parâmetros
O sistema SHALL responder a `GET /ai/joke` sorteando um adjetivo e um tema do dicionário, pedindo ao modelo uma piada em português e devolvendo 200 com JSON `{"adjective","content","joke","provider","model","latency_ms"}`.

#### Scenario: Chamada sem parâmetros
- **WHEN** o cliente envia `GET /ai/joke` e o modelo responde
- **THEN** a resposta é 200 com `adjective` e `content` presentes no dicionário
- **AND** `joke` contém o texto devolvido pelo modelo
- **AND** `provider` contém o id do provedor padrão
- **AND** `model` contém o nome do modelo informado pelo provedor
- **AND** `latency_ms` é um inteiro maior ou igual a zero

## ADDED Requirements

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
