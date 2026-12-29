# web-frontend Specification

## Purpose

Playground web do Agent Server: uma interface para conversar com o agente pelo contrato síncrono, simular o ciclo de tools do cliente e gerenciar threads, tools, prompt de sistema e modelo. É servido de forma que a API key do backend nunca chegue ao navegador.

## Requirements

### Requirement: Acesso ao backend pela mesma origem
O front SHALL chamar o backend só por caminhos relativos sob `/api` (por exemplo `/api/chat`), e um proxy na mesma origem SHALL repassar `/api/<caminho>` para `<BACKEND_URL>/<caminho>`, acrescentando `Authorization: Bearer <chave do playground>`. A chave é a de `AGENT_PLAYGROUND_KEY` ou, sem ela, a que o backend gerou. Isso vale para o servidor de desenvolvimento e para a imagem publicada.

#### Scenario: Chamada pelo proxy
- **WHEN** o front envia `POST /api/chat`
- **THEN** o backend recebe `POST /chat` com `Authorization: Bearer <chave do playground>`

#### Scenario: Backend fora do ar
- **WHEN** o backend não responde
- **THEN** o front mostra uma mensagem de erro, sem travar a tela

#### Scenario: Desenvolvimento sem chaves
- **WHEN** o desenvolvedor roda `npm run dev` e depois inicia o backend em `backend/`, sem `AGENT_PLAYGROUND_KEY` nem `AGENT_API_KEYS`
- **THEN** o playground funciona sem reiniciar o servidor de desenvolvimento

#### Scenario: Backend em outra máquina
- **WHEN** `BACKEND_URL` do servidor de desenvolvimento aponta para outra máquina e `AGENT_PLAYGROUND_KEY` não está definida
- **THEN** a chave gerada pelo backend local não é enviada

### Requirement: Chave fora do navegador
A API key SHALL existir só no proxy, nunca no JavaScript, no HTML ou nas variáveis expostas ao navegador (`VITE_*`). O build do front não recebe a chave.

#### Scenario: Bundle publicado
- **WHEN** o front é construído e o servidor de proxy recebe a chave por variável de ambiente
- **THEN** procurar a chave nos arquivos servidos ao navegador não encontra nada

### Requirement: Acesso protegido opcional
Quando `FRONTEND_USER` e `FRONTEND_PASSWORD` estiverem definidos, a imagem do front SHALL exigir HTTP basic auth em todas as páginas e em `/api`. Sem essas variáveis, o acesso é livre, para uso local.

#### Scenario: Deploy com senha
- **WHEN** a imagem roda com `FRONTEND_USER` e `FRONTEND_PASSWORD` e o navegador acessa sem credenciais
- **THEN** a resposta é 401 e nenhuma chamada chega ao backend

#### Scenario: Uso local
- **WHEN** a imagem roda sem essas variáveis
- **THEN** a página abre sem pedir senha

### Requirement: Conversa com ciclo de tool do cliente
O front SHALL:
- criar threads (`POST /threads`) e enviar mensagens (`POST /chat`);
- mostrar respostas `message` como mensagens do assistente;
- mostrar respostas `tool_call` com o nome da tool, os argumentos e um campo para o resultado;
- enviar o resultado com `POST /tools/result`, incluindo `tool_name`, `tool_output` e o `tool_call_id` recebido.

#### Scenario: Ciclo completo
- **WHEN** o usuário pergunta o status de um pedido, o backend devolve `tool_call` para `get_order_status`, o usuário informa "shipped" e o backend responde com texto
- **THEN** a tela mostra a pergunta, a tool call com os argumentos, o resultado enviado e a resposta final

### Requirement: Lista de threads
O front SHALL listar as threads pelo menu do cabeçalho do chat, a partir de `GET /threads/summaries`, e permitir abrir o histórico (`GET /threads/{id}/history`) e apagar uma thread (`DELETE /threads/{id}`). A lista é recarregada depois de criar, apagar ou enviar uma mensagem.

#### Scenario: Threads existentes
- **WHEN** o backend tem duas threads e o front carrega
- **THEN** o menu lista as duas, cada uma pelo título ou pelo id curto, e abrir uma mostra o seu histórico

### Requirement: Tools no front
Com "No assistant" selecionado, o front SHALL listar as tools de `GET /tools`, tratar como somente leitura as de `kind` `system` e permitir criar, editar e apagar as de `kind` `dynamic`, enviando `name`, `description` e `parameters` (JSON Schema). Com um assistant selecionado, a lista de tools da sidebar mostra as tools `function` dele, e criar, editar e apagar alteram a lista de tools do assistant por `POST /v1/assistants/{id}`, sem tocar no catálogo `/tools`.

#### Scenario: Tool de sistema
- **WHEN** "No assistant" está selecionado e o front lista `get_current_datetime`, de `kind` `system`
- **THEN** ela aparece sem as ações de editar e apagar

#### Scenario: Tool nova no assistant
- **WHEN** "Weather" está selecionado e o usuário cria a tool `get_forecast` na sidebar
- **THEN** o front envia `POST /v1/assistants/{id}` com as tools de antes mais `get_forecast`, e `GET /tools` não muda

### Requirement: Modelo e prompt de sistema
Com "No assistant" selecionado, o front SHALL preencher o seletor de modelo com `GET /v1/models` (mais o valor de `GET /model` quando faltar), trocar o modelo com `PUT /model` e ler e salvar o prompt de sistema com `GET`/`PUT /system-prompt`. Com um assistant selecionado, o seletor e o prompt mostram `model` e `instructions` dele, e alterar envia `POST /v1/assistants/{id}`, sem `PUT /model` nem `PUT /system-prompt`. Se `GET /v1/models` falhar, o resto da tela carrega mesmo assim.

#### Scenario: Troca de modelo
- **WHEN** "No assistant" está selecionado e o usuário escolhe outro modelo no seletor
- **THEN** o front envia `PUT /model` e a próxima mensagem enviada sem assistant usa esse modelo

#### Scenario: Prompt do assistant
- **WHEN** "Teste" está selecionado
- **THEN** o prompt de sistema da sidebar mostra as instructions de "Teste", e salvar envia `POST /v1/assistants/{id}` com as instructions novas

#### Scenario: Lista de modelos indisponível
- **WHEN** `GET /v1/models` responde erro
- **THEN** o seletor mostra o modelo atual, as threads, as tools e o prompt carregam, e o chat envia mensagens normalmente

### Requirement: Erros do backend visíveis
Quando o backend responder com erro, o front SHALL mostrar a mensagem de `error.message` (por exemplo `No thread found with id '...'`) em vez de uma mensagem genérica, quando ela existir.

#### Scenario: Conversa apagada
- **WHEN** o usuário envia uma mensagem numa thread que não existe mais
- **THEN** o front mostra a mensagem 404 devolvida pelo backend

### Requirement: Imagem do front
O repositório SHALL ter uma imagem do front que constrói o app e o serve com o proxy de `/api`. A configuração vem por variáveis de ambiente (`BACKEND_URL`, `AGENT_PLAYGROUND_KEY`, `FRONTEND_USER`, `FRONTEND_PASSWORD`). `AGENT_PLAYGROUND_KEY` precisa ser uma das `AGENT_API_KEYS` do backend. Sem ela, a imagem usa a chave gerada pelo backend, quando o arquivo dela está montado no container. A imagem roda sem acesso à internet: estilos e fontes saem do próprio build.

#### Scenario: Container do front
- **WHEN** a imagem roda com `BACKEND_URL` apontando para um backend no ar e `AGENT_PLAYGROUND_KEY` igual a uma das `AGENT_API_KEYS` dele
- **THEN** a página abre e o ciclo de conversa funciona

#### Scenario: Sem chave disponível
- **WHEN** a imagem roda sem `AGENT_PLAYGROUND_KEY` e sem o arquivo da chave
- **THEN** a página abre, o log do container avisa que falta a chave, e `/api` recebe o 401 do backend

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

### Requirement: Remoção de assistant pelo front
A ação apagar SHALL pedir confirmação, citando o nome e o id, antes de enviar `DELETE /v1/assistants/{id}`. Depois de apagar, o seletor é recarregado e nenhum assistant removido continua selecionado.

#### Scenario: Apagar confirmado
- **WHEN** o usuário aciona apagar e confirma
- **THEN** o front envia `DELETE /v1/assistants/{id}` e o assistant some do seletor

#### Scenario: Apagar cancelado
- **WHEN** o usuário aciona apagar e cancela a confirmação
- **THEN** nada é enviado ao backend

### Requirement: Painel da esquerda recolhível
A sidebar SHALL poder ser recolhida por um botão no seu cabeçalho, deslizando para a esquerda, e reaberta por um botão no cabeçalho do chat, que só aparece com ela recolhida. O estado fica lembrado no navegador (só conveniência). Recolhida, a sidebar não recebe foco pelo teclado.

#### Scenario: Recolher e reabrir
- **WHEN** o usuário recolhe a sidebar, recarrega a página e aciona o botão de abrir
- **THEN** a página volta com a sidebar recolhida, o chat ocupa a largura toda e a sidebar reabre com o mesmo estado de antes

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

### Requirement: Mensagem enviada com o assistant selecionado
Cada mensagem do chat SHALL ir por `POST /chat` com o `assistant_id` do assistant selecionado, ou sem ele quando a seleção é "No assistant". A thread não pertence a nenhum assistant. "Nova thread" só limpa o chat; a thread é criada (`POST /threads`, sem corpo) ao enviar a primeira mensagem.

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

### Requirement: System tools no assistant
O editor de assistant SHALL mostrar uma caixa de seleção para cada system tool de `GET /tools` (`kind` `system`), marcada quando o assistant a declara. Marcar acrescenta `{"type":"function","function":{"name":"<nome>"}}` às tools do assistant; desmarcar remove. Na sidebar, com um assistant selecionado, as system tools declaradas aparecem na lista de tools com cadeado, sem editar nem apagar; tirar uma delas é pelo editor.

#### Scenario: Declarar calculate
- **WHEN** o usuário marca `calculate` no editor e salva
- **THEN** o front envia as tools do assistant com `{"type":"function","function":{"name":"calculate"}}` e a sidebar mostra `calculate` com cadeado

#### Scenario: Desmarcar
- **WHEN** o assistant declara `date_calc` e o usuário desmarca no editor e salva
- **THEN** a tool `date_calc` some das tools enviadas e as tools do cliente continuam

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

### Requirement: Texto da resposta conforme chega
Com o interruptor **Stream responses** ligado (padrão, guardado no navegador), o front SHALL enviar `stream: true` no `/chat` e no `/tools/result` e:
- mostrar o texto do assistente conforme os `delta` chegam, com um indicador de que ainda está escrevendo;
- tratar o `tool_call` final como hoje;
- mostrar um `error` na própria mensagem, sem apagar o texto já recebido.

Com o interruptor desligado, a resposta é a inteira, como hoje.

#### Scenario: Resposta longa
- **WHEN** o usuário envia uma pergunta e o backend envia vários `delta`
- **THEN** o texto aparece aos poucos e, no fim, é igual ao `content` do `message`

#### Scenario: Erro no meio
- **WHEN** o backend envia um `delta` e depois um `error`
- **THEN** a mensagem mostra o texto recebido e o erro

#### Scenario: Interruptor desligado
- **WHEN** o usuário desliga **Stream responses** e envia uma mensagem
- **THEN** o pedido vai sem `stream` e a resposta aparece inteira

### Requirement: Proxy sem buffer
O proxy de `/api` SHALL repassar as respostas `text/event-stream` sem segurá-las, tanto na imagem publicada quanto no servidor de desenvolvimento, com tempo de leitura acima do timeout do modelo.

#### Scenario: Primeiro pedaço antes do fim
- **WHEN** o front pede uma resposta em streaming pelo proxy e o modelo leva vários segundos para terminar
- **THEN** o primeiro `delta` chega ao navegador antes do fim da geração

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

### Requirement: Anexar imagens à mensagem
A caixa de mensagem SHALL ter uma ação de anexar imagem (seletor de arquivo) e aceitar imagem colada da área de transferência. As imagens escolhidas aparecem como prévias removíveis acima do campo até o envio e vão no campo `images` do `POST /chat`, como data URLs, com ou sem streaming. Dá para enviar só imagem, sem texto.

#### Scenario: Anexar e enviar
- **WHEN** o usuário anexa uma foto PNG, escreve "o que é isto?" e envia
- **THEN** o front envia `POST /chat` com `prompt` "o que é isto?" e `images` com o data URL da foto, e as prévias somem do campo

#### Scenario: Colar imagem
- **WHEN** o usuário cola uma imagem copiada (Ctrl+V) na caixa de mensagem
- **THEN** a imagem aparece como prévia, como se tivesse sido anexada

#### Scenario: Remover antes de enviar
- **WHEN** o usuário anexa duas imagens e remove uma pela prévia
- **THEN** só a outra vai no `images` do envio

#### Scenario: Só imagem
- **WHEN** o campo de texto está vazio e há uma imagem anexada
- **THEN** o envio fica habilitado e o `POST /chat` vai sem `prompt` e com a imagem

### Requirement: Limites de imagem checados no front
Antes de anexar, o front SHALL recusar arquivos que não sejam PNG, JPEG, WebP ou GIF, arquivos acima de 5 MB e o que passar de 4 imagens na mensagem, mostrando o motivo junto à caixa de mensagem e mantendo as imagens já anexadas e o texto digitado.

#### Scenario: Arquivo grande demais
- **WHEN** o usuário tenta anexar uma imagem de 6 MB
- **THEN** a imagem não é anexada, o front mostra que o limite é 5 MB e nada é enviado ao backend

#### Scenario: Quinta imagem
- **WHEN** há 4 imagens anexadas e o usuário tenta anexar outra
- **THEN** a quinta não é anexada e o front mostra que o limite é 4

### Requirement: Imagens no histórico da conversa
O front SHALL mostrar as imagens de cada mensagem do usuário como miniaturas junto ao texto, tanto na mensagem recém-enviada quanto ao abrir a thread (a partir de `images` de `GET /threads/{id}/history`). Clicar numa miniatura abre a imagem em tamanho maior dentro da página.

#### Scenario: Abrir thread com imagem
- **WHEN** o usuário abre uma thread cuja primeira mensagem tem texto e uma imagem
- **THEN** essa mensagem aparece com o texto e a miniatura da imagem

#### Scenario: Ampliar
- **WHEN** o usuário clica na miniatura
- **THEN** a imagem abre ampliada na própria página e fecha sem perder a conversa

### Requirement: Proxy aceita mensagens com imagens
O proxy de `/api` SHALL aceitar requisições de até 30 MB, tanto na imagem do front quanto na imagem única e no servidor de desenvolvimento, para que uma mensagem com 4 imagens de 5 MB (em base64) chegue ao backend.

#### Scenario: Quatro imagens grandes
- **WHEN** o usuário envia uma mensagem com 4 imagens de quase 5 MB pelo front publicado
- **THEN** a requisição chega ao backend e não é recusada pelo proxy com 413

### Requirement: Tela de canais
O front SHALL ter uma tela **Channels**, aberta por um botão no cabeçalho do chat, com a lista de canais e, para cada um, o nome, o bot, o assistant e o estado da conexão. Voltar ao chat mantém a thread e o assistant que estavam abertos.

#### Scenario: Abrir e voltar
- **WHEN** o usuário abre a tela de canais e volta ao chat
- **THEN** a conversa aberta antes continua na tela

#### Scenario: Nenhum canal
- **WHEN** não há canais cadastrados
- **THEN** a tela explica o que é um canal e oferece a ação de criar

### Requirement: Chat acompanha outros clientes
Com o chat visível, o front SHALL atualizar a lista de threads e a conversa aberta quando outro cliente, como um canal, escrever nelas. A atualização não interrompe uma resposta que está chegando nem remove da tela chamadas de tool e métricas.

#### Scenario: Mensagem do Telegram com a conversa aberta
- **WHEN** a thread de um contato está aberta no chat e ele envia uma mensagem
- **THEN** a mensagem e a resposta aparecem sem recarregar a página

### Requirement: Configuração de canal pelo front
A tela SHALL permitir criar, editar, ativar, desativar e apagar canais. Na edição, o token salvo aparece só com o começo e o fim, e um botão permite trocá-lo com o canal inativo. A lista de assistants é lida de novo ao abrir o formulário. A etapa **1. Message** tem a opção de mostrar o bot digitando. Apagar pede confirmação, citando o nome do canal.

#### Scenario: Criar canal
- **WHEN** o usuário informa nome, token e assistant e salva
- **THEN** o canal aparece na lista, inativo, com o nome de usuário do bot

#### Scenario: Token salvo
- **WHEN** o usuário abre a etapa **1. Message** de um canal existente
- **THEN** vê as pontas do token salvo, e salvar sem trocá-lo mantém o token

#### Scenario: Assistant criado em outra aba
- **WHEN** um assistant é criado fora da tela e o usuário abre a etapa **2. Run**
- **THEN** o assistant aparece na lista

#### Scenario: Erro do backend
- **WHEN** o backend recusa o token
- **THEN** o formulário continua aberto, com o que foi digitado, e mostra a mensagem do backend

#### Scenario: Bot em uso por outra integração
- **WHEN** o usuário ativa um canal cujo bot tem webhook
- **THEN** o front avisa que a outra integração deixará de receber mensagens e só substitui o webhook depois da confirmação

### Requirement: Fluxo visual do canal
A tela do canal SHALL mostrar um fluxo com os nós **1. Message**, **2. Run** e **3. Output**, ligados nessa ordem. A estrutura é fixa: o usuário pode navegar e dar zoom, mas não criar, ligar ou apagar nós. Acionar **1. Message** ou **3. Output**, com o mouse ou o teclado, abre a configuração da etapa; acionar **2. Run** abre o espaço de trabalho da run.

#### Scenario: Configurar a etapa da run
- **WHEN** o usuário aciona o nó **2. Run**, escolhe outro assistant em **Assistant & threads** e salva
- **THEN** ao voltar ao canal, o nó mostra o novo assistant, que responde a próxima mensagem recebida

#### Scenario: Configurar o acesso
- **WHEN** o usuário aciona o nó **1. Message** e informa um grupo exigido
- **THEN** o nó mostra que o acesso é restrito ao grupo

#### Scenario: Uso pelo teclado
- **WHEN** o usuário navega até um nó com Tab e pressiona Enter
- **THEN** a configuração da etapa abre

#### Scenario: Estrutura fixa
- **WHEN** o usuário seleciona um nó e pressiona Delete ou Backspace
- **THEN** o fluxo continua com os três nós e as ligações

### Requirement: Mensagem selecionada no fluxo
Ao escolher uma mensagem na lista, o fluxo SHALL mostrar em cada nó o estado daquela mensagem e destacar o caminho percorrido. Sem mensagem escolhida, os nós mostram só a configuração.

#### Scenario: Run que falhou
- **WHEN** o usuário escolhe uma mensagem cuja run falhou
- **THEN** o nó **1. Message** mostra `accepted`, o **2. Run** mostra `failed` e o **3. Output** mostra `notice_sent`

#### Scenario: Mensagem em andamento
- **WHEN** a run da mensagem escolhida termina com a tela aberta
- **THEN** os nós passam ao novo estado sem recarregar a página

### Requirement: Acompanhamento das três etapas
Abaixo do fluxo, a tela do canal SHALL listar cada mensagem em uma linha com três etapas, **1. Message**, **2. Run** e **3. Output**, cada uma com o seu estado em texto, e não só em cor. A lista se atualiza sozinha enquanto a tela está visível e carrega mensagens mais antigas sob demanda.

#### Scenario: Nova mensagem
- **WHEN** um contato envia uma mensagem com a tela aberta
- **THEN** a linha aparece e as etapas avançam sem recarregar a página

#### Scenario: Detalhe do erro
- **WHEN** uma run falhou
- **THEN** a linha mostra `failed` e o usuário consegue ler o motivo

#### Scenario: Abrir a conversa
- **WHEN** o usuário aciona abrir a thread em uma linha
- **THEN** o chat abre com o histórico dessa thread

### Requirement: Ações sobre a mensagem
Cada linha SHALL oferecer só as ações válidas para o seu estado: **Stop**, quando está em fila ou com run ativa, e tentar de novo, quando a run ou o envio falhou. Com a run em `requires_action`, a linha mostra o nome e os argumentos de cada tool e um campo para o resultado.

#### Scenario: Cancelar
- **WHEN** o usuário aciona **Stop** numa mensagem com run ativa
- **THEN** o botão fica desativado enquanto a run para, a linha passa a `cancelled` e o **Stop** some

#### Scenario: Tentar de novo
- **WHEN** o usuário tenta de novo uma mensagem cuja run falhou
- **THEN** a linha mostra a nova run em andamento

#### Scenario: Resultado de tool
- **WHEN** a run espera duas tools e o usuário informa os dois resultados
- **THEN** o front envia os dois juntos e a run continua

### Requirement: Configuração de mídia do canal
A etapa **1. Message** SHALL permitir ligar a leitura de áudio e a de imagem, escolhendo o modelo de cada uma. A etapa **3. Output** SHALL permitir escolher quando responder em áudio, o modelo e a voz. Os nós do fluxo mostram o que está ligado, e a tela avisa que a mídia é enviada ao provedor do modelo e tem custo.

#### Scenario: Ligar a transcrição
- **WHEN** o usuário liga o áudio em **1. Message**, escolhe o modelo e salva
- **THEN** o nó mostra que o canal aceita áudio

#### Scenario: Escolher o modelo de imagem
- **WHEN** o usuário abre a lista de modelos de imagem
- **THEN** a lista oferece os modelos que aceitam imagem

#### Scenario: Responder em áudio
- **WHEN** o usuário escolhe responder em áudio em **3. Output**
- **THEN** os campos de modelo e voz aparecem e são obrigatórios

### Requirement: Mídia no acompanhamento
A lista de mensagens SHALL indicar, em texto e não só por ícone, quando a mensagem veio de um áudio ou de uma imagem, e mostrar o texto extraído. Uma resposta enviada sem o áudio pedido mostra o motivo.

#### Scenario: Áudio transcrito
- **WHEN** um áudio foi transcrito
- **THEN** a linha mostra que a mensagem era um áudio e a sua transcrição

#### Scenario: Áudio de saída falhou
- **WHEN** a resposta foi enviada em texto e a voz falhou
- **THEN** a etapa 3 mostra `sent`, e o usuário consegue ler o motivo da falha do áudio

### Requirement: Anexar áudio e PDF
A caixa de mensagem SHALL aceitar áudio e PDF pelo mesmo botão de anexar imagens e por arrastar e soltar. Cada arquivo aparece com nome, tamanho e ação de remover até o envio. O front recusa antes do envio o que passa dos limites, com o motivo, e mantém o texto e os outros anexos.

#### Scenario: Anexar e enviar
- **WHEN** o usuário anexa `nota.pdf`, escreve "qual é o total?" e envia
- **THEN** a conversa mostra a pergunta com o arquivo e, depois, a resposta

#### Scenario: Arquivo não aceito
- **WHEN** o usuário tenta anexar uma planilha
- **THEN** o arquivo não é anexado, e o front diz quais tipos são aceitos

#### Scenario: Falha na leitura
- **WHEN** o servidor não consegue ler o arquivo
- **THEN** o motivo aparece, e o texto e os anexos voltam para a caixa de mensagem

### Requirement: Gravar áudio
A caixa de mensagem SHALL permitir gravar pelo microfone, com o tempo visível e as ações de parar e descartar. A gravação vira um anexo, que pode ser ouvido antes do envio. Sem permissão ou sem microfone, o front diz o motivo.

#### Scenario: Gravar e enviar
- **WHEN** o usuário grava, para, ouve e envia
- **THEN** o áudio é transcrito e o assistant responde

#### Scenario: Permissão negada
- **WHEN** o navegador nega o acesso ao microfone
- **THEN** o front explica que o acesso foi negado, e o resto da tela continua funcionando

### Requirement: Modelos de leitura no painel
O painel da esquerda SHALL permitir escolher o modelo de transcrição e o modelo que lê páginas escaneadas. A escolha vale para todas as conversas daquele navegador. A tela avisa que o arquivo é enviado ao provedor do modelo e que cada leitura tem custo.

#### Scenario: Áudio sem modelo escolhido
- **WHEN** o usuário anexa um áudio sem ter escolhido o modelo de transcrição
- **THEN** o front pede a escolha antes de enviar

### Requirement: Arquivos na conversa
Cada mensagem SHALL mostrar os seus arquivos: um player para o áudio e um link que abre o PDF. O texto extraído fica recolhido, e o usuário pode abri-lo.

#### Scenario: Abrir a thread de novo
- **WHEN** o usuário abre uma thread que tem um áudio
- **THEN** ele consegue ouvir o áudio e ler a transcrição

### Requirement: PDF e arquivos guardados na tela Channels
A etapa **1. Message** SHALL ter as opções de ler PDF e de guardar os arquivos recebidos, com o aviso de que os arquivos dos contatos ficam no banco até o fim da retenção. Na lista de mensagens, um arquivo guardado pode ser ouvido ou aberto.

#### Scenario: Conferir a transcrição
- **WHEN** o usuário seleciona uma mensagem de voz de um canal que guarda os arquivos
- **THEN** a tela mostra o player e a transcrição

#### Scenario: Arquivo não guardado
- **WHEN** a mensagem veio de um canal que não guarda os arquivos
- **THEN** a tela mostra só o texto extraído, como hoje

### Requirement: Contato do Telegram no menu de threads
A thread em uso por um contato do Telegram SHALL mostrar a marca do Telegram e o nome dele, no menu de threads e no botão do cabeçalho do chat.

#### Scenario: Thread de um contato do Telegram
- **WHEN** o assistant tem uma thread do playground e outra em uso por um contato
- **THEN** só a do contato mostra a marca do Telegram e o nome dele, e abri-la mostra o mesmo no cabeçalho

### Requirement: Thread de cada contato na tela Channels
A configuração de **2. Run** de um canal existente SHALL listar os contatos, cada um com a sua thread e as opções de escolher outra, com busca por título e id, de começar uma nova e de abrir a atual no chat. As threads em uso por outro contato aparecem desabilitadas, com o nome dele. As escolhas valem ao salvar. A tela avisa que o contato pode receber qualquer informação da thread escolhida.

#### Scenario: Escolher uma thread
- **WHEN** o usuário escolhe uma thread do playground para um contato e salva
- **THEN** a lista mostra essa thread para o contato, e a próxima mensagem dele aparece nela

#### Scenario: Começar uma nova
- **WHEN** o usuário escolhe começar uma thread nova e salva
- **THEN** o contato aparece sem thread até a próxima mensagem dele

#### Scenario: Nenhum contato
- **WHEN** ninguém escreveu para o canal
- **THEN** a tela explica que o contato aparece depois da primeira mensagem

#### Scenario: Assistant trocado no mesmo formulário
- **WHEN** o usuário troca o assistant sem ter salvado
- **THEN** a escolha de threads fica desabilitada, com o aviso de que cada contato vai começar uma conversa nova

#### Scenario: Escolha recusada
- **WHEN** o backend recusa a thread ao salvar
- **THEN** o formulário continua aberto com o motivo e o nome do contato

### Requirement: Thread reaberta ao recarregar
O front SHALL lembrar no navegador a thread aberta e reabri-la ao recarregar a página. "Nova thread" apaga essa lembrança.

#### Scenario: Recarregar a página
- **WHEN** o usuário recarrega a página com uma thread aberta e envia um PDF
- **THEN** a conversa volta à tela, e o PDF entra nessa mesma thread

#### Scenario: Conversa nova
- **WHEN** o usuário aciona nova thread e recarrega a página
- **THEN** o chat fica em uma conversa nova vazia

#### Scenario: Thread apagada
- **WHEN** a thread lembrada não existe mais
- **THEN** o chat abre em uma conversa nova, sem mensagem de erro

#### Scenario: Envio antes de a conversa carregar
- **WHEN** a página foi recarregada e a thread lembrada ainda está carregando
- **THEN** o envio fica desabilitado até ela abrir

### Requirement: Proxy acompanha o endereço do backend
Na imagem do front, o proxy de `/api` SHALL voltar a alcançar o backend em até 10 segundos depois que o nome de `BACKEND_URL` passa a apontar para outro endereço e o backend está no ar, sem reiniciar o front. O servidor DNS SHALL ser o configurado no próprio container, em IPv4 ou IPv6. `BACKEND_URL` é esquema, host e porta, sem caminho nem barra no fim.

#### Scenario: Backend recriado com outro IP
- **WHEN** o container do backend é recriado, recebe outro IP e fica saudável
- **THEN** em até 10 segundos uma chamada a `/api` é respondida pelo backend novo, sem reiniciar o front

#### Scenario: Backend fora do ar por um tempo
- **WHEN** o backend para, o front recebe chamadas a `/api` e depois o backend volta
- **THEN** as chamadas feitas durante a parada respondem 502, e as feitas depois da volta são atendidas

#### Scenario: Front iniciado antes do backend
- **WHEN** o front inicia quando o nome do backend ainda não existe no DNS e o backend sobe depois
- **THEN** o front continua no ar, e `/api` passa a responder sem reiniciá-lo

#### Scenario: DNS em IPv6
- **WHEN** o container do front tem só um servidor DNS IPv6, como na rede privada da Railway
- **THEN** o front inicia e usa esse servidor para encontrar o backend

#### Scenario: Caminho e parâmetros preservados
- **WHEN** o navegador envia `GET /api/threads?limit=2&q=a%20b%26c`
- **THEN** o backend recebe `GET /threads?limit=2&q=a%20b%26c`

### Requirement: Imagens geradas na resposta
O front SHALL mostrar as imagens da resposta do assistente (o `images` da resposta `message`, com ou sem streaming) como miniaturas na própria resposta, assim que ela chega e também ao reabrir a thread, com a mesma ampliação das imagens enviadas.

#### Scenario: Pedir uma imagem
- **WHEN** o usuário pede "gere uma imagem de um gato" e o assistente responde com uma imagem gerada
- **THEN** a resposta aparece com o texto e a miniatura da imagem, sem recarregar a thread

#### Scenario: Ampliar a imagem gerada
- **WHEN** o usuário clica na miniatura da imagem gerada
- **THEN** a imagem abre ampliada na própria página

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

### Requirement: Nome completo do assistant no seletor
O seletor de assistant SHALL ocupar a largura da sidebar, sem dividir a linha com as ações, para o nome do assistant selecionado aparecer completo. Ao passar o mouse, o seletor mostra o nome, o modelo e o id.

#### Scenario: Nome longo
- **WHEN** o assistant selecionado tem um nome de 30 caracteres
- **THEN** o nome aparece inteiro no seletor fechado, e o nome, o modelo e o id aparecem inteiros ao passar o mouse

### Requirement: Aviso de modelo que também gera imagem
No seletor de modelo, os itens com `image` em `output_modalities` SHALL ter uma etiqueta "image output". Com um desses modelos escolhido, o seletor SHALL mostrar o aviso "This model also generates images, but only its text reply is used here." Os modelos sem essa saída não têm etiqueta nem aviso.

#### Scenario: Modelo escolhido gera imagem
- **WHEN** o usuário escolhe um modelo com `output_modalities` `["text","image"]`
- **THEN** o seletor mostra o aviso e o chat continua funcionando com a resposta em texto

#### Scenario: Modelo só de texto
- **WHEN** o modelo escolhido tem `output_modalities` `null` ou `["text"]`
- **THEN** o seletor não mostra o aviso

### Requirement: Aviso de modelo sem suporte a tools
No seletor de modelo, os itens com `supports_tools` `false` SHALL ter uma etiqueta "no tools". Com um desses modelos escolhido, o seletor SHALL avisar "This model does not support tools, so the system tools are left out." e, quando o assistant ou a configuração global tiver tools, "This model does not support tools. Remove the assistant's tools or choose another model."

#### Scenario: Assistant com tools
- **WHEN** o assistant tem tools e o usuário escolhe um modelo com `supports_tools` `false`
- **THEN** o seletor pede para tirar as tools ou escolher outro modelo

#### Scenario: Sem tools
- **WHEN** não há tools e o modelo escolhido tem `supports_tools` `false`
- **THEN** o seletor avisa que as tools do sistema ficam de fora, e o chat funciona

### Requirement: Ordem dos modelos por texto e preço
Em cada provedor do seletor, os modelos SHALL vir nesta ordem: favoritos, na ordem recebida; depois os que respondem só texto; depois os que também geram imagem. Em cada grupo, do menor ao maior preço (entrada + saída), com os sem preço no fim, e então do mais novo ao mais antigo. O card SHALL mostrar o preço de entrada e de saída por 1M tokens, quando conhecido.

#### Scenario: Texto antes de imagem
- **WHEN** o provedor tem um modelo de saída `["text","image"]` mais barato que um modelo só de texto
- **THEN** o modelo só de texto vem antes

#### Scenario: Mais barato primeiro
- **WHEN** dois modelos só de texto custam 0.3 + 2.5 e 0.1 + 0.4 por 1M tokens, e um terceiro não tem preço
- **THEN** a ordem é o de 0.1 + 0.4, o de 0.3 + 2.5 e por último o sem preço

### Requirement: Custo de cada resposta
O chat SHALL mostrar, em cada resposta do modelo recebida na sessão, o custo em dólares ao lado dos tokens de entrada e saída. Sem custo conhecido, SHALL mostrar "no price" no lugar do valor, e nunca "$0".

#### Scenario: Resposta com custo
- **WHEN** a resposta chega com `cost_usd` 0,0011, `prompt_tokens` 1000 e `completion_tokens` 200
- **THEN** a mensagem mostra os tokens e o custo de US$ 0.0011

#### Scenario: Resposta sem preço
- **WHEN** a resposta chega com `cost_usd` `null`
- **THEN** a mensagem mostra os tokens e "no price"

### Requirement: Custo da thread no cabeçalho
O cabeçalho do chat SHALL mostrar o custo e os tokens da thread aberta, lidos de `GET /usage/costs?thread_id=...`, e atualizar os valores depois de cada resposta. Quando a thread tem chamadas sem preço, o valor SHALL vir marcado como parcial.

#### Scenario: Nova resposta
- **WHEN** chega uma resposta na thread aberta
- **THEN** o custo e os tokens do cabeçalho aumentam

#### Scenario: Thread com chamadas sem preço
- **WHEN** a thread tem uma chamada sem preço
- **THEN** o custo aparece marcado como parcial, com a dica de quantas chamadas ficaram sem preço

### Requirement: Página de custos
O front SHALL ter uma página **Costs**, no menu, com os dados de `GET /usage/costs` e o filtro de período **Today**, **7 days** e **30 days** (padrão). A página SHALL mostrar o custo total, o de entrada e o de saída, os tokens, o custo médio por 1M tokens, as chamadas sem preço, e as tabelas por modelo, por thread (com link para abrir a thread) e por assistant, do mais caro ao mais barato.

#### Scenario: Trocar o período
- **WHEN** o usuário escolhe **Today**
- **THEN** a página mostra os totais e as tabelas só com as chamadas de hoje

#### Scenario: Abrir uma thread cara
- **WHEN** o usuário clica numa thread da tabela por thread
- **THEN** o chat abre essa thread

#### Scenario: Sem chamadas
- **WHEN** não houve chamadas no período
- **THEN** a página mostra US$ 0 e uma mensagem de que não há gastos no período

### Requirement: Avisos da página de custos
A página **Costs** SHALL dizer que os valores são estimados pelo preço público dos modelos, e avisar quando o armazenamento é em memória e os totais cobrem só os últimos eventos.

#### Scenario: Servidor em memória
- **WHEN** `GET /usage/costs` responde com `store` `memory`
- **THEN** a página mostra o aviso de que os totais cobrem só os últimos eventos

### Requirement: Fluxos no nó da run
O nó **2. Run** SHALL se destacar dos outros dois como a etapa que executa a lógica: maior, com o selo "Runs the logic" e a chamada **Open editor**. Com fluxos ligados, ele SHALL mostrar quantos fluxos publicados o assistant declara e o nome de até três fluxos do assistant, marcando os não publicados. A aba **Assistant & threads** SHALL listar os fluxos do assistant, com o nome da tool e o estado (`published`, `draft changes` ou `not published`).

#### Scenario: Assistant com fluxos
- **WHEN** o assistant do canal declara dois fluxos publicados
- **THEN** o nó **2. Run** mostra "2 flows" e o nome dos dois, e a aba **Assistant & threads** lista os dois

#### Scenario: Fluxos desligados
- **WHEN** o backend responde 404 em `/flows`
- **THEN** o nó e o espaço de trabalho não mostram nada de fluxos nem a aba **Databases**

### Requirement: Editor de fluxo
Cada aba de fluxo do espaço de trabalho da run SHALL ser o editor do fluxo, com um canvas em que o usuário arrasta nós da paleta (HTTP request, Postgres, Switch, Set, Tool output), liga uma saída a uma entrada, apaga nós e fios com Delete, e edita o nó selecionado num painel lateral. O gatilho Tool sempre existe e não pode ser apagado. **Save** grava o rascunho.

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
- **WHEN** o usuário fecha a aba de um fluxo com alterações não salvas
- **THEN** o espaço de trabalho pede confirmação antes de descartar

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

### Requirement: Execuções no editor
O editor SHALL ter uma aba com as execuções do fluxo, mais novas primeiro, com o filtro "Only errors". Escolher uma execução mostra no canvas o caminho percorrido, a versão usada, e a entrada, a saída e o erro de cada nó.

#### Scenario: Execução de uma conversa
- **WHEN** um contato do canal faz o assistant chamar o fluxo e o usuário abre a aba de execuções
- **THEN** a execução aparece com a thread, e o canvas mostra o caminho dela

### Requirement: Debug por nó no editor
Cada nó do fluxo SHALL ter um botão de debug que liga ou desliga o nó na aba **Debug**, guardado no navegador por fluxo. A aba SHALL listar, em ordem de execução, o `msg.payload` que saiu de cada nó ligado (todos quando nenhum está ligado) na execução mostrada, com a porta e o tempo, e permitir ver o `msg` inteiro e copiar o JSON. Para o Tool output, mostra o resultado; para um nó que falhou, a entrada e o erro. Depois de um **Test**, a aba Debug abre.

#### Scenario: Só os nós escolhidos
- **WHEN** o usuário liga o debug só no nó Postgres e testa o fluxo
- **THEN** a aba Debug abre e lista só o Postgres, com o `msg.payload` que ele devolveu

#### Scenario: Escolha mantida
- **WHEN** o usuário liga o debug de um nó, sai do editor e abre o mesmo fluxo de novo
- **THEN** o nó continua com o debug ligado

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

### Requirement: Parar a resposta no chat
Enquanto a resposta é gerada, o chat SHALL mostrar **Stop** no lugar do botão de enviar, com o streaming ligado ou desligado; Esc no chat faz o mesmo. Depois de parar, o texto recebido continua na tela e a caixa de mensagem volta a aceitar texto.

#### Scenario: Parar com streaming
- **WHEN** o usuário aciona **Stop** enquanto o texto chega
- **THEN** o texto para, continua na tela marcado como interrompido, e o usuário consegue enviar outra mensagem

#### Scenario: Parar sem streaming
- **WHEN** **Stream responses** está desligado e o usuário aciona **Stop** durante a espera
- **THEN** a espera termina e aparece o texto já gerado, ou o aviso de que a resposta foi parada quando não havia texto

#### Scenario: Esc em outra janela
- **WHEN** uma janela está aberta sobre o chat e o usuário aperta Esc durante a geração
- **THEN** só a janela fecha, e a resposta continua

### Requirement: Marca de resposta incompleta
O chat SHALL marcar a resposta interrompida com **Stopped** e a cortada pelo limite com um aviso de que atingiu o limite de tokens, também ao reabrir a conversa.

#### Scenario: Recarregar a página
- **WHEN** o usuário para uma resposta e recarrega a página
- **THEN** o texto recebido aparece com a marca **Stopped**

#### Scenario: Resposta cortada
- **WHEN** a resposta atinge o limite de tokens
- **THEN** a mensagem mostra o texto e o aviso do limite

### Requirement: Parar uma run do playground em Channels
No item **Playground** da tela Channels, cada envio com run em andamento ou esperando uma tool SHALL oferecer **Stop** sem precisar abrir o log.

#### Scenario: Parar pela lista
- **WHEN** o usuário aciona **Stop** num envio em andamento
- **THEN** o log não abre nem fecha, o botão fica desativado e o envio passa a `cancelled`

### Requirement: Opção do texto de falha no canal
A etapa **3. Output** SHALL ter uma opção para enviar ou não o texto de falha ao contato, ao lado do campo do texto. Com ela desligada, o texto continua guardado e a etapa do fluxo mostra que nada é enviado.

#### Scenario: Desligar o aviso
- **WHEN** o usuário desliga a opção e salva
- **THEN** o campo do texto fica desativado, com o conteúdo mantido, e o nó mostra que o contato não recebe aviso

### Requirement: Ordenação por custo-benefício, qualidade, popularidade e preço
O seletor de modelo SHALL ter "Sort by" com "Best value" (padrão), "Quality", "Popular" e "Price". Em todas, os favoritos vêm primeiro e os modelos só de texto antes dos que também geram imagem. "Quality" ordena pela inteligência, da maior para a menor; "Best value" pela inteligência dividida pelo preço; "Popular" pela posição no top semanal; "Price" do mais barato ao mais caro. Os modelos sem a informação usada pela ordem vêm no fim do grupo. A escolha fica guardada no navegador.

#### Scenario: Melhor custo-benefício
- **WHEN** dois modelos têm a mesma inteligência e um custa metade do outro
- **THEN** em "Best value" o mais barato vem antes

#### Scenario: Sem nota
- **WHEN** a ordem é "Quality" e um modelo não tem inteligência
- **THEN** ele vem depois dos que têm, no seu grupo

### Requirement: Gratuitos à parte
Os modelos de preço zero SHALL ficar numa seção "Free (for testing)", fechada por padrão, depois dos pagos, com o aviso de que costumam ter limite de uso baixo e qualidade menor e de que alguns provedores podem usar as conversas.

#### Scenario: Modelo gratuito
- **WHEN** o provedor lista um modelo com preço de entrada e de saída zero
- **THEN** ele aparece só na seção "Free (for testing)"

### Requirement: Nota e crédito no seletor
O card SHALL mostrar a inteligência, quando existe. Quando a listagem tiver `scores_info`, o rodapé do seletor SHALL creditar as fontes com link.

#### Scenario: Crédito no rodapé
- **WHEN** o seletor abre e a listagem tem `scores_info`
- **THEN** o rodapé mostra "Scores: Artificial Analysis, via OpenRouter", com links

### Requirement: Sugestões de áudio pela lista curada
As sugestões de modelo de transcrição e de voz, no painel lateral e no canal, SHALL vir de `GET /models/audio`, com os recomendados primeiro e marcados; qualquer nome continua podendo ser digitado.

#### Scenario: Recomendado primeiro
- **WHEN** o usuário abre as sugestões de modelo de transcrição
- **THEN** os recomendados aparecem primeiro, marcados

### Requirement: Aba Text primeiro
O seletor SHALL mostrar as abas na ordem **Text**, **Image**, **OCR** e **All**, e abrir em **Text**. **Text** SHALL reunir os modelos que respondem só em texto, aceitem ou não imagem na entrada; **All** inclui também os que geram imagem.

#### Scenario: Modelo que lê imagem e responde em texto
- **WHEN** o seletor abre com um modelo da Anthropic que aceita imagem na entrada
- **THEN** o modelo aparece na aba Text, que já vem selecionada, e também na aba Image

#### Scenario: Modelo que gera imagem
- **WHEN** um modelo tem imagem na saída
- **THEN** ele não aparece em Text e aparece em All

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

### Requirement: Chamadas paralelas no editor do assistant
O editor do assistant SHALL ter a opção **Parallel tool calls**, ligada por padrão num assistant novo e com o valor do assistant na edição, explicando que ligada o modelo pode pedir várias tools numa resposta (menos chamadas ao modelo) e que se desliga para modelos que erram ao fazer isso. Salvar envia `parallel_tool_calls`.

#### Scenario: Desligar no editor
- **WHEN** o usuário desliga **Parallel tool calls** e salva
- **THEN** o front envia `parallel_tool_calls` `false`, e ao reabrir o editor a opção aparece desligada

### Requirement: Playground na tela de Channels
A lista da tela **Channels** SHALL ter, no topo e separado dos canais, um item fixo **Playground** em violeta, que mostra os envios do playground, mais recentes primeiro, com filtro por assistant (todos, cada um, sem assistant) e **Load more**. Cada envio é uma linha com uma caixa violeta com o input (e quantas imagens e arquivos), o assistant, a hora, o status da run, as tools chamadas com as falhas em vermelho (ou "no tools") e o começo da resposta ou o erro.

#### Scenario: Ver se a tool funcionou
- **WHEN** o usuário manda "busque o pedido A1002" no playground e depois abre **Channels** › **Playground**
- **THEN** a linha mostra a caixa violeta com a mensagem, o status `completed` e `consultar_pedido`; ao clicar, o log mostra os argumentos, o resultado e os nós do fluxo

### Requirement: Log da run do playground
Clicar numa linha do Playground SHALL expandir o log da run, o mesmo das mensagens dos canais. A lista se atualiza enquanto está aberta e a aba do navegador está visível. Uma run em `requires_action` mostra que espera o resultado da tool no playground; a tela não envia o resultado.

#### Scenario: Tool que falhou
- **WHEN** uma tool de fluxo devolve erro numa mensagem do playground
- **THEN** a linha mostra a contagem de falhas em vermelho, e o log mostra a tool com o erro

### Requirement: Versão no menu
O menu do playground SHALL mostrar, no rodapé, a versão do frontend e a data e hora do build dele, no fuso de quem abre a tela (por exemplo `Agent Server v0.1.0 · built 2026-12-22 15:40`, no mesmo formato em qualquer idioma do navegador). A informação SHALL estar no menu com o login ligado e desligado.

#### Scenario: Versão e data do build
- **GIVEN** frontend e backend na versão `0.1.0`, o frontend construído em 2026-12-22 às 18:40 UTC
- **WHEN** um usuário no fuso de São Paulo abre o menu
- **THEN** o rodapé mostra a versão `v0.1.0` e `built 2026-12-22 15:40`, sem aviso

### Requirement: Aviso de frontend e backend diferentes
Quando a versão que o backend informa difere da do frontend, o menu SHALL mostrar também a do backend, com a data do build dele, em destaque, dizendo que um dos dois não foi reconstruído. A data do build sozinha não conta como diferença. Se o backend não responder a versão, o menu SHALL mostrar só a do frontend, sem aviso.

#### Scenario: Backend antigo
- **GIVEN** o frontend na versão `0.2.0` e o backend respondendo `0.1.0`
- **WHEN** o usuário abre o menu
- **THEN** o menu mostra a versão do frontend e, em destaque, `backend v0.1.0` com a data do build dele, e o aviso de que frontend e backend estão em versões diferentes

#### Scenario: Mesma versão, builds em horas diferentes
- **GIVEN** os dois na versão `0.1.0`, construídos com alguns segundos de diferença
- **WHEN** o usuário abre o menu
- **THEN** o rodapé mostra só a versão e a data do frontend, sem aviso

#### Scenario: Backend sem resposta
- **WHEN** o usuário abre o menu e `GET /version` falha
- **THEN** o rodapé mostra a versão e a data do frontend, sem aviso e sem erro

### Requirement: API na tela de Channels
A lista da tela **Channels** SHALL ter, logo abaixo do **Playground** e separado dos canais, um item fixo **API**, que mostra as runs que chegaram pela API, mais recentes primeiro, com filtro por assistant e por chave e **Load more**. Cada run é uma linha como a do Playground (input, assistant, hora, status, tools e o começo da resposta ou o erro), com a entrada (`/chat` ou `/v1`) e os últimos caracteres do hash da chave, ou `playground key` quando a run foi criada com a chave do playground.

#### Scenario: Integração que chama o /v1
- **WHEN** um programa cria uma run pelo `/v1` com a mensagem "busque o pedido A1002" e o usuário abre **Channels** › **API**
- **THEN** a linha mostra a mensagem, `/v1`, o final do hash da chave, o status e `consultar_pedido`

#### Scenario: Filtrar por chave
- **WHEN** dois programas, com chaves diferentes, criaram runs e o usuário escolhe a chave de um deles no filtro
- **THEN** a lista mostra só as runs desse programa

### Requirement: Log e Stop da run da API
Clicar numa linha da API SHALL expandir o log da run, o mesmo do Playground e dos canais, e uma run em andamento ou esperando uma tool SHALL oferecer **Stop**. A lista se atualiza enquanto está aberta e a aba do navegador está visível. Uma run em `requires_action` mostra que espera o resultado da tool do programa cliente; a tela não envia o resultado.

#### Scenario: Run esperando o programa
- **WHEN** uma run do `/v1` está em `requires_action` esperando a tool do cliente
- **THEN** a linha mostra que espera o resultado do programa e oferece **Stop**, e o log mostra a tool pedida com os argumentos

### Requirement: Mensagens anteriores na linha da API
Quando uma run da lista **API** responde a mais de uma mensagem do usuário, a linha SHALL mostrar, junto do input, quantas vieram antes dele ("+2 messages"), e a linha aberta SHALL mostrar o texto delas acima do input, mais antiga primeiro.

#### Scenario: Três mensagens e uma run
- **WHEN** um programa adiciona três mensagens a uma thread, cria uma run e o usuário abre **Channels** › **API**
- **THEN** a linha mostra a terceira mensagem e "+2 messages", e aberta mostra também a primeira e a segunda

### Requirement: Chamadas na run da API
Ao abrir uma run em **Channels** › **API**, a tela SHALL mostrar, acima do log, uma seção **Calls** em cascata: as chamadas do programa em volta da run, mais antiga primeiro, com hora, método, rota, status HTTP e duração em colunas fixas e uma barra na posição e no tamanho de cada chamada, num eixo de tempo comum com o lado do servidor; num grupo de consultas, quantas foram e o último status lido, com a barra do primeiro ao último `GET`. A seção se atualiza enquanto a run não termina.

#### Scenario: Programa que não enviou o resultado
- **WHEN** uma run está em `requires_action` e o programa só a consultou depois disso
- **THEN** a seção mostra o grupo de consultas com o último status `requires_action`, nenhum envio de resultado depois dele, e a tool do cliente como aguardando

#### Scenario: Colunas alinhadas
- **WHEN** a seção lista chamadas com rotas de tamanhos diferentes
- **THEN** o status, a duração e o começo das barras ficam alinhados de uma linha para outra

### Requirement: Log da run na lista de mensagens
Clicar numa mensagem da lista do canal que tem run SHALL expandir a linha com o log da run: o resumo (modelo, duração e tokens) e, em ordem, cada chamada ao modelo com as tools que pediu (nome, tipo, duração e estado). Clicar de novo recolhe o log.

#### Scenario: Ver as tools de uma mensagem
- **WHEN** o usuário clica numa mensagem cuja run chamou `buscar_pedido` e respondeu
- **THEN** a linha expande com a chamada ao modelo, a tool `buscar_pedido` com tipo, duração e estado, e a resposta

### Requirement: Detalhes de uma tool no log
Abrir uma tool no log SHALL mostrar os argumentos e o resultado. Uma tool que é um fluxo SHALL mostrar também os nós por onde passou (tipo, porta, duração, erro), e abrir um nó mostra a entrada e a saída.

#### Scenario: Passos de um fluxo
- **WHEN** o usuário abre a tool `buscar_pedido`, que é um fluxo
- **THEN** aparecem os argumentos, o resultado e os nós por onde o fluxo passou, e abrir o nó Postgres mostra o que ele recebeu e devolveu

#### Scenario: Run em andamento
- **WHEN** o log está aberto e a run passa de `in_progress` para `completed`
- **THEN** o log se atualiza com os passos novos, sem o usuário clicar de novo

#### Scenario: Mensagem sem run
- **WHEN** o usuário clica numa mensagem recusada no passo 1, que não criou run
- **THEN** a linha expande só com os detalhes de hoje, sem log

### Requirement: Lado do servidor na cascata
A seção **Calls** SHALL mostrar, na mesma sequência das chamadas do programa e por ordem de início, o que o servidor fez na run, cada linha marcada com o seu lado (`LLM`, `TOOL`): cada chamada ao modelo com a barra dividida em "até o primeiro token" e "resposta", e cada tool com a sua duração. A tool do cliente aparece como espera do programa, ou como aguardando enquanto ele não envia o resultado. Ao passar o mouse numa barra, a tela mostra os números dela.

#### Scenario: Sequência por horário
- **WHEN** o programa criou a run, o modelo começou a responder e o programa passou a consultar a run
- **THEN** a linha do modelo aparece entre a criação da run e o grupo de consultas, na ordem em que cada um começou

#### Scenario: Tool do cliente aguardando
- **WHEN** a run está em `requires_action` e o programa não enviou o resultado
- **THEN** a tool do cliente aparece como aguardando, com a barra crescendo até a hora atual

#### Scenario: Modelo lento para começar
- **WHEN** uma chamada ao modelo levou 2 s até o primeiro token e 0,5 s para o resto
- **THEN** a barra dessa chamada mostra a parte até o primeiro token maior que a da resposta, e ao passar o mouse mostra os dois tempos

### Requirement: Aba Databases
O espaço de trabalho da run SHALL ter a aba **Databases**, depois das abas dos fluxos, com o visualizador de tabelas. À esquerda ficam as conexões `postgres`, cada uma abrindo a árvore de schemas e, dentro deles, as tabelas e views com o ícone do tipo. Com os fluxos desligados, a aba não aparece.

#### Scenario: Abrir uma tabela
- **WHEN** o usuário abre a conexão `loja`, o schema `public` e clica em `pedidos`
- **THEN** a área da direita mostra `pedidos` na aba **Data**

#### Scenario: Sem conexões Postgres
- **WHEN** não há nenhuma conexão `postgres`
- **THEN** a aba explica que as conexões são criadas num nó Postgres ou pelo botão **New connection** da própria aba

### Requirement: Abas Structure e Data
A tabela aberta SHALL ter a aba **Structure**, com colunas, chaves e índices, e a aba **Data**, com as linhas em grade paginada (50 por página). A aba **Data** tem ordenação ao clicar no cabeçalho da coluna, filtros por coluna e operador, a contagem estimada e o botão **Exact count**. Células cortadas pelo servidor aparecem marcadas, e clicar numa célula mostra o valor inteiro que chegou.

#### Scenario: Ordenar e filtrar
- **WHEN** o usuário filtra `status` igual a `pago` e clica no cabeçalho `criado_em`
- **THEN** a grade mostra só os pedidos pagos, ordenados por `criado_em`, a partir da primeira página

#### Scenario: Valor JSON
- **WHEN** o usuário clica numa célula `jsonb`
- **THEN** o valor aparece formatado como JSON

### Requirement: Aba SQL
A tela SHALL ter a aba **SQL**, com um editor de texto, o botão **Run** (também por Ctrl/Cmd+Enter), o resultado em grade, a duração e o aviso quando o resultado foi cortado pelo limite de linhas. Um erro do servidor aparece no lugar do resultado, e o texto do editor é mantido.

#### Scenario: Comando recusado
- **WHEN** o usuário roda `DELETE FROM pedidos`
- **THEN** a tela mostra a mensagem do servidor de que só comandos de leitura são aceitos, e o texto continua no editor

### Requirement: Copiar como consulta
A aba **Data** SHALL ter o botão **Copy as query**, que copia para a área de transferência um SELECT da tabela com as colunas, os filtros atuais como parâmetros nomeados (`:status`), a ordenação e o limite, no formato aceito pelo nó Postgres.

#### Scenario: Consulta copiada
- **WHEN** o usuário filtra `status` igual a `pago` e aciona **Copy as query**
- **THEN** o texto copiado é `SELECT ... FROM "public"."pedidos" WHERE "status" = :status ORDER BY ... LIMIT 50`, e colado num nó Postgres com `status` mapeado traz as mesmas linhas

### Requirement: Ver tabelas a partir do nó Postgres
O painel do nó Postgres no editor de fluxos SHALL ter o link **View tables**, ativo quando há uma conexão escolhida, que mostra a aba **Databases** com essa conexão aberta. O fluxo continua aberto na sua aba, com as alterações não salvas.

#### Scenario: Abrir pela conexão do nó
- **WHEN** o usuário aciona **View tables** num nó Postgres com a conexão `loja`, com alterações não salvas no fluxo
- **THEN** a aba **Databases** aparece com a conexão `loja` expandida, sem pedir confirmação, e voltar à aba do fluxo mostra as alterações

### Requirement: Conexão Supabase no formulário
O formulário de conexão Postgres SHALL ter o botão **Supabase**, que marca o provedor e preenche porta 5432, `sslmode` `require` e o modelo do host e do usuário do session pooler, a completar com a região e a referência do projeto, e a opção **Transaction pooler**, marcada sozinha quando a porta é 6543. O formulário mostra as dicas de IPv6 da conexão direta e de usar um usuário só de leitura.

#### Scenario: Preencher pelo botão
- **WHEN** o usuário aciona **Supabase** num formulário vazio
- **THEN** a porta fica 5432, o `sslmode` fica `require`, o provedor fica `supabase` e os campos de host e usuário mostram o modelo do session pooler

#### Scenario: Porta do transaction pooler
- **WHEN** o usuário troca a porta para 6543
- **THEN** **Transaction pooler** fica marcada

### Requirement: Colar a connection string
O formulário de conexão Postgres SHALL ter o campo **Paste connection string**, que divide uma URI `postgresql://` em host, porta, banco e usuário, põe a senha no campo de segredo e não guarda a URI depois de dividida. Um host do Supabase marca o provedor `supabase`.

#### Scenario: Colar a URI do Supabase
- **WHEN** o usuário cola `postgresql://postgres.abcd:segredo@aws-0-sa-east-1.pooler.supabase.com:6543/postgres`
- **THEN** os campos ficam com o host, a porta 6543, o usuário `postgres.abcd` e o banco `postgres`, a senha vai para o campo de segredo, o provedor fica `supabase` e **Transaction pooler** fica marcada

#### Scenario: URI inválida
- **WHEN** o usuário cola um texto que não é uma URI `postgresql://`
- **THEN** o formulário mostra o motivo e não altera os campos

### Requirement: Espaço de trabalho da run
Acionar o nó **2. Run** SHALL abrir, no lugar da tela do canal e sem passo intermediário, o espaço de trabalho da run. O cabeçalho mostra o canal, com o botão de voltar, e o assistant (nome e modelo). As abas são: **Assistant & threads** (o assistant do canal, os fluxos dele e a thread de cada contato), uma aba por fluxo que o assistant declara, **New flow**, importar e abrir outro fluxo, e **Databases**. Abre na aba do primeiro fluxo, ou em **Assistant & threads** quando não há fluxo.

#### Scenario: Abrir direto no editor
- **WHEN** o usuário aciona o nó **2. Run** de um canal cujo assistant declara `buscar_pedido` e `status_entrega`
- **THEN** o espaço de trabalho abre com as abas `buscar_pedido` e `status_entrega`, mostrando o editor de `buscar_pedido`

#### Scenario: Trocar de aba sem perder alterações
- **WHEN** o usuário altera `buscar_pedido` sem salvar e vai para a aba `status_entrega`
- **THEN** a aba `buscar_pedido` fica marcada como não salva e, ao voltar a ela, as alterações estão lá

#### Scenario: Sair com alterações não salvas
- **WHEN** o usuário volta ao canal com uma aba não salva
- **THEN** o espaço de trabalho pede confirmação citando os fluxos não salvos

#### Scenario: Trocar o assistant
- **WHEN** o usuário escolhe outro assistant em **Assistant & threads** e salva
- **THEN** o cabeçalho mostra o novo assistant e as abas passam a ser os fluxos dele

### Requirement: Executar o SQL do nó Postgres
O painel do nó Postgres SHALL ter o botão **Run** abaixo do SQL, ativo com uma conexão escolhida e um SQL. Ele executa o SQL na conexão do nó, sempre só de leitura, e mostra abaixo o número de linhas, a duração e a grade, ou o erro. Quando o SQL tem `:parâmetros`, **Run** abre uma caixa com um campo por parâmetro, preenchido com o valor do nó quando ele é fixo (uma expressão `{{ }}` fica vazia, com a expressão como dica) ou com o último valor usado; os valores vão como parâmetros.

#### Scenario: SQL sem parâmetros
- **WHEN** o usuário aciona **Run** com `select count(*) from pedidos`
- **THEN** o resultado aparece abaixo do SQL, sem caixa de parâmetros

#### Scenario: SQL com parâmetros
- **WHEN** o SQL tem `:status`, o parâmetro do nó é `{{msg.payload.status}}`, e o usuário aciona **Run**, digita `pago` e confirma
- **THEN** a grade mostra os pedidos pagos

#### Scenario: Nó que grava
- **WHEN** o nó tem **Read only** desligado e o SQL é um `UPDATE`
- **THEN** **Run** mostra o erro de comando recusado, e o painel avisa que a escrita só roda no fluxo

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

### Requirement: Tela Knowledge
O painel SHALL ter a tela Knowledge, com a lista das bases (nome, documentos, assistants que usam) e as ações de criar, editar e apagar. A confirmação de apagar SHALL citar os assistants que perdem a base.

#### Scenario: Apagar base em uso
- **WHEN** o usuário apaga "Catálogo", usada por "Loja"
- **THEN** a confirmação cita "Loja" antes de apagar

### Requirement: Bases indisponíveis no painel
Sem disponibilidade, a tela Knowledge SHALL mostrar o motivo e o que fazer, sem ações de criar ou enviar.

#### Scenario: Armazenamento em memória
- **WHEN** o servidor usa `AGENT_STORE=memory` e o usuário abre Knowledge
- **THEN** a tela explica que documentos precisam de PostgreSQL e como ligá-lo

### Requirement: Criação de base no painel
O formulário de base SHALL oferecer os modelos de embedding sugeridos dos provedores ativos e aceitar outro digitado, com o aviso de que o modelo não muda depois.

#### Scenario: Modelo recusado
- **WHEN** o usuário digita um modelo que o provedor não tem
- **THEN** o erro aparece no campo do modelo e o formulário continua preenchido

### Requirement: Documentos no painel
Dentro de uma base, o usuário SHALL poder enviar vários arquivos (escolhendo ou arrastando), colar um texto, remover um documento e repetir um que falhou. O estado de cada documento SHALL se atualizar sozinho enquanto há indexação e a aba está visível, com o motivo da falha e as páginas escaneadas puladas.

#### Scenario: Vários arquivos
- **WHEN** o usuário arrasta três arquivos e um deles é DOCX
- **THEN** dois são enviados e o terceiro aparece recusado, com os tipos aceitos

#### Scenario: Documento com falha
- **WHEN** a indexação de um documento falha
- **THEN** a linha mostra o motivo e a ação Retry

### Requirement: Busca de teste
Dentro de uma base, o usuário SHALL poder buscar uma pergunta e ver os trechos encontrados com documento, página e nota, sem conversar com um assistant.

#### Scenario: Conferir a base
- **WHEN** o usuário busca "prazo de troca"
- **THEN** a tela lista os trechos do mais ao menos relevante

### Requirement: Bases no editor de assistant
O editor de assistant SHALL ter a seção Knowledge para ligar e desligar bases. Bases de um modelo de embedding diferente das já escolhidas SHALL ficar desabilitadas, com o motivo. Salvar outros campos, ou mudar tools em qualquer tela, SHALL manter as bases ligadas.

#### Scenario: Ligar uma base
- **WHEN** o usuário marca "Catálogo" no assistant "Loja" e salva
- **THEN** a próxima mensagem para "Loja" já pode buscar em "Catálogo"

#### Scenario: Remover uma tool
- **WHEN** o usuário tira uma tool de "Loja" pela sidebar
- **THEN** "Catálogo" continua ligada

### Requirement: Aviso de limite de trechos
A base e o editor de assistant SHALL avisar quando um assistant passa do limite de trechos, com a soma, o limite e o aviso de que a busca pode ficar lenta. O editor SHALL mostrar a soma das bases marcadas e, quando ligar mais uma passa do limite, o motivo da recusa na seção Knowledge.

#### Scenario: Base que cresceu
- **WHEN** um documento novo em "Políticas" leva "Interno" a 40.300 trechos
- **THEN** a tela de "Políticas" e o editor de "Interno" mostram 40.300 de 40.000 e o aviso de lentidão

#### Scenario: Base grande demais
- **WHEN** o usuário marca no editor uma base que leva a soma a 43.000 trechos e salva
- **THEN** a seção Knowledge mostra a soma e o limite, e o formulário continua preenchido

### Requirement: Busca no log da run
O log da run SHALL mostrar `search_knowledge` como as outras tools, com a pergunta, os trechos devolvidos e a duração.

#### Scenario: Ver o que foi encontrado
- **WHEN** o usuário abre no log a chamada de `search_knowledge` de uma mensagem do WhatsApp
- **THEN** a pergunta feita pelo modelo e os trechos com documento e página aparecem

### Requirement: Embeddings na página de custos
A página **Costs** SHALL ter a seção Embeddings, com o custo e os tokens das bases de conhecimento no período, separados em indexação, buscas e verificação do modelo, e dizer que já estão no total. Sem chamadas de embedding no período, a seção SHALL não aparecer.

#### Scenario: Livro indexado
- **WHEN** um documento foi indexado e um assistant fez buscas no período
- **THEN** a seção mostra uma linha para a indexação e outra para as buscas, cada uma com custo, tokens e chamadas

### Requirement: Vídeo do YouTube no painel
A tela Knowledge SHALL ter **Add YouTube video**, com o link e o idioma opcional, e avisar antes do envio que a transcrição é cobrada pelo Apify. O vídeo aparece na lista com o estado, o título e um link para ele, que abre em outra aba.

#### Scenario: Vídeo enviado
- **WHEN** a pessoa envia um link válido
- **THEN** o documento aparece na lista em andamento e muda para o título do vídeo quando a transcrição chega

#### Scenario: Servidor sem token
- **WHEN** `APIFY_TOKEN` não foi definida
- **THEN** o botão aparece desligado e explica qual variável falta

#### Scenario: Vídeo sem legenda
- **WHEN** o documento falha com `transcript_unavailable`
- **THEN** a lista mostra o motivo e oferece **Paste text**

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
