# Spec Delta

## ADDED Requirements

### Requirement: Menu de threads
O cabeçalho do chat SHALL ter um botão com o título da thread aberta que abre um menu com todas as threads de `GET /threads/summaries`, com busca por título e id, agrupadas pelo assistant que respondeu por último: o selecionado primeiro, depois os outros pela atividade mais recente e por fim "Sem assistant" (assistant apagado aparece pelo id). Cada thread mostra título ou id curto, tempo desde a última atividade, histórico e apagar com confirmação.

#### Scenario: Threads de vários assistants
- **WHEN** existem threads de "Weather", de "Teste", criadas pelo Node-RED, e uma sem assistant, e "Teste" está selecionado
- **THEN** o menu mostra o grupo "Teste" primeiro, depois "Weather" e por fim "Sem assistant"

#### Scenario: Busca
- **WHEN** o usuário digita "campinas" na busca
- **THEN** o menu mostra só as threads cujo título ou id contém "campinas", sem diferenciar maiúsculas

#### Scenario: Abrir thread de outro assistant
- **WHEN** "Teste" está selecionado e o usuário abre uma thread de "Weather"
- **THEN** o chat mostra o histórico dessa thread e o seletor de assistant passa para "Weather", que responde a próxima mensagem

#### Scenario: Apagar pelo menu
- **WHEN** o usuário aciona apagar numa thread e confirma
- **THEN** o front envia `DELETE /threads/{id}` e a thread some do menu; se era a aberta, o chat fica sem thread

### Requirement: Mensagem enviada com o assistant selecionado
Cada mensagem do chat SHALL ir por `POST /chat` com o `assistant_id` do assistant selecionado, ou sem ele quando a seleção é "Sem assistant". A thread não pertence a nenhum assistant. "Nova thread" só limpa o chat; a thread é criada (`POST /threads`, sem corpo) ao enviar a primeira mensagem.

#### Scenario: Mensagem com assistant
- **WHEN** "Weather" está selecionado e o usuário envia uma mensagem
- **THEN** o front envia `POST /chat` com o `assistant_id` de "Weather"

#### Scenario: Nova thread
- **WHEN** o usuário aciona nova thread e envia a primeira mensagem
- **THEN** o front cria a thread com `POST /threads` nesse momento, e ela aparece no menu no grupo do assistant que respondeu

### Requirement: Debug no cabeçalho do chat
O botão de modo debug (`</>`) SHALL ficar no canto direito do cabeçalho do chat, e não mais na sidebar.

#### Scenario: Ligar o debug
- **WHEN** o usuário aciona `</>` no cabeçalho do chat
- **THEN** o modo debug liga e o botão fica destacado

## MODIFIED Requirements

### Requirement: Lista de threads
O front SHALL listar as threads pelo menu do cabeçalho do chat, a partir de `GET /threads/summaries`, e permitir abrir o histórico (`GET /threads/{id}/history`) e apagar uma thread (`DELETE /threads/{id}`). A lista é recarregada depois de criar, apagar ou enviar uma mensagem.

#### Scenario: Threads existentes
- **WHEN** o backend tem duas threads e o front carrega
- **THEN** o menu lista as duas, cada uma pelo título ou pelo id curto, e abrir uma mostra o seu histórico

### Requirement: Tools no front
Com "Sem assistant" selecionado, o front SHALL listar as tools de `GET /tools`, tratar como somente leitura as de `kind` `system` e permitir criar, editar e apagar as de `kind` `dynamic`, enviando `name`, `description` e `parameters` (JSON Schema). Com um assistant selecionado, a lista de tools da sidebar mostra as tools `function` dele, e criar, editar e apagar alteram a lista de tools do assistant por `POST /v1/assistants/{id}`, sem tocar no catálogo `/tools`.

#### Scenario: Tool de sistema
- **WHEN** "Sem assistant" está selecionado e o front lista `get_current_datetime`, de `kind` `system`
- **THEN** ela aparece sem as ações de editar e apagar

#### Scenario: Tool nova no assistant
- **WHEN** "Weather" está selecionado e o usuário cria a tool `get_forecast` na sidebar
- **THEN** o front envia `POST /v1/assistants/{id}` com as tools de antes mais `get_forecast`, e `GET /tools` não muda

### Requirement: Modelo e prompt de sistema
Com "Sem assistant" selecionado, o front SHALL preencher o seletor de modelo com `GET /models` (mais o valor de `GET /model` quando faltar), trocar o modelo com `PUT /model` e ler e salvar o prompt de sistema com `GET`/`PUT /system-prompt`. Com um assistant selecionado, o seletor e o prompt mostram `model` e `instructions` dele, e alterar envia `POST /v1/assistants/{id}`, sem `PUT /model` nem `PUT /system-prompt`. Se `GET /models` falhar, o resto da tela carrega mesmo assim.

#### Scenario: Troca de modelo
- **WHEN** "Sem assistant" está selecionado e o usuário escolhe outro modelo no seletor
- **THEN** o front envia `PUT /model` e a próxima mensagem enviada sem assistant usa esse modelo

#### Scenario: Prompt do assistant
- **WHEN** "Teste" está selecionado
- **THEN** o prompt de sistema da sidebar mostra as instructions de "Teste", e salvar envia `POST /v1/assistants/{id}` com as instructions novas

### Requirement: Seleção de assistant na sidebar
A sidebar SHALL ter, no topo, um seletor (dropdown) com a opção "Sem assistant" e todos os assistants de `GET /v1/assistants`, chamado pelo proxy `/api` e seguindo as páginas (`after`, `has_more`) até o fim, do mais novo para o mais antigo. Cada assistant mostra o nome (ou um rótulo de "sem nome") e o modelo. Ao lado ficam as ações criar, editar e apagar. A lista é recarregada depois de cada criação, edição ou remoção. Trocar a seleção não altera nada no backend.

#### Scenario: Assistants cadastrados pela API
- **WHEN** dois assistants foram criados por `POST /v1/assistants` e o front carrega
- **THEN** o seletor lista "Sem assistant" e os dois, o mais recente primeiro

#### Scenario: Mais de uma página
- **WHEN** o backend tem mais assistants do que cabem numa página de `GET /v1/assistants`
- **THEN** o seletor mostra todos, pedindo as páginas seguintes com `after` até `has_more` ser falso

#### Scenario: Nenhum assistant
- **WHEN** o backend não tem assistants
- **THEN** o seletor mostra só "Sem assistant", a ação criar continua disponível e editar e apagar ficam desabilitadas

#### Scenario: Trocar a seleção
- **WHEN** o usuário troca de "Teste" para "Weather"
- **THEN** nenhuma chamada `PUT /model`, `PUT /system-prompt` ou `/tools` é feita

#### Scenario: Trocar a seleção troca a conversa
- **WHEN** a thread aberta foi respondida por último por "Teste" e o usuário escolhe "Weather"
- **THEN** o chat abre a thread mais recente respondida por "Weather" ou, se não houver, fica numa conversa nova vazia

#### Scenario: Backend responde erro na listagem
- **WHEN** `GET /v1/assistants` responde 500
- **THEN** a sidebar mostra o erro junto ao seletor de assistants e o chat continua enviando mensagens normalmente

## REMOVED Requirements

### Requirement: Assistant selecionado carregado no chat
**Reason**: copiar o assistant para o estado global trocava o chat de todos e misturava tools de assistants diferentes; cada mensagem passa a dizer qual assistant responde (D-22), como numa run.
**Migration**: selecionar o assistant e enviar a mensagem; o front manda o `assistant_id` em cada `POST /chat`.
