# Delta: v1-runs

## ADDED Requirements

### Requirement: MCP nas tools da run
Sem `tools` no corpo, a run SHALL usar os itens `mcp` do assistant. Com `tools`, só SHALL valer os itens `mcp` enviados, e cada um precisa ter o `server_label` e o `server_id` de um item do assistant e um subconjunto das `allowed_tools` dele; senão, a resposta é 400.

#### Scenario: Reduzir
- **WHEN** o assistant permite `search` e `fetch`, e a run envia o item com só `search`
- **THEN** o modelo recebe só `search`

#### Scenario: MCP fora do assistant
- **WHEN** a run pede um servidor ou uma tool que o assistant não tem
- **THEN** a resposta é 400, e nenhuma run é criada

### Requirement: Tool MCP nos passos da run
Uma tool MCP SHALL aparecer nos passos como as outras tools do servidor, com `kind` `mcp`, `duration_ms`, os argumentos, o resultado e `mcp` com `server_id`, `server_label` e, na falha, `error_code`.

#### Scenario: Passo com falha
- **WHEN** a chamada passa do tempo limite
- **THEN** o passo traz `kind` `mcp` e `error_code` `mcp_timeout`, sem a credencial
