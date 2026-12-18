# Spec Delta

## MODIFIED Requirements

### Requirement: Eventos de execução
O sistema SHALL registrar um evento de auditoria para cada:
- chamada ao modelo (`llm_call`): modelo, latência, tokens e resultado;
- tool pedida pelo modelo (`tool_call`): nome e tipo (`system`, `internal`, `flow` ou `client`); nas tools executadas no servidor, também a duração;
- mudança de status de run (`run_status`).

Cada evento guarda data, tipo, thread, run, assistant e um hash da chave de API.

#### Scenario: Chamada ao modelo
- **WHEN** uma mensagem pelo `/chat` recebe resposta em texto do modelo
- **THEN** existe um evento `llm_call` com a thread, o modelo, `latency_ms` e os tokens dessa chamada

#### Scenario: System tool no meio
- **WHEN** o modelo pede `calculate` e depois responde em texto
- **THEN** existem dois eventos `llm_call` e um `tool_call` com `tool_name` `calculate` e tipo `system`

#### Scenario: Tool de fluxo
- **WHEN** o modelo pede `consultar_pedido`, atendida por um fluxo
- **THEN** existe um `tool_call` com `tool_name` `consultar_pedido`, tipo `flow` e a duração do fluxo, sem os argumentos nem o resultado

## ADDED Requirements

### Requirement: Eventos de alteração de fluxos
O sistema SHALL registrar, com a data, o id afetado e o hash da chave, a criação, edição, publicação, despublicação e remoção de fluxo (`flow_created`, `flow_updated`, `flow_published` com a versão, `flow_unpublished`, `flow_deleted`) e de conexão de fluxo (`flow_connection_created`, `flow_connection_updated`, `flow_connection_deleted`), sem os segredos.

#### Scenario: Fluxo publicado
- **WHEN** o cliente publica a versão 3 de um fluxo
- **THEN** existe um evento `flow_published` com o id do fluxo e a versão 3

#### Scenario: Conexão editada
- **WHEN** o cliente troca o token de uma conexão
- **THEN** existe um evento `flow_connection_updated` com o id da conexão, e nenhum evento contém o token
