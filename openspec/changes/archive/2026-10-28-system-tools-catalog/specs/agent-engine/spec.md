# Spec Delta

## MODIFIED Requirements

### Requirement: Chamada ao modelo com histórico e tools
A cada passo, o motor SHALL enviar ao modelo as instruções da execução (quando houver) como primeira mensagem, seguidas do histórico da conversa em ordem, e a lista de tools disponíveis (as tools informadas mais as system tools habilitadas para a execução), pedindo uma tool por vez.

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

### Requirement: System tools executadas no servidor
Quando o modelo pedir apenas system tools habilitadas para a execução, o motor SHALL executá-las, gravar no histórico o pedido e cada resultado, e chamar o modelo de novo com o histórico atualizado. Uma system tool não habilitada é tratada como tool desconhecida.

#### Scenario: Data e hora antes de responder
- **WHEN** o modelo pede `get_current_datetime` e, na chamada seguinte, responde em texto
- **THEN** o modelo é chamado duas vezes
- **AND** a segunda chamada contém o pedido da tool e o resultado com a data e hora atual
- **AND** a execução termina com o texto da segunda resposta

#### Scenario: Erro numa system tool
- **WHEN** a execução de uma system tool falha
- **THEN** o resultado gravado e enviado ao modelo é uma mensagem de erro, e o loop continua

#### Scenario: Tool que não existe
- **WHEN** o modelo pede uma tool que não está no catálogo nem entre as system tools
- **THEN** o resultado gravado e enviado ao modelo informa que a tool é desconhecida, e o loop continua

#### Scenario: System tool não habilitada
- **WHEN** só `calculate` está habilitada e o modelo pede `get_current_datetime`
- **THEN** a tool não é executada e o resultado informa que ela é desconhecida
