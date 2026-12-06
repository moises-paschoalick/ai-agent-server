# Spec Delta

## MODIFIED Requirements

### Requirement: Modelo e prompt de sistema
Com "Sem assistant" selecionado, o front SHALL preencher o seletor de modelo com `GET /v1/models` (mais o valor de `GET /model` quando faltar), trocar o modelo com `PUT /model` e ler e salvar o prompt de sistema com `GET`/`PUT /system-prompt`. Com um assistant selecionado, o seletor e o prompt mostram `model` e `instructions` dele, e alterar envia `POST /v1/assistants/{id}`, sem `PUT /model` nem `PUT /system-prompt`. Se `GET /v1/models` falhar, o resto da tela carrega mesmo assim.

#### Scenario: Troca de modelo
- **WHEN** "Sem assistant" está selecionado e o usuário escolhe outro modelo no seletor
- **THEN** o front envia `PUT /model` e a próxima mensagem enviada sem assistant usa esse modelo

#### Scenario: Prompt do assistant
- **WHEN** "Teste" está selecionado
- **THEN** o prompt de sistema da sidebar mostra as instructions de "Teste", e salvar envia `POST /v1/assistants/{id}` com as instructions novas

#### Scenario: Lista de modelos indisponível
- **WHEN** `GET /v1/models` responde erro
- **THEN** o seletor mostra o modelo atual, as threads, as tools e o prompt carregam, e o chat envia mensagens normalmente

### Requirement: Criação de assistant pelo front
A ação criar SHALL abrir um editor vazio com nome, descrição, modelo (opções de `GET /v1/models`, no mesmo seletor com busca da sidebar), instructions, tools (lista no formato OpenAI, em JSON), metadata (JSON), `temperature` e `top_p`. Salvar envia `POST /v1/assistants`, e o assistant criado passa a ser o selecionado.

#### Scenario: Criar
- **WHEN** o usuário cria um assistant com nome "Weather", um modelo da lista e uma tool `get_weather`
- **THEN** o front envia `POST /v1/assistants` com esses campos, fecha o editor e o seletor mostra "Weather" selecionado

#### Scenario: JSON inválido
- **WHEN** o campo tools ou metadata não é JSON válido e o usuário tenta salvar
- **THEN** nada é enviado ao backend e o editor indica o campo com erro

#### Scenario: Erro de validação do backend
- **WHEN** o backend responde 400 (por exemplo `Tool type 'file_search' is not supported.`)
- **THEN** o editor continua aberto, com o que foi digitado, e mostra a mensagem de `error.message`

## ADDED Requirements

### Requirement: Seletor de modelo com busca
O seletor de modelo SHALL ter um campo de busca que filtra por trecho do `id` ou do `display_name`, sem diferenciar maiúsculas. Os favoritos vêm primeiro, numa seção própria; os demais vêm agrupados por `owned_by`. O valor atual aparece mesmo fora da lista. Um texto sem correspondência pode ser usado como modelo.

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
