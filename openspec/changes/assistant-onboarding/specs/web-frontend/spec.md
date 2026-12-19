## MODIFIED Requirements

### Requirement: Criação de assistant pelo front
A ação criar SHALL abrir o onboarding: nome, o que o assistant vai fazer, modelo (seletor com busca) e **More settings** fechado (metadata, `temperature`, `top_p`, **Parallel tool calls**). **Generate** mostra a revisão da proposta; **Create** envia `POST /v1/assistants` com esses campos e as instructions e tools da revisão, e seleciona o criado. **Start blank** cria sem instructions nem tools.

#### Scenario: Criar
- **WHEN** o usuário preenche "Weather" e "diz o tempo de uma cidade", aciona **Generate** e depois **Create**
- **THEN** o front envia `POST /v1/assistants` com as instructions e as tools da proposta, fecha o editor e o seletor mostra "Weather" selecionado

#### Scenario: Começar em branco
- **WHEN** o usuário preenche só o nome e aciona **Start blank**
- **THEN** o front cria o assistant sem instructions e sem tools, sem chamar a geração

#### Scenario: JSON inválido
- **WHEN** o metadata em **More settings** não é JSON válido e o usuário aciona **Create** ou **Start blank**
- **THEN** nada é enviado ao backend e o editor indica o campo com erro

#### Scenario: Erro de validação do backend
- **WHEN** o backend responde 400 ao criar
- **THEN** o editor continua aberto, com o que foi digitado, e mostra a mensagem de `error.message`

### Requirement: Edição de assistant pelo front
A ação editar SHALL abrir o editor com os campos do assistant selecionado, lidos de `GET /v1/assistants/{id}`, exceto as instructions, e o id com uma ação de copiar. Salvar envia `POST /v1/assistants/{id}` sem `instructions`; elas e os campos que o editor não mostra, como `response_format`, ficam como estavam. O editor tem a ação **Edit instructions**, que o fecha e abre o System prompt do assistant.

#### Scenario: Editar instructions
- **WHEN** o usuário quer mudar as instructions de um assistant
- **THEN** o editor não tem esse campo, e salvar o editor envia `POST /v1/assistants/{id}` sem `instructions`, que continuam as mesmas

#### Scenario: Ir para as instructions
- **WHEN** o usuário aciona **Edit instructions** no editor
- **THEN** o editor fecha e o System prompt abre com as instructions do assistant

#### Scenario: Copiar o id
- **WHEN** o usuário aciona copiar no editor
- **THEN** o `asst_...` do assistant vai para a área de transferência

#### Scenario: Assistant removido por fora
- **WHEN** o assistant selecionado foi apagado pela API e o usuário aciona editar
- **THEN** o front mostra a mensagem 404 do backend e recarrega o seletor

### Requirement: Fechar o editor de assistant
Cancel e o botão de fechar do editor de assistant SHALL fechar o editor sem pedir confirmação, descartando o que não foi salvo, inclusive uma proposta gerada. A tecla Esc fecha o editor só quando nada foi alterado; com alterações ou com uma proposta na revisão, Esc não faz nada.

#### Scenario: Cancelar com texto digitado
- **WHEN** o usuário digita um nome no onboarding e aciona Cancel
- **THEN** o editor fecha sem perguntar e nada é enviado ao backend

#### Scenario: Esc com texto digitado
- **WHEN** o usuário digita o que o assistant vai fazer no onboarding e aperta Esc
- **THEN** o editor continua aberto, com o que foi digitado

#### Scenario: Esc com proposta na revisão
- **WHEN** o usuário gerou uma proposta e aperta Esc
- **THEN** o editor continua aberto, com a proposta

#### Scenario: Esc sem alterações
- **WHEN** o editor está aberto sem alterações e o usuário aperta Esc
- **THEN** o editor fecha

## ADDED Requirements

### Requirement: Revisão da proposta de assistant
A revisão SHALL mostrar as instructions geradas só para leitura, com a nota de que se editam no System prompt depois de criar, e as tools com nome, descrição e origem (nova, fluxo ou sistema), cada uma podendo ser tirada. **Back** volta ao onboarding com o que foi digitado; **Generate again** pede outra proposta. Erros da geração aparecem na tela, sem perder o digitado.

#### Scenario: Tirar uma tool
- **WHEN** o usuário tira uma tool na revisão e aciona **Create**
- **THEN** o assistant é criado sem essa tool

#### Scenario: Geração falha
- **WHEN** a geração responde 502
- **THEN** o onboarding mostra a mensagem do backend e mantém nome, descrição e modelo

### Requirement: Aviso de conversa nova ao salvar instructions
Ao salvar no System prompt instructions diferentes das do assistant selecionado, com uma conversa aberta, o front SHALL avisar que o modelo também segue a conversa e oferecer **New chat**, que abre uma conversa vazia. Sem conversa aberta, sem mudança no texto ou com "No assistant" selecionado, não há aviso.

#### Scenario: Instructions trocadas com conversa aberta
- **WHEN** há uma conversa aberta e o usuário salva instructions novas no System prompt do assistant
- **THEN** o aviso aparece, e **New chat** abre uma conversa vazia com o mesmo assistant
