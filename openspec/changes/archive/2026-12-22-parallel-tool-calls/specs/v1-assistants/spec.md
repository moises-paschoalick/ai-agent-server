## ADDED Requirements

### Requirement: Chamadas paralelas de tools do assistant
O assistant SHALL ter o campo `parallel_tool_calls` (booleano), aceito em `POST /v1/assistants` e na atualização parcial e devolvido em todas as respostas do assistant. Ausente na criação, ou `null`, vale `true`. Um valor que não é booleano responde 400 com `param` `parallel_tool_calls`. O campo é uma extensão ao objeto da OpenAI, que o tem só na run; é o padrão das runs do assistant e vale para o `/chat` e para os canais.

#### Scenario: Padrão ligado
- **WHEN** o cliente cria um assistant sem `parallel_tool_calls`
- **THEN** a resposta traz `parallel_tool_calls` `true`

#### Scenario: Desligar
- **WHEN** o cliente envia `POST /v1/assistants/{id}` com `{"parallel_tool_calls": false}`
- **THEN** a resposta e o `GET` seguinte trazem `false`, e os outros campos não mudam

#### Scenario: Valor inválido
- **WHEN** o cliente envia `parallel_tool_calls` `"sim"`
- **THEN** a resposta é 400 com `param` `parallel_tool_calls`
