## ADDED Requirements

### Requirement: Declaração de fluxo no assistant
Com fluxos ligados, uma `function` cujo nome é a tool publicada de um fluxo, ou o gatilho de um fluxo ainda não publicado, SHALL ser uma declaração desse fluxo. Ao criar ou atualizar o assistant, o servidor SHALL gravar a descrição e os argumentos do fluxo (do gatilho publicado, ou do rascunho quando nunca publicado) no lugar dos enviados, e a resposta SHALL trazer o que foi gravado.

#### Scenario: Declarar só pelo nome
- **WHEN** o cliente atualiza o assistant com `{"type":"function","function":{"name":"consultar_pedido"}}`, nome de um fluxo publicado
- **THEN** a resposta é 200 e a function volta com a descrição e os `parameters` do gatilho publicado

#### Scenario: Definição diferente da do fluxo
- **WHEN** o cliente envia `consultar_pedido` com outra descrição
- **THEN** a resposta traz a descrição do fluxo, e não a enviada

#### Scenario: Fluxos desligados
- **WHEN** `AGENT_FLOWS_ENABLED=false` e o cliente envia uma function com o nome de um fluxo
- **THEN** a function é gravada como enviada
