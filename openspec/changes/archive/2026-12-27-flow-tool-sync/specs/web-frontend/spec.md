## MODIFIED Requirements

### Requirement: Publicação pelo editor
O editor não tem **Save**: **Test** e **Publish** salvam o rascunho, e o primeiro salvamento de um fluxo criado no espaço de trabalho da run SHALL declarar a tool no assistant do canal. **Publish** SHALL salvar e publicar; o servidor atualiza a function nos assistants. O editor não tem ação de tirar a tool do assistant: todo fluxo publicado e declarado funciona. O editor avisa que a publicação vale para todo uso do assistant, não só para o canal.

#### Scenario: Primeiro Save declara
- **WHEN** o usuário cria o fluxo `consultar_pedido` pela aba **+ New flow** e clica em **Test**
- **THEN** o assistant do canal passa a declarar `consultar_pedido`, a aba **Assistant & threads** mostra o fluxo como `not published`, e as mensagens do canal seguem sem essa tool até a publicação

#### Scenario: Publicar pela primeira vez
- **WHEN** o usuário publica esse fluxo
- **THEN** o fluxo fica publicado, a function no assistant tem a descrição e os argumentos do gatilho, e a próxima mensagem do canal pode usá-la

#### Scenario: Nome já usado
- **WHEN** a publicação responde 409 porque o nome da tool já existe
- **THEN** o editor mostra a mensagem e o assistant não muda


### Requirement: Exportar fluxo
**Export**, no menu do canto superior direito do espaço de trabalho da run, SHALL baixar o fluxo da aba aberta, como está no editor, em `<nome da tool>.flow.json` (formato `agent-server.flow`). Cada conexão usada SHALL ir com id, nome, tipo e o que a recria (Postgres: host, porta, banco, usuário, SSL, provedor, pooler; HTTP: URL base, auth sem segredo, headers), nunca senha, token ou valor do header de auth.

#### Scenario: Exportar sem segredos
- **WHEN** o usuário exporta um fluxo com um nó Postgres numa conexão com senha
- **THEN** o arquivo traz host, porta, banco, usuário e SSL da conexão, e nenhuma senha

#### Scenario: Auth por header
- **WHEN** o fluxo usa uma conexão HTTP com auth `header` `X-Api-Key`
- **THEN** o arquivo traz o tipo `header` e o nome `X-Api-Key`, sem o valor

### Requirement: Importar fluxo
**Import**, no mesmo menu do espaço de trabalho da run, SHALL criar um novo rascunho a partir de um arquivo exportado ou de um corpo do `POST /flows`, ligar cada nó à conexão local de mesmo nome e tipo (ou de mesmo id) e abrir o fluxo numa aba. Quando uma conexão do arquivo não existe, o import SHALL mostrar um passo antes de criar o fluxo, descrito em "Conexões que faltam no import". Arquivos que não são um fluxo SHALL ser recusados, sem criar nada.

#### Scenario: Importar em outro servidor
- **WHEN** o arquivo cita a conexão "Banco da loja", que no servidor de destino existe com outro id
- **THEN** o rascunho criado liga o nó à conexão local "Banco da loja" e o fluxo abre numa aba, sem passo de conexões

#### Scenario: Conexão que falta
- **WHEN** o arquivo cita uma conexão Postgres que não existe no servidor
- **THEN** o import mostra o passo de conexões em vez de recusar o arquivo, e nenhum fluxo é criado até a conexão ser resolvida

#### Scenario: Arquivo inválido
- **WHEN** o usuário importa um JSON sem `trigger.name`
- **THEN** nenhum fluxo é criado, e a tela diz que o arquivo não é um fluxo e por quê

## ADDED Requirements

### Requirement: Conexões que faltam no import
O passo de conexões SHALL listar cada conexão do arquivo que não existe no servidor e, para cada uma, oferecer escolher uma conexão existente do mesmo tipo ou criar uma nova com o formulário de conexão preenchido pelo arquivo, pedindo só o segredo. O fluxo SHALL ser criado só depois de todas resolvidas; cancelar não cria fluxo, e conexões já criadas no passo continuam existindo.

#### Scenario: Criar a conexão no import
- **WHEN** o arquivo cita a conexão Postgres "Loja" com host `db.exemplo.com`, que não existe no servidor, e o usuário digita a senha e confirma
- **THEN** a conexão "Loja" é criada com os dados do arquivo e a senha digitada, o rascunho é criado ligado a ela e o fluxo abre numa aba

#### Scenario: Usar uma conexão existente
- **WHEN** o usuário escolhe a conexão Postgres "Produção" para a conexão "Loja" do arquivo
- **THEN** nenhuma conexão é criada e os nós do arquivo que usavam "Loja" ficam ligados a "Produção"

#### Scenario: Arquivo antigo
- **WHEN** o arquivo foi exportado antes desta mudança e só traz id, nome e tipo da conexão
- **THEN** o formulário abre com o nome e o tipo preenchidos e os outros campos vazios

### Requirement: Tool de fluxo no assistant só leitura
Na lista de tools da sidebar e no editor de assistant, uma function que declara um fluxo SHALL aparecer com a etiqueta `flow` e o estado do fluxo (`published` ou `not published`), sem a ação de editar, com o aviso de que se edita no editor de fluxo e a ação de abri-lo: o espaço de trabalho da run de um canal desse assistant, na aba do fluxo. Tirar a tool do assistant continua possível. Ao voltar dos canais, a sidebar SHALL ler de novo o assistant e os fluxos, sem recarregar a página.

#### Scenario: Tool de fluxo na sidebar
- **WHEN** "Loja" está selecionado e declara o fluxo publicado `consultar_pedido`
- **THEN** `consultar_pedido` aparece com `flow` e `published`, sem editar, e com as ações de abrir no editor e de tirar do assistant

#### Scenario: Abrir no editor
- **WHEN** o usuário aciona a edição de `consultar_pedido` na sidebar e o canal "Loja Telegram" usa "Loja"
- **THEN** a tela abre o espaço de trabalho da run desse canal, na aba de `consultar_pedido`; sem canal com esse assistant, a tela diz que é preciso um

#### Scenario: Voltar dos canais
- **WHEN** o usuário cria e salva um fluxo no editor do canal e volta ao playground
- **THEN** a tool nova aparece na sidebar sem recarregar a página

### Requirement: Entrada e saída do fluxo
O editor SHALL distinguir as pontas do fluxo pelo nome e pela cor: o gatilho se chama **Tool (input)** e o nó final **Tool (output)**, com cores e ícones próprios, no canvas, na paleta, no painel do nó e no Debug.

#### Scenario: Fluxo novo
- **WHEN** o usuário cria um fluxo
- **THEN** o canvas mostra **Tool (input)** ligado a **Tool (output)**, cada um com a sua cor e a etiqueta `in` ou `out`

### Requirement: Publish em destaque
Com alterações que as runs ainda não usam (não salvas, rascunho diferente do publicado, ou nunca publicado), **Publish** SHALL ficar em destaque, em vermelho; sem elas, volta ao estilo normal.

#### Scenario: Alteração a publicar
- **WHEN** o usuário muda um nó de um fluxo publicado
- **THEN** **Publish** fica vermelho até a nova versão ser publicada

### Requirement: Nome de tool em uso no editor
Quando o nome do **Tool (input)** é usado por outro fluxo, o editor SHALL marcar o campo, dizer que o nome está em uso e desabilitar **Test** e **Publish** até o nome mudar. Um arquivo importado com o nome de um fluxo do servidor SHALL entrar como `<nome>_2` (ou o primeiro sufixo livre), com um aviso.

#### Scenario: Nome repetido
- **WHEN** o usuário dá a um fluxo novo o nome `consultar_pedido`, de outro fluxo
- **THEN** o campo fica vermelho, a tela diz que outro fluxo usa o nome, e **Test** e **Publish** ficam desabilitados

#### Scenario: Importar com nome repetido
- **WHEN** o usuário importa `consultar_pedido.flow.json` e já existe um fluxo `consultar_pedido`
- **THEN** o fluxo importado se chama `consultar_pedido_2` e a tela avisa a troca

### Requirement: Apagar fluxo pelo espaço de trabalho
O menu do espaço de trabalho da run SHALL ter **Delete** para o fluxo da aba ativa: depois de uma confirmação, apaga o fluxo no servidor, publicado ou não, fecha a aba e recarrega a lista; a tool sai dos assistants. Uma aba nunca salva só fecha.

#### Scenario: Apagar um rascunho
- **WHEN** o usuário abre a aba de um rascunho que não quer mais e escolhe **Delete** no menu, confirmando
- **THEN** o fluxo é apagado, a aba some e a tool deixa de constar no assistant
