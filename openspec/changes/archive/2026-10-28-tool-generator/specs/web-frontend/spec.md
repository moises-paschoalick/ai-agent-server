## ADDED Requirements

### Requirement: Gerar tool na sidebar
O modal de nova tool da sidebar SHALL ter um campo de descrição em texto e o botão **Generate**, que chama `POST /tools/generate` com o modelo do assistant selecionado ou, sem assistant, com o modelo global, e preenche nome, descrição e parâmetros. Os campos preenchidos SHALL continuar editáveis, e salvar SHALL seguir o fluxo da tool escrita à mão. O modal de edição e o de system tool não mostram o gerador.

#### Scenario: Gerar e salvar
- **WHEN** o usuário descreve a tool, clica em **Generate** e depois em salvar
- **THEN** nome, descrição e parâmetros aparecem preenchidos antes de salvar
- **AND** a tool é salva no assistant selecionado, ou no catálogo sem assistant

#### Scenario: Erro na geração
- **WHEN** o backend responde erro em `POST /tools/generate`
- **THEN** o modal mostra a mensagem do backend
- **AND** a descrição e os campos já preenchidos continuam como estavam

### Requirement: Gerar tool no editor de assistant
O editor de assistant SHALL ter o botão **Generate tool**, que abre um painel com a descrição, o JSON gerado no formato da OpenAI (`{"type":"function","function":{...}}`), editável, e o botão **Add**. A geração SHALL usar o modelo do formulário. **Add** SHALL acrescentar a tool ao JSON de tools do formulário, sem salvar o assistant, e SHALL recusar com o motivo quando o JSON de tools for inválido, quando o JSON gerado for inválido ou quando já existir uma tool com o mesmo nome.

#### Scenario: Adicionar tool gerada
- **WHEN** o usuário gera uma tool no editor e clica em **Add**
- **THEN** o JSON de tools do formulário termina com a tool gerada
- **AND** o assistant só muda quando o usuário salva o formulário

#### Scenario: Nome repetido
- **WHEN** o JSON de tools já tem uma tool com o nome da gerada e o usuário clica em **Add**
- **THEN** o painel mostra que o nome já existe
- **AND** o JSON de tools não muda
