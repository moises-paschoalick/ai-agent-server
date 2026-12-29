# Delta: audit-log

## ADDED Requirements

### Requirement: Eventos de MCP
Cada chamada SHALL gerar um `tool_call` do tipo `mcp` com o nome da tool, o id do servidor, a duração e, na falha, o `error_code`. Cadastrar, alterar, atualizar a lista e apagar um servidor MCP SHALL gerar eventos de alteração com o id dele. Nenhum SHALL conter argumentos, resultado, URL ou credencial.

#### Scenario: Chamada auditada
- **WHEN** o modelo pesquisa "salário da Ana" por uma tool MCP
- **THEN** existe um `tool_call` do tipo `mcp`, e nenhum evento contém "Ana"
