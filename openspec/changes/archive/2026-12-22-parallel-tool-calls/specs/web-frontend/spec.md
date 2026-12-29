## ADDED Requirements

### Requirement: Chamadas paralelas no editor do assistant
O editor do assistant SHALL ter a opção **Parallel tool calls**, ligada por padrão num assistant novo e com o valor do assistant na edição, explicando que ligada o modelo pode pedir várias tools numa resposta (menos chamadas ao modelo) e que se desliga para modelos que erram ao fazer isso. Salvar envia `parallel_tool_calls`.

#### Scenario: Desligar no editor
- **WHEN** o usuário desliga **Parallel tool calls** e salva
- **THEN** o front envia `parallel_tool_calls` `false`, e ao reabrir o editor a opção aparece desligada
