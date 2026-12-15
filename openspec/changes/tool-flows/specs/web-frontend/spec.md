# Spec Delta

## ADDED Requirements

### Requirement: Fluxos no nó da run
Com fluxos ligados, o nó **2. Run** do diagrama do canal SHALL mostrar quantos fluxos publicados o assistant do canal declara. A configuração da etapa SHALL listar os fluxos do assistant, com o nome da tool e o estado (`published`, `draft changes` ou `not published`), e oferecer **Add flow**.

#### Scenario: Assistant com fluxos
- **WHEN** o assistant do canal declara dois fluxos publicados
- **THEN** o nó **2. Run** mostra "2 flows" e a configuração da etapa lista os dois

#### Scenario: Fluxos desligados
- **WHEN** o backend responde 404 em `/flows`
- **THEN** o nó e a configuração da etapa não mostram nada de fluxos

### Requirement: Editor de fluxo
Acionar **Add flow** ou um fluxo da lista SHALL abrir o editor do fluxo, com um canvas em que o usuário arrasta nós da paleta (HTTP request, Postgres, Switch, Set, Tool output), liga uma saída a uma entrada, apaga nós e fios com Delete, e edita o nó selecionado num painel lateral. O gatilho Tool sempre existe e não pode ser apagado. **Save** grava o rascunho.

#### Scenario: Montar um fluxo
- **WHEN** o usuário arrasta um HTTP request e um Tool output, liga Tool → HTTP → Tool output e salva
- **THEN** `GET /flows/{id}` devolve o rascunho com os dois nós e os dois fios

#### Scenario: Switch com mais regras
- **WHEN** o usuário acrescenta uma terceira regra a um Switch
- **THEN** o nó passa a mostrar três saídas, e os fios das duas primeiras continuam ligados

#### Scenario: Erro de validação
- **WHEN** o backend recusa o rascunho citando um nó
- **THEN** o editor mostra a mensagem e destaca esse nó

#### Scenario: Sair sem salvar
- **WHEN** o usuário fecha o editor com alterações não salvas
- **THEN** o editor pede confirmação antes de descartar

### Requirement: Argumentos da tool no editor
O painel do gatilho Tool SHALL editar o nome, a descrição e os argumentos da tool por uma lista (nome, tipo, descrição, obrigatório), e também pelo JSON Schema completo, com as duas formas sincronizadas.

#### Scenario: Argumento obrigatório
- **WHEN** o usuário acrescenta o argumento `id`, do tipo texto e obrigatório, e salva
- **THEN** o gatilho salvo tem `parameters` com `id` em `properties` e em `required`

### Requirement: Conexões no editor
O painel dos nós HTTP request e Postgres SHALL permitir escolher uma conexão do tipo certo ou criar uma ali mesmo, testá-la e ver o resultado do teste. O campo de segredo aparece vazio, indica quando já há um segredo salvo e só é enviado quando preenchido.

#### Scenario: Criar conexão pelo nó
- **WHEN** o usuário cria uma conexão Postgres pelo painel de um nó Postgres
- **THEN** a conexão fica escolhida no nó e aparece na lista dos outros nós Postgres

#### Scenario: Editar sem trocar a senha
- **WHEN** o usuário edita o host de uma conexão e deixa a senha vazia
- **THEN** a senha salva continua a mesma

### Requirement: Teste do fluxo no editor
**Test** SHALL pedir os argumentos num formulário gerado pelos argumentos da tool, preenchido com os últimos usados, executar o rascunho e pintar cada nó com o resultado (`ok`, `error` ou não alcançado) e os fios percorridos. Selecionar um nó mostra a entrada e a saída dele naquela execução.

#### Scenario: Teste com 404
- **WHEN** o usuário testa um fluxo cuja API responde 404 e o Switch manda para o Set de erro
- **THEN** HTTP, Switch e Set ficam `ok`, o caminho até o Set fica destacado, e o painel do HTTP mostra `statusCode` 404

### Requirement: Publicação pelo editor
**Publish** SHALL salvar o rascunho, publicá-lo e declarar a function da tool no assistant do canal, quando ainda não declarada. **Remove from assistant** SHALL tirar a declaração do assistant, sem apagar o fluxo. O editor avisa que a publicação vale para todo uso do assistant, não só para o canal.

#### Scenario: Publicar pela primeira vez
- **WHEN** o usuário publica um fluxo novo aberto pela etapa da run de um canal
- **THEN** o fluxo fica publicado, o assistant do canal passa a declarar a tool, e a próxima mensagem do canal pode usá-la

#### Scenario: Nome já usado
- **WHEN** a publicação responde 409 porque o nome da tool já existe
- **THEN** o editor mostra a mensagem e o assistant não muda

### Requirement: Execuções no editor
O editor SHALL ter uma aba com as execuções do fluxo, mais novas primeiro, com o filtro "Only errors". Escolher uma execução mostra no canvas o caminho percorrido, a versão usada, e a entrada, a saída e o erro de cada nó.

#### Scenario: Execução de uma conversa
- **WHEN** um contato do canal faz o assistant chamar o fluxo e o usuário abre a aba de execuções
- **THEN** a execução aparece com a thread, e o canvas mostra o caminho dela
