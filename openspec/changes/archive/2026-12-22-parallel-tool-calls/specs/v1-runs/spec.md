## ADDED Requirements

### Requirement: Chamadas paralelas de tools da run
O `parallel_tool_calls` da run SHALL valer, nesta ordem: o enviado na criação da run, o do assistant, ou `true`. A run SHALL ser executada com esse valor: `true` deixa o modelo pedir várias tools na mesma resposta; `false` pede uma tool por vez. O objeto da run devolve o valor usado.

#### Scenario: Padrão do assistant
- **WHEN** o assistant tem `parallel_tool_calls` `false` e o cliente cria uma run sem o campo
- **THEN** a run traz `parallel_tool_calls` `false` e o modelo é chamado com uma tool por vez

#### Scenario: A run manda
- **WHEN** o assistant tem `parallel_tool_calls` `false` e a run é criada com `parallel_tool_calls` `true`
- **THEN** a run traz `true` e o modelo pode pedir várias tools na mesma resposta
