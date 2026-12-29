# Delta: agent-engine

## ADDED Requirements

### Requirement: Execução de tools MCP
O motor SHALL oferecer ao modelo as tools MCP permitidas para a execução, chamá-las no servidor, uma por vez e na ordem pedida, e continuar a run com o resultado. A permissão SHALL ser conferida também na hora da chamada. Vale igual para `/chat` com assistant, `/v1`, playground e canais.

#### Scenario: Tool permitida
- **WHEN** o modelo pede `exa__web_search_exa`, marcada no assistant
- **THEN** o servidor chama o serviço, o modelo recebe o resultado, e a run não passa por `requires_action`

#### Scenario: Tool não marcada
- **WHEN** o modelo pede `exa__web_fetch_exa`, que não está marcada
- **THEN** o serviço não é chamado, e o modelo recebe que a tool é desconhecida

### Requirement: Falha de tool MCP
Uma falha do serviço SHALL NOT encerrar a run: o modelo SHALL receber um erro curto, sem endereço, credencial nem detalhes internos, e pode responder sem a tool.

#### Scenario: Serviço fora do ar
- **WHEN** o servidor MCP não responde
- **THEN** a run termina com uma resposta do modelo, e o log da run mostra a falha

### Requirement: Cancelamento durante uma tool MCP
Cancelar a execução durante uma chamada MCP SHALL interromper a espera em até 2 segundos, avisar o serviço quando o protocolo permite e não iniciar outra tool.

#### Scenario: Stop numa chamada lenta
- **WHEN** a pessoa clica em **Stop** durante uma chamada de 20 segundos
- **THEN** a run termina como cancelada em até 2 segundos

### Requirement: Modelo sem tools com MCP
Uma execução com tools MCP num modelo que não aceita tools SHALL falhar com `tools_not_supported`, sem responder como se tivesse consultado o serviço.

#### Scenario: Modelo sem suporte
- **WHEN** o assistant tem uma tool MCP marcada e um modelo sem suporte a tools
- **THEN** a run falha com `tools_not_supported`
