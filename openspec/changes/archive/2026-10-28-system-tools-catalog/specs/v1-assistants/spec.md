# Spec Delta

## MODIFIED Requirements

### Requirement: Tools do assistant
`tools` SHALL aceitar itens `function` (`name`, `description`, `parameters`, `strict`) validados com as regras de nome e schema do catálogo `/tools` (erro → 400 citando o problema). Uma `function` com nome de system tool é uma declaração dessa system tool, e a definição do servidor prevalece. Tipos `code_interpreter`, `file_search` ou desconhecidos → 400 `Tool type '<tipo>' is not supported.`; `retrieval` é descartado. O assistant usa só as próprias tools, nunca o catálogo global.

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
