# Spec Delta

## MODIFIED Requirements

### Requirement: Listagem do catálogo
O sistema SHALL responder a `GET /tools` com 200 e a lista de todas as tools, dinâmicas, de sistema e internas ativas, cada uma com `name`, `description`, `parameters`, `strict` e `kind` (`dynamic`, `system` ou `internal`).

#### Scenario: Catálogo inicial
- **WHEN** a aplicação sobe pela primeira vez, sem catálogo salvo, e o cliente envia `GET /tools`
- **THEN** a resposta contém `get_weather`, `get_order_status` e `list_orders` com `kind` `dynamic`
- **AND** contém `get_current_datetime`, `calculate`, `date_calc` e `convert_timezone` com `kind` `system`

#### Scenario: Ferramenta interna ativa
- **WHEN** `AGENT_IMAGE_MODEL` está preenchido e o cliente envia `GET /tools`
- **THEN** a resposta contém `generate_image` com `kind` `internal`

#### Scenario: Ferramenta interna inativa
- **WHEN** `AGENT_IMAGE_MODEL` está vazio e o cliente envia `GET /tools`
- **THEN** a resposta não contém `generate_image`

### Requirement: Nome de tool
O nome SHALL ter de 1 a 64 caracteres entre letras, dígitos, `_` e `-`, e ser único no catálogo. Nome inválido responde 400 `invalid_request`; nome já usado por outra tool, dinâmica ou de sistema, ou reservado para uma ferramenta interna (mesmo inativa), responde 409 `conflict`.

#### Scenario: Nome repetido
- **WHEN** o cliente cria `get_weather` já existindo `get_weather`
- **THEN** a resposta é 409 com `code` `conflict`

#### Scenario: Nome de system tool
- **WHEN** o cliente cria `get_current_datetime`
- **THEN** a resposta é 409 com `code` `conflict`

#### Scenario: Nome de ferramenta interna
- **WHEN** o cliente cria `generate_image`, com `AGENT_IMAGE_MODEL` preenchido ou vazio
- **THEN** a resposta é 409 com `code` `conflict`

#### Scenario: Nome inválido
- **WHEN** o cliente cria uma tool com nome `get weather!`
- **THEN** a resposta é 400 com `code` `invalid_request`

## ADDED Requirements

### Requirement: Ferramenta interna não é editável
`PUT /tools/{name}` e `DELETE /tools/{name}` de uma ferramenta interna SHALL responder 409 `conflict`, como para as system tools.

#### Scenario: Remover generate_image
- **WHEN** `AGENT_IMAGE_MODEL` está preenchido e o cliente envia `DELETE /tools/generate_image`
- **THEN** a resposta é 409 com `code` `conflict` e `generate_image` continua no catálogo
