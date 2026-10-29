# Spec Delta

## ADDED Requirements

### Requirement: Seleção de assistant na sidebar
A sidebar SHALL ter, no topo, um seletor (dropdown) com todos os assistants de `GET /v1/assistants`, chamado pelo proxy `/api` e seguindo as páginas (`after`, `has_more`) até o fim, do mais novo para o mais antigo. Cada opção mostra o nome (ou um rótulo de "sem nome") e o modelo. Ao lado ficam as ações criar, editar e apagar. A lista é recarregada depois de cada criação, edição ou remoção.

#### Scenario: Assistants cadastrados pela API
- **WHEN** dois assistants foram criados por `POST /v1/assistants` e o front carrega
- **THEN** o seletor lista os dois, o mais recente primeiro

#### Scenario: Mais de uma página
- **WHEN** o backend tem mais assistants do que cabem numa página de `GET /v1/assistants`
- **THEN** o seletor mostra todos, pedindo as páginas seguintes com `after` até `has_more` ser falso

#### Scenario: Nenhum assistant
- **WHEN** o backend não tem assistants
- **THEN** o seletor indica que não há assistants, a ação criar continua disponível e editar e apagar ficam desabilitadas

### Requirement: Criação de assistant pelo front
A ação criar SHALL abrir um editor vazio com nome, descrição, modelo (opções de `GET /models`), instructions, tools (lista no formato OpenAI, em JSON), metadata (JSON), `temperature` e `top_p`. Salvar envia `POST /v1/assistants`, e o assistant criado passa a ser o selecionado.

#### Scenario: Criar
- **WHEN** o usuário cria um assistant com nome "Weather", um modelo da lista e uma tool `get_weather`
- **THEN** o front envia `POST /v1/assistants` com esses campos, fecha o editor e o seletor mostra "Weather" selecionado

#### Scenario: JSON inválido
- **WHEN** o campo tools ou metadata não é JSON válido e o usuário tenta salvar
- **THEN** nada é enviado ao backend e o editor indica o campo com erro

#### Scenario: Erro de validação do backend
- **WHEN** o backend responde 400 (por exemplo `Tool type 'file_search' is not supported.`)
- **THEN** o editor continua aberto, com o que foi digitado, e mostra a mensagem de `error.message`

### Requirement: Edição de assistant pelo front
A ação editar SHALL abrir o editor com todos os campos do assistant selecionado, lidos de `GET /v1/assistants/{id}`, e o id com uma ação de copiar. Salvar envia `POST /v1/assistants/{id}` com os campos do editor; campos que o editor não mostra, como `response_format`, não são enviados e ficam como estavam.

#### Scenario: Editar instructions
- **WHEN** o usuário muda as instructions de um assistant e salva
- **THEN** o front envia `POST /v1/assistants/{id}`, e `GET /v1/assistants/{id}` passa a devolver as novas instructions com o mesmo id

#### Scenario: Copiar o id
- **WHEN** o usuário aciona copiar no editor
- **THEN** o `asst_...` do assistant vai para a área de transferência

#### Scenario: Assistant removido por fora
- **WHEN** o assistant selecionado foi apagado pela API e o usuário aciona editar
- **THEN** o front mostra a mensagem 404 do backend e recarrega o seletor

### Requirement: Remoção de assistant pelo front
A ação apagar SHALL pedir confirmação, citando o nome e o id, antes de enviar `DELETE /v1/assistants/{id}`. Depois de apagar, o seletor é recarregado e nenhum assistant removido continua selecionado.

#### Scenario: Apagar confirmado
- **WHEN** o usuário aciona apagar e confirma
- **THEN** o front envia `DELETE /v1/assistants/{id}` e o assistant some do seletor

#### Scenario: Apagar cancelado
- **WHEN** o usuário aciona apagar e cancela a confirmação
- **THEN** nada é enviado ao backend

### Requirement: Assistant selecionado carregado no chat
Escolher um assistant no seletor, salvar um no editor ou acionar "carregar no chat" SHALL levar o modelo, as instructions e as tools `function` dele ao chat síncrono, por `PUT /model`, `PUT /system-prompt` e upsert em `/tools`, e mostrar esses valores na sidebar. Recarregar a página não carrega nada sozinho.

#### Scenario: Selecionar carrega no chat
- **WHEN** o usuário seleciona um assistant com instructions "Você testa o sistema" e envia uma mensagem no chat
- **THEN** a sidebar mostra essas instructions e o modelo do assistant, e a mensagem vai por `POST /chat` com eles

#### Scenario: Tool já registrada
- **WHEN** o assistant tem a tool `get_weather` e o registro já tem uma `get_weather` dinâmica
- **THEN** o front envia `PUT /tools/get_weather` com a definição do assistant e não apaga as demais tools

#### Scenario: Tool de sistema com o mesmo nome
- **WHEN** o assistant tem uma tool com o nome de uma tool de sistema
- **THEN** a tool de sistema não é alterada e o front avisa o nome dela

#### Scenario: Modelo não disponível
- **WHEN** o modelo do assistant não resolve para um provider ativo e `PUT /model` responde 400
- **THEN** o front mostra o `error.message` e não altera o prompt de sistema nem as tools

#### Scenario: Recarregar a página
- **WHEN** há um assistant lembrado no seletor e o usuário recarrega a página
- **THEN** o seletor mostra esse assistant, mas o prompt de sistema e o modelo do chat continuam os do backend

### Requirement: Painel da esquerda recolhível
A sidebar SHALL poder ser recolhida por um botão no seu cabeçalho, deslizando para a esquerda, e reaberta por um botão no cabeçalho do chat, que só aparece com ela recolhida. O estado fica lembrado no navegador (só conveniência). Recolhida, a sidebar não recebe foco pelo teclado.

#### Scenario: Recolher e reabrir
- **WHEN** o usuário recolhe a sidebar, recarrega a página e aciona o botão de abrir
- **THEN** a página volta com a sidebar recolhida, o chat ocupa a largura toda e a sidebar reabre com o mesmo estado de antes

#### Scenario: Backend responde erro na listagem
- **WHEN** `GET /v1/assistants` responde 500
- **THEN** a sidebar mostra o erro junto ao seletor de assistants e o chat continua enviando mensagens normalmente
