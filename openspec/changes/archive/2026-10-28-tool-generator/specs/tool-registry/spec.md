## ADDED Requirements

### Requirement: Geração de tool pelo modelo
O sistema SHALL responder a `POST /tools/generate` com `description` (obrigatória, até 2.000 caracteres) e `model` opcional com 200 e `{name, description, parameters}`, gerados pelo modelo a partir da descrição. A geração não grava nada no catálogo nem cria conversa. `model` vazio ou ausente usa o modelo global do chat (`GET /model`).

#### Scenario: Tool gerada
- **WHEN** o cliente envia `POST /tools/generate {"description":"consulta o status de um pedido pelo número"}` e o modelo responde um objeto JSON com `name` `get_order_status` e `parameters` com `order_id` obrigatório
- **THEN** a resposta é 200 com esse `name`, a `description` e os `parameters`
- **AND** `GET /tools` continua igual ao de antes da chamada

#### Scenario: Modelo informado
- **WHEN** o cliente envia `model` com um modelo configurado
- **THEN** a chamada ao LLM usa esse modelo

#### Scenario: Sem modelo
- **WHEN** o cliente não envia `model`
- **THEN** a chamada ao LLM usa o modelo global do chat

#### Scenario: Resposta com cerca de código
- **WHEN** o modelo responde o objeto JSON dentro de ` ```json ... ``` `
- **THEN** a resposta é 200 com a tool extraída

### Requirement: Entrada da geração de tool
O sistema SHALL responder 400 `invalid_request` em `POST /tools/generate`, sem chamar o LLM, quando `description` estiver ausente, vazia ou com mais de 2.000 caracteres, ou quando `model` não resolver para um provedor ativo.

#### Scenario: Sem descrição
- **WHEN** o cliente envia `POST /tools/generate {"description":"  "}`
- **THEN** a resposta é 400 com `code` `invalid_request`
- **AND** o LLM não é chamado

#### Scenario: Provedor inativo
- **WHEN** o cliente envia `model` de um provedor declarado sem chave configurada, como `offline:x`
- **THEN** a resposta é 400
- **AND** o LLM não é chamado

### Requirement: Validação da tool gerada
O sistema SHALL validar a resposta do modelo com as regras do catálogo: objeto JSON, nome válido, nome diferente do de uma system tool e `parameters` aceito pela validação de schema, com `type` `object` na raiz. Se a resposta não for válida, o sistema SHALL chamar o modelo mais uma vez com o motivo; se a segunda resposta também não for válida, SHALL responder 502 `server_error` com o motivo. Falhas do LLM seguem o mapeamento do `/chat` (502, 504 `timeout`, 429 `rate_limit_exceeded`).

#### Scenario: Segunda tentativa corrige
- **WHEN** o modelo responde primeiro um texto sem JSON e depois um objeto válido
- **THEN** a resposta é 200 com a tool da segunda resposta
- **AND** a segunda chamada ao modelo inclui o motivo da falha

#### Scenario: Duas respostas inválidas
- **WHEN** o modelo responde duas vezes um `parameters` com `type` `banana`
- **THEN** a resposta é 502 com `code` `server_error` e o motivo na mensagem
- **AND** o modelo foi chamado exatamente duas vezes

#### Scenario: Nome de system tool
- **WHEN** o modelo responde duas vezes uma tool chamada `calculate`
- **THEN** a resposta é 502 com `code` `server_error`
