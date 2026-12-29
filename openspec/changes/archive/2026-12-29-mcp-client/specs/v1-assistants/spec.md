# Delta: v1-assistants

## MODIFIED Requirements

### Requirement: Tools do assistant
`tools` SHALL aceitar itens `function` (`name`, `description`, `parameters`, `strict`), validados com as regras do catálogo `/tools` (erro → 400 citando o problema), `file_search` e `mcp`. Uma `function` com nome de system tool declara essa system tool, e a definição do servidor prevalece. Outros tipos → 400 `Tool type '<tipo>' is not supported.`; `retrieval` é descartado. O assistant usa só as próprias tools, nunca o catálogo global.

#### Scenario: Tool function válida
- **WHEN** o cliente cria um assistant com uma tool `function` `get_order_status` com `parameters` contendo `enum` e `["string","null"]`
- **THEN** a resposta é 200 e a tool volta com o schema idêntico

#### Scenario: Declaração de system tool
- **WHEN** o cliente cria um assistant com `{"type":"function","function":{"name":"calculate"}}`
- **THEN** a resposta é 200, a tool volta como enviada e, numa run, o modelo recebe a definição de `calculate` do servidor

#### Scenario: code_interpreter
- **WHEN** o cliente cria um assistant com `{"type":"code_interpreter"}`
- **THEN** a resposta é 400 com a mensagem `Tool type 'code_interpreter' is not supported.`

#### Scenario: retrieval
- **WHEN** o cliente cria um assistant com `{"type":"retrieval"}` e uma tool `function`
- **THEN** a resposta é 200 e `tools` contém só a tool `function`

#### Scenario: Schema inválido
- **WHEN** a tool `function` tem uma propriedade com `{"type":"date"}`
- **THEN** a resposta é 400 e a mensagem cita a propriedade

#### Scenario: file_search
- **WHEN** o cliente cria um assistant com `{"type":"file_search"}` e uma tool `function`
- **THEN** a resposta é 200 e `tools` contém as duas

#### Scenario: file_search repetido
- **WHEN** o cliente envia dois itens `{"type":"file_search"}`
- **THEN** a resposta é 400 com `param` `tools`

## ADDED Requirements

### Requirement: Item mcp no assistant
Um item `mcp` SHALL ter `server_label` (`a-z`, `0-9` e `-`, até 24 caracteres, único no assistant), `server_id` de um servidor MCP existente e `allowed_tools`, uma lista de nomes das tools dele. O item SHALL voltar como enviado, sem URL nem credencial. Uma lista vazia ou ausente não oferece nenhuma tool.

#### Scenario: Ida e volta
- **WHEN** o cliente cria um assistant com um item `mcp` válido e reenvia as `tools` lidas
- **THEN** as duas respostas são 200, com o item igual

#### Scenario: Servidor inexistente
- **WHEN** `server_id` não existe
- **THEN** a resposta é 400 com `param` `tools[0].server_id`

#### Scenario: Credencial no item
- **WHEN** o item traz `server_url`, `headers` ou `authorization`
- **THEN** a resposta é 400, com a indicação de cadastrar o servidor em `/mcp-servers`

#### Scenario: allowed_tools ausente
- **WHEN** o item não traz `allowed_tools`
- **THEN** a resposta é 200, e o modelo não recebe nenhuma tool desse servidor

### Requirement: Nome das tools MCP
O modelo SHALL ver cada tool como `<server_label>__<tool>`. Salvar um assistant SHALL ser recusado com 400 quando uma tool marcada não existe no servidor e não estava marcada antes, está indisponível, passa de 64 caracteres com o rótulo ou tem o nome completo igual ao de outra tool do assistant.

#### Scenario: Mesma tool em dois servidores
- **WHEN** dois servidores publicam `search` e o assistant os usa com rótulos diferentes
- **THEN** o modelo recebe as duas, com nomes diferentes

#### Scenario: Tool que sumiu do serviço
- **WHEN** uma tool marcada deixou de existir na lista guardada e o cliente reenvia as `tools` do assistant
- **THEN** a resposta é 200, e a tool continua na configuração
