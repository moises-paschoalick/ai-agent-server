# Spec Delta

## ADDED Requirements

### Requirement: Vector stores por thread recusados
`POST /v1/threads`, a atualização de thread e a criação de thread e run numa chamada SHALL responder 400 com `param` `tool_resources` quando `tool_resources.file_search` traz `vector_store_ids` ou `vector_stores` preenchidos, porque as bases são ligadas só ao assistant. Nada é criado.

#### Scenario: Thread com vector store
- **WHEN** o cliente cria uma thread com `tool_resources.file_search.vector_store_ids` preenchido
- **THEN** a resposta é 400 e a mensagem diz para ligar o vector store ao assistant

#### Scenario: Recursos vazios
- **WHEN** o cliente cria uma thread com `tool_resources` `{}`
- **THEN** a resposta é 200
