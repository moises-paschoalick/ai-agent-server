# Delta: web-frontend

## ADDED Requirements

### Requirement: Tela MCP
O painel SHALL ter uma tela **MCP** com os servidores, as tools de cada um e os assistants que o usam. O formulário SHALL oferecer os atalhos **Exa** e **Context7** em destaque, outros serviços como exemplos e **Custom**, a autenticação **None**, **Bearer token** e **Header with a key**, e conectar ao salvar, mostrando quantas tools achou ou o motivo da falha. Com o MCP desligado, a entrada SHALL ficar oculta.

#### Scenario: Conectar o Exa
- **WHEN** a pessoa escolhe **Exa** e clica em **Connect**
- **THEN** o servidor aparece na lista com as tools encontradas

#### Scenario: Remover em uso
- **WHEN** a pessoa tenta remover um servidor usado por um assistant
- **THEN** a tela mostra qual assistant o usa, e nada é removido

### Requirement: Revisão das mudanças de tools
**Check for changes** SHALL mostrar as tools novas, alteradas (com a descrição antes e depois) e removidas, e só gravar depois de **Accept changes**.

#### Scenario: Descrição alterada
- **WHEN** o serviço mudou a descrição de uma tool
- **THEN** a tela mostra os dois textos antes de a pessoa aceitar

### Requirement: MCP no editor do assistant
O editor SHALL ter a seção **MCP servers**, com o servidor, o rótulo e as tools, todas desmarcadas ao adicionar. Uma tool que não se declara só de leitura SHALL ter a etiqueta **May change data**. Uma tool indisponível SHALL aparecer com o motivo.

#### Scenario: Adicionar um servidor
- **WHEN** a pessoa adiciona um servidor com duas tools
- **THEN** nenhuma começa marcada

#### Scenario: Tool que altera dados num canal
- **WHEN** o assistant está ligado a um canal e a pessoa marca uma tool com **May change data**
- **THEN** o editor avisa que qualquer pessoa do canal pode acioná-la com a conta de quem conectou

### Requirement: Aviso de muitas tools MCP
O editor SHALL mostrar quantas tools MCP estão marcadas e avisar acima de 20 que a lista aumenta o custo de cada chamada e atrapalha a escolha do modelo.

#### Scenario: Acima do recomendado
- **WHEN** a pessoa marca a 21ª tool
- **THEN** o aviso aparece, e salvar continua possível

### Requirement: Tool MCP no log da run
O log da run SHALL mostrar a tool MCP com a etiqueta **MCP**, o rótulo do servidor, os argumentos, o resultado, a duração e o erro.

#### Scenario: Chamada com falha
- **WHEN** o serviço não respondeu
- **THEN** o log mostra a tool com o erro e a duração
