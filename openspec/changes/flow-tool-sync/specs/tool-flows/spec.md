## MODIFIED Requirements

### Requirement: Publicação
`POST /flows/{id}/publish` SHALL copiar o rascunho para uma nova versão numerada e torná-la a publicada. O sistema SHALL recusar com 400 um rascunho sem nó Tool output alcançável a partir do gatilho, e com 409 `conflict` um nome de tool já usado por tool dinâmica, de sistema, interna ou por outro fluxo publicado. Depois de publicar, todo assistant que declara o fluxo SHALL ter a function igual ao gatilho publicado.

#### Scenario: Primeira publicação
- **WHEN** o cliente publica um fluxo válido pela primeira vez
- **THEN** `published_version` passa a 1 e a tool do gatilho passa a existir no catálogo

#### Scenario: Sem saída alcançável
- **WHEN** o rascunho não tem caminho do gatilho até um Tool output
- **THEN** a publicação responde 400 e nada muda

#### Scenario: Nome repetido
- **WHEN** o gatilho usa o nome `calculate`
- **THEN** a publicação responde 409 `conflict`

#### Scenario: Descrição nova chega ao assistant
- **WHEN** o assistant "Loja" declara `consultar_pedido` e o cliente publica uma versão com outra descrição e um argumento a mais
- **THEN** `GET /v1/assistants/{id}` de "Loja" traz a function com a descrição e os argumentos novos

### Requirement: Despublicação e remoção
`POST /flows/{id}/unpublish` SHALL tirar a tool do fluxo de uso a partir da próxima chamada. `DELETE /flows/{id}` SHALL apagar o fluxo, suas versões e suas execuções, e tirar a function do fluxo das tools de todo assistant que a declara.

#### Scenario: Despublicar
- **WHEN** o cliente despublica um fluxo e um assistant que declara a tool roda depois
- **THEN** o modelo não recebe essa tool, e a run não fica esperando em `requires_action` por ela

#### Scenario: Apagar
- **WHEN** o cliente apaga o fluxo `consultar_pedido`, declarado pelo assistant "Loja"
- **THEN** as tools de "Loja" não têm mais `consultar_pedido`, e as outras tools dele não mudam

## ADDED Requirements

### Requirement: Troca do nome da tool
Quando uma publicação muda o nome da tool, cada assistant que declarava o nome anterior SHALL passar a declarar o novo, na mesma posição da lista e sem duplicar.

#### Scenario: Renomear e publicar
- **WHEN** o fluxo publicado como `buscar_pedido` é publicado de novo com o gatilho `consultar_pedido`
- **THEN** os assistants que declaravam `buscar_pedido` passam a declarar `consultar_pedido`, e nenhum declara os dois

### Requirement: Fluxo declarado e não publicado
Uma function de um assistant com o nome do gatilho de um fluxo que existe mas não está publicado SHALL ficar fora da run: o modelo não a recebe e ela não é tratada como tool do cliente.

#### Scenario: Rascunho declarado
- **WHEN** o assistant declara `consultar_pedido`, cujo fluxo ainda é só rascunho, e um contato manda uma mensagem
- **THEN** a run roda sem essa tool e termina sem `requires_action`

### Requirement: Nome de tool único entre fluxos
`POST /flows` e `PUT /flows/{id}` SHALL recusar com 409 `conflict` um gatilho com o nome de tool de outro fluxo, publicado ou não: o do rascunho, o da versão publicada ou o nome pelo qual os assistants o declaram. Assistants acham um fluxo pelo nome, e dois fluxos com o mesmo nome se confundiriam.

#### Scenario: Rascunho com nome de outro fluxo
- **WHEN** existe o fluxo `consultar_pedido`, publicado ou não, e o cliente cria outro com esse nome
- **THEN** a resposta é 409 e a mensagem cita o fluxo que usa o nome

#### Scenario: Renomear para um nome em uso
- **WHEN** o cliente salva um fluxo com o gatilho renomeado para o nome de outro fluxo
- **THEN** a resposta é 409 e o rascunho não muda
