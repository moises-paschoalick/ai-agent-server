## MODIFIED Requirements

### Requirement: Chamada ao modelo com histórico e tools
A cada passo, o motor SHALL enviar ao modelo as instruções da execução (quando houver) como primeira mensagem, seguidas do histórico da conversa em ordem, e a lista de tools disponíveis (as tools informadas mais as system tools habilitadas para a execução). O motor SHALL pedir uma tool por vez só quando a execução desliga as chamadas paralelas; com elas ligadas, o modelo pode pedir várias tools na mesma resposta, e o motor as trata como em **Várias tools no mesmo turno**.

#### Scenario: Histórico e tools enviados
- **WHEN** uma conversa tem uma mensagem do usuário e o motor é executado com instruções, o catálogo de tools e todas as system tools habilitadas
- **THEN** o modelo recebe a mensagem de sistema com as instruções, depois a mensagem do usuário
- **AND** recebe as tools do catálogo e as system tools, entre elas `get_current_datetime`

#### Scenario: Sem instruções
- **WHEN** o motor é executado sem instruções
- **THEN** o modelo não recebe mensagem de sistema

#### Scenario: Só algumas system tools habilitadas
- **WHEN** o motor é executado com apenas `calculate` habilitada
- **THEN** o modelo recebe `calculate` e nenhuma outra system tool

#### Scenario: Chamadas paralelas ligadas
- **WHEN** a execução tem chamadas paralelas ligadas e o modelo pede `tool_teste` e `consultar_pedido`, duas tools de fluxo, na mesma resposta
- **THEN** os dois fluxos rodam no servidor, um depois do outro, na ordem pedida, e o modelo é chamado uma vez com os dois resultados

#### Scenario: Chamadas paralelas desligadas
- **WHEN** a execução tem chamadas paralelas desligadas
- **THEN** o pedido ao modelo leva uma tool por vez
