# Spec Delta

## ADDED Requirements

### Requirement: System tools no assistant
O editor de assistant SHALL mostrar uma caixa de seleção para cada system tool de `GET /tools` (`kind` `system`), marcada quando o assistant a declara. Marcar acrescenta `{"type":"function","function":{"name":"<nome>"}}` às tools do assistant; desmarcar remove. Na sidebar, com um assistant selecionado, as system tools declaradas aparecem na lista de tools com cadeado, sem editar nem apagar; tirar uma delas é pelo editor.

#### Scenario: Declarar calculate
- **WHEN** o usuário marca `calculate` no editor e salva
- **THEN** o front envia as tools do assistant com `{"type":"function","function":{"name":"calculate"}}` e a sidebar mostra `calculate` com cadeado

#### Scenario: Desmarcar
- **WHEN** o assistant declara `date_calc` e o usuário desmarca no editor e salva
- **THEN** a tool `date_calc` some das tools enviadas e as tools do cliente continuam
