# Spec Delta

## MODIFIED Requirements

### Requirement: Listagem do catálogo
O sistema SHALL responder a `GET /tools` com 200 e a lista de todas as tools, dinâmicas, de sistema, internas ativas e de fluxos publicados, cada uma com `name`, `description`, `parameters`, `strict` e `kind` (`dynamic`, `system`, `internal` ou `flow`). Uma tool de fluxo traz também `flow_id` e `flow_version`, com a descrição e os parâmetros do gatilho publicado.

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

#### Scenario: Fluxo publicado
- **WHEN** o fluxo da tool `consultar_pedido` está publicado na versão 2 e o cliente envia `GET /tools`
- **THEN** a resposta contém `consultar_pedido` com `kind` `flow`, o `flow_id` do fluxo e `flow_version` 2

#### Scenario: Fluxo só em rascunho
- **WHEN** um fluxo nunca foi publicado ou foi despublicado
- **THEN** a tool do gatilho dele não aparece em `GET /tools`

### Requirement: Nome de tool
O nome SHALL ter de 1 a 64 caracteres entre letras, dígitos, `_` e `-`, e ser único no catálogo. Nome inválido responde 400 `invalid_request`; nome já usado por outra tool, dinâmica, de sistema ou de fluxo publicado, ou reservado para uma ferramenta interna (mesmo inativa), responde 409 `conflict`.

#### Scenario: Nome repetido
- **WHEN** o cliente cria `get_weather` já existindo `get_weather`
- **THEN** a resposta é 409 com `code` `conflict`

#### Scenario: Nome de system tool
- **WHEN** o cliente cria `get_current_datetime`
- **THEN** a resposta é 409 com `code` `conflict`

#### Scenario: Nome de ferramenta interna
- **WHEN** o cliente cria `generate_image`, com `AGENT_IMAGE_MODEL` preenchido ou vazio
- **THEN** a resposta é 409 com `code` `conflict`

#### Scenario: Nome de fluxo publicado
- **WHEN** o cliente cria a tool dinâmica `consultar_pedido` e existe um fluxo publicado com esse nome
- **THEN** a resposta é 409 com `code` `conflict`

#### Scenario: Nome inválido
- **WHEN** o cliente cria uma tool com nome `get weather!`
- **THEN** a resposta é 400 com `code` `invalid_request`

## ADDED Requirements

### Requirement: Tool de fluxo não é editável pelo catálogo
`PUT /tools/{name}` e `DELETE /tools/{name}` de uma tool de fluxo SHALL responder 409 `conflict`, com uma mensagem que indica editar ou despublicar o fluxo em `/flows`.

#### Scenario: Apagar pelo catálogo
- **WHEN** o cliente envia `DELETE /tools/consultar_pedido` e essa tool é de um fluxo publicado
- **THEN** a resposta é 409 `conflict` e o fluxo continua publicado
