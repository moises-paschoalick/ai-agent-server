# web-frontend Specification

## Purpose

Playground web do Agent Server: uma interface para conversar com o agente pelo contrato síncrono, simular o ciclo de tools do cliente e gerenciar threads, tools, prompt de sistema e modelo. É servido de forma que a API key do backend nunca chegue ao navegador.

## Requirements

### Requirement: Acesso ao backend pela mesma origem
O front SHALL chamar o backend só por caminhos relativos sob `/api` (por exemplo `/api/chat`), e um proxy na mesma origem SHALL repassar `/api/<caminho>` para `<BACKEND_URL>/<caminho>`, acrescentando `Authorization: Bearer <AGENT_API_KEY>`. Isso vale para o servidor de desenvolvimento e para a imagem publicada.

#### Scenario: Chamada pelo proxy
- **WHEN** o front envia `POST /api/chat`
- **THEN** o backend recebe `POST /chat` com `Authorization: Bearer <AGENT_API_KEY>`

#### Scenario: Backend fora do ar
- **WHEN** o backend não responde
- **THEN** o front mostra uma mensagem de erro, sem travar a tela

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
Com "Sem assistant" selecionado, o front SHALL listar as tools de `GET /tools`, tratar como somente leitura as de `kind` `system` e permitir criar, editar e apagar as de `kind` `dynamic`, enviando `name`, `description` e `parameters` (JSON Schema). Com um assistant selecionado, a lista de tools da sidebar mostra as tools `function` dele, e criar, editar e apagar alteram a lista de tools do assistant por `POST /v1/assistants/{id}`, sem tocar no catálogo `/tools`.

#### Scenario: Tool de sistema
- **WHEN** "Sem assistant" está selecionado e o front lista `get_current_datetime`, de `kind` `system`
- **THEN** ela aparece sem as ações de editar e apagar

#### Scenario: Tool nova no assistant
- **WHEN** "Weather" está selecionado e o usuário cria a tool `get_forecast` na sidebar
- **THEN** o front envia `POST /v1/assistants/{id}` com as tools de antes mais `get_forecast`, e `GET /tools` não muda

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

### Requirement: Erros do backend visíveis
Quando o backend responder com erro, o front SHALL mostrar a mensagem de `error.message` (por exemplo `No thread found with id '...'`) em vez de uma mensagem genérica, quando ela existir.

#### Scenario: Conversa apagada
- **WHEN** o usuário envia uma mensagem numa thread que não existe mais
- **THEN** o front mostra a mensagem 404 devolvida pelo backend

### Requirement: Imagem do front
O repositório SHALL ter uma imagem do front que constrói o app e o serve com o proxy de `/api`. A configuração vem por variáveis de ambiente (`BACKEND_URL`, `AGENT_API_KEY`, `FRONTEND_USER`, `FRONTEND_PASSWORD`). A imagem roda sem acesso à internet: estilos e fontes saem do próprio build.

#### Scenario: Container do front
- **WHEN** a imagem roda com `BACKEND_URL` e `AGENT_API_KEY` apontando para um backend no ar
- **THEN** a página abre e o ciclo de conversa funciona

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

### Requirement: Painel da esquerda recolhível
A sidebar SHALL poder ser recolhida por um botão no seu cabeçalho, deslizando para a esquerda, e reaberta por um botão no cabeçalho do chat, que só aparece com ela recolhida. O estado fica lembrado no navegador (só conveniência). Recolhida, a sidebar não recebe foco pelo teclado.

#### Scenario: Recolher e reabrir
- **WHEN** o usuário recolhe a sidebar, recarrega a página e aciona o botão de abrir
- **THEN** a página volta com a sidebar recolhida, o chat ocupa a largura toda e a sidebar reabre com o mesmo estado de antes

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
