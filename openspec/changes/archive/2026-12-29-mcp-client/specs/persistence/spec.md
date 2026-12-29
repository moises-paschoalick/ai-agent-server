# Delta: persistence

## ADDED Requirements

### Requirement: Armazenamento dos servidores MCP
Com `AGENT_STORE=postgres`, os servidores MCP, com a lista de tools e a credencial cifrada, SHALL ficar no banco e continuar depois de um reinício. Com `AGENT_STORE=memory`, eles SHALL ficar em `mcp-servers.json`, no diretório de dados, e ser importados na primeira subida com PostgreSQL. Os itens `mcp` do assistant SHALL ser guardados com ele.

#### Scenario: Reinício
- **WHEN** o servidor com PostgreSQL reinicia
- **THEN** o servidor MCP e as tools marcadas no assistant continuam, sem conectar ao serviço na subida

#### Scenario: Reinício sem PostgreSQL
- **WHEN** o servidor com `AGENT_STORE=memory` reinicia
- **THEN** os servidores MCP são lidos de `mcp-servers.json`, com a credencial cifrada
