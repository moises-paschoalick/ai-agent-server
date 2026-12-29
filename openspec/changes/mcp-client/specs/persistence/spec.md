# Delta: persistence

## ADDED Requirements

### Requirement: Armazenamento dos servidores MCP
Com `AGENT_STORE=postgres`, os servidores MCP, com a lista de tools e a credencial cifrada, SHALL ficar no banco e continuar depois de um reinício. Com `AGENT_STORE=memory`, eles SHALL ficar só em memória. Os itens `mcp` do assistant SHALL ser guardados com ele.

#### Scenario: Reinício
- **WHEN** o servidor com PostgreSQL reinicia
- **THEN** o servidor MCP e as tools marcadas no assistant continuam, sem conectar ao serviço na subida
