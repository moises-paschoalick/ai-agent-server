# Spec Delta

## ADDED Requirements

### Requirement: Interface em inglês
Todos os textos fixos da interface do playground SHALL estar em inglês: rótulos, placeholders, mensagens de erro e de espera, títulos e confirmações. Textos que vêm do backend ou do usuário, como nomes de assistant, títulos de thread e mensagens de erro do backend, aparecem como chegaram.

#### Scenario: Assistant sem nome
- **WHEN** um assistant sem nome aparece no seletor de assistant, na confirmação de apagar, no menu de threads ou no editor de canal
- **THEN** o rótulo dele é "(unnamed)"

#### Scenario: Erro sem mensagem do backend
- **WHEN** o envio de uma mensagem falha e o backend não devolve `error.message`
- **THEN** o chat mostra um texto de erro em inglês

#### Scenario: Tempo desde a última atividade
- **WHEN** a última atividade de uma thread foi há menos de um minuto
- **THEN** o menu de threads mostra "now"

### Requirement: Temperature e top P por lista
O editor de assistant SHALL oferecer `temperature` e `top_p` como listas de valores prontos, com uma opção "Default" que não envia o campo, e com uma explicação curta de cada parâmetro junto do campo. Um valor já salvo que não está na lista aparece como opção selecionada e é enviado sem mudança ao salvar.

#### Scenario: Escolher da lista
- **WHEN** o usuário escolhe `0.2` em temperature e "Default" em top P e salva
- **THEN** o front envia `temperature` `0.2` e `top_p` `null`

#### Scenario: Valor fora da lista
- **WHEN** o assistant tem `temperature` `0.33`, que não está na lista, e o usuário muda só as instructions e salva
- **THEN** o campo mostra `0.33` selecionado e o front envia `temperature` `0.33`

#### Scenario: Explicação visível
- **WHEN** o editor de assistant está aberto
- **THEN** cada um dos dois campos tem um texto curto dizendo o que o parâmetro muda na resposta

### Requirement: Fechar o editor de assistant
Cancel e o botão de fechar do editor de assistant SHALL fechar o editor sem pedir confirmação, descartando o que não foi salvo. A tecla Esc fecha o editor só quando nada foi alterado; com alterações, Esc não faz nada.

#### Scenario: Cancelar com texto digitado
- **WHEN** o usuário digita um nome no editor de criação e aciona Cancel
- **THEN** o editor fecha sem perguntar e nada é enviado ao backend

#### Scenario: Esc com texto digitado
- **WHEN** o usuário digita instructions no editor e aperta Esc
- **THEN** o editor continua aberto, com o que foi digitado

#### Scenario: Esc sem alterações
- **WHEN** o editor está aberto sem alterações e o usuário aperta Esc
- **THEN** o editor fecha

### Requirement: Nome completo do assistant no seletor
O seletor de assistant SHALL ocupar a largura da sidebar, sem dividir a linha com as ações, para o nome do assistant selecionado aparecer completo. Ao passar o mouse, o seletor mostra o nome, o modelo e o id.

#### Scenario: Nome longo
- **WHEN** o assistant selecionado tem um nome de 30 caracteres
- **THEN** o nome aparece inteiro no seletor fechado, e o nome, o modelo e o id aparecem inteiros ao passar o mouse

## MODIFIED Requirements

### Requirement: Seleção de assistant na sidebar
A sidebar SHALL ter, no topo, um seletor (dropdown) com a opção "No assistant" e todos os assistants de `GET /v1/assistants`, chamado pelo proxy `/api` e seguindo as páginas (`after`, `has_more`) até o fim, do mais novo para o mais antigo. Cada assistant mostra o nome (ou "(unnamed)") e o modelo. Ao lado ficam as ações criar, editar e apagar. A lista é recarregada depois de cada criação, edição ou remoção. Trocar a seleção não altera nada no backend.

#### Scenario: Assistants cadastrados pela API
- **WHEN** dois assistants foram criados por `POST /v1/assistants` e o front carrega
- **THEN** o seletor lista "No assistant" e os dois, o mais recente primeiro

#### Scenario: Mais de uma página
- **WHEN** o backend tem mais assistants do que cabem numa página de `GET /v1/assistants`
- **THEN** o seletor mostra todos, pedindo as páginas seguintes com `after` até `has_more` ser falso

#### Scenario: Nenhum assistant
- **WHEN** o backend não tem assistants
- **THEN** o seletor mostra só "No assistant", a ação criar continua disponível e editar e apagar ficam desabilitadas

#### Scenario: Trocar a seleção
- **WHEN** o usuário troca de "Teste" para "Weather"
- **THEN** nenhuma chamada `PUT /model`, `PUT /system-prompt` ou `/tools` é feita

#### Scenario: Trocar a seleção troca a conversa
- **WHEN** a thread aberta foi respondida por último por "Teste" e o usuário escolhe "Weather"
- **THEN** o chat abre a thread mais recente respondida por "Weather" ou, se não houver, fica numa conversa nova vazia

#### Scenario: Backend responde erro na listagem
- **WHEN** `GET /v1/assistants` responde 500
- **THEN** a sidebar mostra o erro junto ao seletor de assistants e o chat continua enviando mensagens normalmente

### Requirement: Menu de threads
O cabeçalho do chat SHALL ter um botão com o título da thread aberta que abre um menu com todas as threads de `GET /threads/summaries`, com busca por título e id, agrupadas pelo assistant que respondeu por último: o selecionado primeiro, depois os outros pela atividade mais recente e por fim "No assistant" (assistant apagado aparece pelo id). Cada thread mostra título ou id curto, tempo desde a última atividade, histórico e apagar com confirmação.

#### Scenario: Threads de vários assistants
- **WHEN** existem threads de "Weather", de "Teste", criadas pelo Node-RED, e uma sem assistant, e "Teste" está selecionado
- **THEN** o menu mostra o grupo "Teste" primeiro, depois "Weather" e por fim "No assistant"

#### Scenario: Busca
- **WHEN** o usuário digita "campinas" na busca
- **THEN** o menu mostra só as threads cujo título ou id contém "campinas", sem diferenciar maiúsculas

#### Scenario: Abrir thread de outro assistant
- **WHEN** "Teste" está selecionado e o usuário abre uma thread de "Weather"
- **THEN** o chat mostra o histórico dessa thread e o seletor de assistant passa para "Weather", que responde a próxima mensagem

#### Scenario: Apagar pelo menu
- **WHEN** o usuário aciona apagar numa thread e confirma
- **THEN** o front envia `DELETE /threads/{id}` e a thread some do menu; se era a aberta, o chat fica sem thread

### Requirement: Seletor de modelo com busca
O seletor de modelo SHALL ter um campo de busca que filtra por trecho do `id` ou do `display_name`, sem diferenciar maiúsculas. Os favoritos vêm primeiro, numa seção própria; os demais vêm agrupados por `owned_by`. O valor atual aparece mesmo fora da lista. Um texto sem correspondência pode ser usado como modelo. Fechado, o seletor mostra o nome do provedor do modelo atual, mesmo quando só um provedor está ativo.

#### Scenario: Busca
- **WHEN** a lista tem centenas de modelos e o usuário digita `gemini-3`
- **THEN** o seletor mostra só os modelos cujo id ou nome contém `gemini-3`, ainda separados em favoritos e por provedor

#### Scenario: Favoritos no topo
- **WHEN** `GET /v1/models` devolve itens com `favorite` `true` e `false`
- **THEN** os itens com `favorite` `true` aparecem antes de todos os outros

#### Scenario: Modelo digitado
- **WHEN** o usuário digita `openrouter:x/novo-modelo`, que não está na lista, e confirma
- **THEN** esse valor passa a ser o modelo, como se tivesse sido escolhido na lista

#### Scenario: Modelo atual fora da lista
- **WHEN** o assistant selecionado usa um modelo que não está em `GET /v1/models`
- **THEN** o seletor mostra esse modelo como o valor atual

#### Scenario: Provedor no campo fechado
- **WHEN** só a OpenAI está configurada e o modelo atual é um modelo dela
- **THEN** o seletor fechado mostra "OpenAI" junto do nome do modelo

#### Scenario: Backend sem resposta
- **WHEN** `GET /model` falha ao carregar o front, mesmo com um modelo salvo antes no navegador
- **THEN** o seletor do modelo global fica vazio, com "Select a model", em vez de mostrar um modelo que o backend não confirmou
