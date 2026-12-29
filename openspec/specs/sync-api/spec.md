# sync-api Specification

## Purpose

Contrato HTTP síncrono consumido pelo front-web e pelos testes para criar e gerenciar conversas e conversar com o agente, protegido por API key (ver `api-auth`) e em JSON snake_case.

## Requirements

### Requirement: Criação de thread com id no formato do contrato
O sistema SHALL criar uma conversa vazia em `POST /threads` e devolver 200 com `{"conversation_id": "<id>"}`, em que `<id>` é `thread_` seguido de 24 caracteres alfanuméricos gerados de forma criptograficamente segura.

#### Scenario: Criar thread
- **WHEN** o cliente envia `POST /threads`
- **THEN** a resposta é 200 com `conversation_id` que casa com `^thread_[A-Za-z0-9]{24}$`

#### Scenario: Ids distintos
- **WHEN** o cliente cria duas threads seguidas
- **THEN** os dois `conversation_id` são diferentes

### Requirement: Listagem de threads
O sistema SHALL devolver em `GET /threads` 200 com a lista dos ids de todas as conversas existentes.

#### Scenario: Thread criada aparece na lista
- **WHEN** o cliente cria uma thread e chama `GET /threads`
- **THEN** a lista contém o `conversation_id` criado

### Requirement: Histórico de conversa existente
O sistema SHALL devolver em `GET /threads/{id}/history` 200 com as mensagens visíveis da conversa (do usuário e respostas de texto do assistente), em ordem de criação, cada uma com `role`, `content` e `images` (lista vazia quando a mensagem não tem imagem); tool calls e resultados de tool não aparecem. Cada item de `images` é o caminho `/media/{id}` da imagem guardada, ou o data URL quando a mensagem foi gravada antes do armazenamento de mídia, com a imagem embutida.

#### Scenario: Thread nova sem mensagens
- **WHEN** o cliente consulta o histórico de uma thread recém-criada
- **THEN** a resposta é 200 com lista vazia

#### Scenario: Conversa com system tool
- **WHEN** o usuário envia uma mensagem, o modelo usa `get_current_datetime` e depois responde em texto
- **THEN** o histórico tem exatamente duas mensagens: a do usuário e a resposta em texto

#### Scenario: Mensagem com imagem
- **WHEN** o usuário enviou "o que tem aqui?" com uma imagem PNG e o modelo respondeu
- **THEN** a mensagem do usuário no histórico tem `content` "o que tem aqui?" e `images` com um caminho `/media/med_...`
- **AND** `GET` desse caminho devolve a imagem PNG enviada
- **AND** a resposta do modelo tem `images` vazia

#### Scenario: Mensagem antiga com imagem embutida
- **WHEN** a thread tem uma mensagem gravada antes do armazenamento de mídia, com a imagem embutida
- **THEN** o `images` dessa mensagem traz o data URL `data:image/png;base64,...` da imagem, como antes

### Requirement: Conversa inexistente responde 404
O sistema SHALL responder 404 no formato de erro síncrono, com `code` `not_found`, a qualquer operação sobre uma conversa que não existe, sem criá-la implicitamente.

#### Scenario: Histórico de id desconhecido
- **WHEN** o cliente envia `GET /threads/thread_inexistente/history`
- **THEN** a resposta é 404 com `{"error":{"message":"...","code":"not_found"}}`

#### Scenario: Chat em conversa inexistente
- **WHEN** o cliente envia `POST /chat` com um `conversation_id` que não existe
- **THEN** a resposta é 404 com `code` `not_found`
- **AND** `GET /threads` não passa a conter esse id

#### Scenario: Resultado de tool em conversa inexistente
- **WHEN** o cliente envia `POST /tools/result` com um `conversation_id` que não existe
- **THEN** a resposta é 404 com `code` `not_found` e o modelo não é chamado

### Requirement: Remoção de thread
O sistema SHALL remover a conversa em `DELETE /threads/{id}` e responder 200 com `{"message":"Thread deleted"}`; para id desconhecido SHALL responder 404 com `code` `not_found`.

#### Scenario: Remover thread existente
- **WHEN** o cliente cria uma thread e envia `DELETE /threads/{id}`
- **THEN** a resposta é 200 com `{"message":"Thread deleted"}`
- **AND** `GET /threads/{id}/history` passa a responder 404

#### Scenario: Remover thread inexistente
- **WHEN** o cliente envia `DELETE /threads/thread_inexistente`
- **THEN** a resposta é 404 com `code` `not_found`

### Requirement: Chat responde com o modelo
O sistema SHALL responder a `POST /chat` com `{"conversation_id","prompt","images"?}` gravando a mensagem do usuário e executando o motor do agente com o modelo e o prompt de sistema globais e o catálogo de tools. `conversation_id` é obrigatório, e a mensagem precisa de `prompt` ou de pelo menos uma imagem em `images` (senão 400). Uma resposta em texto devolve 200 `{"type":"message","content":"<texto>","metadata":{"latency_ms","total_tokens","model"}}`.

#### Scenario: Resposta do modelo
- **WHEN** o cliente envia `POST /chat` numa conversa existente e o modelo responde "Olá!"
- **THEN** a resposta é 200 com `type` `message` e `content` "Olá!"
- **AND** `metadata` traz `latency_ms` maior ou igual a zero, `total_tokens` e o `model` que respondeu

#### Scenario: System tool usada
- **WHEN** o modelo pede `get_current_datetime` e depois responde em texto
- **THEN** a resposta é 200 com `type` `message` e o texto final do modelo

#### Scenario: Campo antigo
- **WHEN** o cliente envia `{"conversationId":"thread_x","prompt":"oi"}`
- **THEN** a resposta é 400 com `code` `invalid_request`

#### Scenario: Só imagem
- **WHEN** o cliente envia `{"conversation_id":"thread_x","images":["data:image/png;base64,..."]}`, sem `prompt`
- **THEN** a mensagem do usuário é gravada com a imagem e sem texto, e o modelo responde normalmente

#### Scenario: Sem prompt e sem imagem
- **WHEN** o cliente envia `{"conversation_id":"thread_x","images":[]}`
- **THEN** a resposta é 400 com `code` `invalid_request`

### Requirement: Limite de rodadas no chat
Quando a execução terminar pelo limite de rodadas, o `POST /chat` e o `POST /tools/result` SHALL responder 200 com `type` `message` e o aviso gravado no histórico como `content`. As rodadas contam desde a última mensagem do usuário, incluindo as retomadas por `/tools/result`.

#### Scenario: Limite atingido
- **WHEN** o motor termina incompleto por `max_tool_rounds`
- **THEN** a resposta é 200 com `type` `message` e o aviso de limite em `content`

### Requirement: Erros do modelo no chat
Quando a execução terminar com falha, o `POST /chat` e o `POST /tools/result` SHALL responder no formato de erro síncrono com 429 `rate_limit_exceeded`, 504 `timeout` ou 502 `server_error`, conforme o código da falha.

#### Scenario: Timeout
- **WHEN** a chamada ao modelo excede o tempo limite
- **THEN** a resposta é 504 com `code` `timeout`

### Requirement: Pedido de tool do cliente
Quando o modelo pedir uma tool dinâmica, o `POST /chat` SHALL responder 200 `{"type":"tool_call","tool":"<nome>","tool_input":<argumentos como objeto JSON>,"tool_call_id":"<id>"}`, deixando a tool call pendente na conversa.

#### Scenario: Tool do cliente
- **WHEN** o modelo pede `get_order_status` com argumentos `{"order_id":"A-1001"}`
- **THEN** a resposta é 200 com `type` `tool_call`, `tool` `get_order_status`, `tool_input` `{"order_id":"A-1001"}` e um `tool_call_id`

#### Scenario: Usuário segue sem devolver o resultado
- **WHEN** há uma tool call pendente e o cliente envia uma nova mensagem em `POST /chat`
- **THEN** a pendente é fechada com `Tool call not executed.` e a conversa continua normalmente

### Requirement: Resultado de tool do cliente
O sistema SHALL aceitar `POST /tools/result` com `{"conversation_id","tool_name","tool_output","tool_call_id"?}`, gravar `tool_output` como resultado da tool call pendente e retomar a conversa, respondendo no mesmo formato do `/chat`. `tool_output` vazio (`""`) é válido; ausente ou nulo responde 400.

#### Scenario: Ciclo completo
- **WHEN** o `/chat` devolveu `tool_call` de `get_order_status` e o cliente envia `POST /tools/result` com `tool_output` "shipped" e o modelo então responde "Seu pedido foi enviado."
- **THEN** a resposta é 200 com `type` `message` e `content` "Seu pedido foi enviado."
- **AND** o modelo recebeu o resultado "shipped" associado à tool call

#### Scenario: Saída vazia
- **WHEN** o cliente envia `tool_output` `""`
- **THEN** o resultado vazio é gravado e a conversa é retomada

#### Scenario: Saída ausente
- **WHEN** o cliente envia `POST /tools/result` sem `tool_output`
- **THEN** a resposta é 400 com `code` `invalid_request`

### Requirement: Escolha da tool call pendente
Sem `tool_call_id`, o resultado SHALL ser associado à tool call pendente mais antiga. Um `tool_call_id` que não esteja pendente, ou a ausência de tool calls pendentes, responde 409 `conflict`; um `tool_name` diferente do nome da tool call escolhida responde 400.

#### Scenario: Sem id
- **WHEN** há uma tool call pendente e o cliente envia o resultado sem `tool_call_id`
- **THEN** o resultado é associado a ela

#### Scenario: Id repetido
- **WHEN** o cliente envia de novo um resultado para um `tool_call_id` que já recebeu resultado
- **THEN** a resposta é 409 com `code` `conflict`

#### Scenario: Nome diferente
- **WHEN** a pendente é `get_order_status` e o cliente envia `tool_name` `get_weather`
- **THEN** a resposta é 400 com `code` `invalid_request`

### Requirement: Várias tools do cliente entregues uma por vez
Quando o modelo pedir N tools dinâmicas no mesmo turno, o sistema SHALL entregar uma `tool_call` por resposta, em ordem, e só chamar o modelo de novo depois que todas tiverem resultado.

#### Scenario: Duas tools no mesmo turno
- **WHEN** o modelo pede `get_weather` e `get_order_status` na mesma resposta
- **THEN** o `/chat` devolve `tool_call` de `get_weather`
- **AND** o resultado de `get_weather` em `/tools/result` devolve `tool_call` de `get_order_status` sem chamar o modelo
- **AND** o resultado de `get_order_status` chama o modelo uma vez, com os dois resultados

### Requirement: Prompt de sistema global
O sistema SHALL expor `GET /system-prompt` → `{"system_prompt":"<texto>"}` e aceitar `PUT /system-prompt` com `{"system_prompt":"<texto>"}`, que passa a valer para as próximas chamadas do `/chat` sem `assistant_id` até o próximo reinício. O valor inicial vem de `agent.chat.system-prompt`; texto vazio significa sem prompt de sistema; ausente, nulo ou acima de 20.000 caracteres responde 400.

#### Scenario: Trocar o prompt
- **WHEN** o cliente envia `PUT /system-prompt` com "Responda como um pirata." e depois `POST /chat` sem `assistant_id`
- **THEN** o modelo recebe "Responda como um pirata." como mensagem de sistema

#### Scenario: Mensagem com assistant
- **WHEN** o cliente envia `PUT /system-prompt` com "Responda como um pirata." e depois `POST /chat` com `assistant_id`
- **THEN** o modelo recebe as instructions do assistant, não o prompt global

### Requirement: Modelo global
O sistema SHALL expor `GET /model` → `{"model":"<valor>"}` e aceitar `PUT /model` com `{"model":"<valor>"}` nos formatos de modelo dos provedores, que passa a valer para as próximas chamadas do `/chat` sem `assistant_id` até o próximo reinício. O valor inicial é `agent.llm.default`; vazio volta ao padrão; provedor declarado sem chave responde 400 com a mensagem `Provider '<id>' is not configured.`

#### Scenario: Trocar o modelo
- **WHEN** o cliente envia `PUT /model` com `stub:outro` e depois `POST /chat` sem `assistant_id`
- **THEN** a chamada vai para o modelo `outro` do provedor `stub`

#### Scenario: Provedor inativo
- **WHEN** o cliente envia `PUT /model` com `anthropic:claude-sonnet-4-5` e o provedor `anthropic` está sem chave
- **THEN** a resposta é 400 e `GET /model` continua com o valor anterior

### Requirement: Chat bloqueado por run ativa
Enquanto a thread tiver uma run ativa do /v1, `POST /chat` e `POST /tools/result` nessa thread SHALL responder 400 com `code` `invalid_request` e a mensagem `Can't add messages to <thread_id> while a run <run_id> is active.`, sem gravar nada nem chamar o modelo. As runs do playground (`metadata.source` `playground`) não contam para essa regra nem para a de uma run ativa por thread do /v1.

#### Scenario: Chat durante uma run
- **WHEN** a thread tem uma run do /v1 em `requires_action` e o cliente envia `POST /chat` nela
- **THEN** a resposta é 400 e o modelo não é chamado

#### Scenario: Chat depois de uma run do playground pausada
- **WHEN** a thread tem uma run do playground em `requires_action` e o cliente envia `POST /chat` nela
- **THEN** a mensagem é aceita, a run pausada vai para `cancelled`, as tool calls pendentes recebem o resultado de não executada e uma run nova do playground começa

### Requirement: Lista de modelos
O sistema SHALL expor `GET /models` → lista de strings, sem duplicatas, nesta ordem:
1. o modelo padrão (`agent.llm.default`);
2. os aliases configurados;
3. os modelos declarados em `agent.llm.providers.<id>.models` de cada provedor ativo, no formato `<id>:<modelo>`.

Provedores sem chave não entram. Como as demais rotas, exige a API key.

#### Scenario: Padrão, alias e provedor
- **WHEN** o padrão é `openai:gpt-5.4-mini`, existe o alias `fast` e o provedor ativo `openai` declara `gpt-5.4-mini` e `gpt-5.4`
- **THEN** `GET /models` devolve `["openai:gpt-5.4-mini","fast","openai:gpt-5.4"]`

#### Scenario: Provedor inativo
- **WHEN** o provedor `anthropic` declara modelos mas está sem chave
- **THEN** nenhum modelo `anthropic:` aparece na lista

### Requirement: Mensagem com assistant
`POST /chat` SHALL aceitar `assistant_id` opcional: aquela mensagem usa modelo, instructions, tools, `temperature` e `top_p` do assistant (mais as system tools), lidos a cada chamada, como uma run do `/v1`, sem o prompt, o modelo e o catálogo globais. A thread não pertence a nenhum assistant, e o modelo recebe o histórico inteiro. Sem `assistant_id`, vale a configuração global. As respostas gravadas levam o `assistant_id` de quem respondeu.

#### Scenario: Prompt do assistant
- **WHEN** o cliente envia `POST /chat` com o `assistant_id` de um assistant com instructions "Você testa o sistema", e o prompt global é outro
- **THEN** o modelo recebe "Você testa o sistema" como mensagem de sistema, com o modelo do assistant

#### Scenario: Tools do assistant
- **WHEN** a mensagem usa um assistant com a tool `get_weather` e o modelo pede essa tool
- **THEN** a resposta é `tool_call` de `get_weather`, e tools do catálogo global que o assistant não tem não são oferecidas ao modelo

#### Scenario: Dois assistants na mesma thread
- **WHEN** a primeira mensagem de uma thread usa o assistant A e a segunda usa o B
- **THEN** a segunda chamada recebe as instructions de B e o histórico inteiro, e `GET /v1/threads/{id}/messages` mostra cada resposta com o `assistant_id` de quem respondeu

#### Scenario: Assistant editado
- **WHEN** as instructions do assistant mudam entre duas mensagens que o usam
- **THEN** a segunda chamada usa as instructions novas

#### Scenario: Assistant desconhecido
- **WHEN** o cliente envia `POST /chat` com `assistant_id` `asst_naoexiste`
- **THEN** a resposta é 404 com mensagem que cita o id, o modelo não é chamado e o histórico não muda

### Requirement: Resultado de tool pelo assistant do turno
`POST /tools/result` SHALL continuar com o assistant do turno que pediu a tool (ou com a configuração global, se o turno não tinha assistant), como uma run mantém o seu assistant até receber os resultados. Se esse assistant foi apagado nesse meio tempo, a resposta é 404 com mensagem que cita o id, sem chamar o modelo.

#### Scenario: Ciclo de tool do assistant
- **WHEN** uma mensagem com assistant termina em `tool_call` e o cliente envia o resultado
- **THEN** a chamada seguinte ao modelo usa as instructions e as tools desse assistant

#### Scenario: Assistant apagado no meio do ciclo
- **WHEN** o assistant do turno é apagado antes do `POST /tools/result`
- **THEN** a resposta é 404 e o modelo não é chamado

### Requirement: Resumo das threads
O sistema SHALL expor `GET /threads/summaries` → 200 com `[{conversation_id, created_at, assistant_id, title, message_count, last_activity_at}]`, da atividade mais recente para a mais antiga. Datas em segundos; `last_activity_at` é a última mensagem ou `created_at`. `assistant_id` é o do assistant que respondeu por último (por `/chat` ou por uma run do `/v1`), senão null. `title` é o texto da primeira mensagem do usuário (até 80 caracteres), `[image]` quando ela só tem imagem, ou null; `message_count` conta as mensagens visíveis.

#### Scenario: Thread do front
- **WHEN** o cliente cria uma thread e envia "qual o tempo em Campinas?" com um `assistant_id`
- **THEN** o resumo dessa thread tem esse `assistant_id`, `title` "qual o tempo em Campinas?" e `message_count` 2

#### Scenario: Thread do Node-RED
- **WHEN** uma thread criada por `POST /v1/threads` teve uma run do assistant `asst_X`
- **THEN** o resumo dela tem `assistant_id` `asst_X`

#### Scenario: Thread vazia
- **WHEN** a thread não tem mensagens
- **THEN** `title` é null, `message_count` é 0 e `last_activity_at` é igual a `created_at`

#### Scenario: Primeira mensagem só com imagem
- **WHEN** a primeira mensagem do usuário tem uma imagem e nenhum texto
- **THEN** o `title` do resumo é `[image]`

### Requirement: Resposta em streaming
`POST /chat` e `POST /tools/result` SHALL aceitar o campo opcional `stream` (booleano).
- Com `stream: true`, a resposta é 200 `text/event-stream`: eventos `delta` `{"content"}` com os pedaços do texto, em ordem, e no fim exatamente um evento `message`, `tool_call` ou `error`.
- O `message` e o `tool_call` trazem o mesmo objeto da resposta sem streaming.
- A concatenação dos `delta` é igual ao `content` do `message`.
- Sem o campo, ou com `false`, a resposta é a de hoje.

#### Scenario: Texto em pedaços
- **WHEN** o cliente envia `POST /chat` com `stream: true` e o modelo gera "Olá" e " mundo"
- **THEN** a resposta é `text/event-stream` com dois `delta` ("Olá", " mundo") seguidos de um `message` com `content` "Olá mundo"

#### Scenario: Tool do cliente
- **WHEN** o cliente envia `POST /chat` com `stream: true` e o modelo pede `get_order_status`
- **THEN** o stream termina com um evento `tool_call` igual à resposta sem streaming

#### Scenario: System tool no meio
- **WHEN** o modelo pede `calculate` e depois responde em texto, com `stream: true`
- **THEN** os `delta` da resposta final chegam no mesmo stream e o `message` é igual ao da resposta sem streaming

### Requirement: Erros no streaming
Com `stream: true`:
- os erros de validação, de thread inexistente, de run ativa, de modelo inválido e do modelo antes de qualquer texto SHALL responder com o mesmo status HTTP e JSON da resposta sem streaming, sem abrir o stream;
- uma falha do modelo depois de o stream começar SHALL gerar um evento `error` `{"code","message"}`, com o código do mapeamento do `/chat` (`timeout`, `rate_limit_exceeded`, `server_error`), e encerrar o stream.

#### Scenario: Thread inexistente
- **WHEN** o cliente envia `POST /chat` com `stream: true` para uma thread que não existe
- **THEN** a resposta é 404 JSON, sem `text/event-stream`

#### Scenario: Falha antes de qualquer texto
- **WHEN** o cliente envia `POST /chat` com `stream: true` e o modelo responde 429 antes de gerar texto
- **THEN** a resposta é 429 JSON com `code` `rate_limit_exceeded`, como sem streaming

#### Scenario: Falha no meio
- **WHEN** o modelo envia um pedaço e depois falha por timeout
- **THEN** o stream tem um `delta`, depois um `error` com `code` `timeout`, e termina

### Requirement: Gravação e desconexão no streaming
Com `stream: true`, a mensagem completa do assistente SHALL ser gravada, como na resposta sem streaming. Se o cliente desconecta antes do fim:
- a geração é cancelada;
- a thread é liberada para a próxima mensagem;
- o texto já recebido é gravado como resposta interrompida, com `incomplete_reason` `run_cancelled`.

#### Scenario: Cliente desconecta
- **WHEN** o cliente fecha a conexão depois do primeiro `delta`
- **THEN** a geração para, `GET /threads/{id}/history` termina com o texto recebido, marcado com `incomplete_reason` `run_cancelled`, e um novo `POST /chat` na thread é aceito

#### Scenario: Cliente desconecta sem texto
- **WHEN** o cliente fecha a conexão antes de o modelo gerar texto
- **THEN** o histórico termina na mensagem do usuário

### Requirement: Tempo até o primeiro pedaço
O `metadata` das respostas `message` SHALL trazer `ttft_ms`, com e sem streaming:
- com streaming, é o tempo do pedido até o primeiro `delta`;
- sem streaming, é igual a `latency_ms`.

#### Scenario: TTFT com streaming
- **WHEN** o cliente envia `POST /chat` com `stream: true` e o modelo demora para terminar
- **THEN** o `message` final tem `ttft_ms` menor que `latency_ms`

### Requirement: Validação de imagens da mensagem
Cada imagem de uma mensagem SHALL ser um data URL base64 de `image/png`, `image/jpeg`, `image/webp` ou `image/gif`, com até 5 MB depois de decodificada, e cada mensagem tem no máximo 4 imagens. Fora disso, a resposta é 400 `invalid_request` com o motivo, e nada é gravado. Vale para `POST /chat`, com ou sem streaming, e para as mensagens do `/v1`.

#### Scenario: Tipo não suportado
- **WHEN** o cliente envia uma imagem `data:image/bmp;base64,...`
- **THEN** a resposta é 400 com `code` `invalid_request`, a mensagem cita os tipos aceitos e o histórico não muda

#### Scenario: Imagem grande demais
- **WHEN** o cliente envia uma imagem PNG de 6 MB
- **THEN** a resposta é 400 com `code` `invalid_request` e a mensagem cita o limite de 5 MB

#### Scenario: Imagens demais
- **WHEN** o cliente envia 5 imagens na mesma mensagem
- **THEN** a resposta é 400 com `code` `invalid_request` e a mensagem cita o limite de 4

#### Scenario: Base64 inválido
- **WHEN** o cliente envia `data:image/png;base64,` seguido de texto que não é base64
- **THEN** a resposta é 400 com `code` `invalid_request`

#### Scenario: URL externa
- **WHEN** o cliente envia `https://exemplo.com/foto.png` como imagem
- **THEN** a resposta é 400 com `code` `invalid_request` e a mensagem diz que só data URLs são aceitos

### Requirement: Arquivos no histórico
Cada mensagem de `GET /threads/{id}/history` SHALL trazer `files`, vazio quando não há arquivos. Cada item tem o nome, o tipo (`audio` ou `document`), o caminho `/media/{id}` do original e o texto extraído. O `content` traz só o que o usuário escreveu.

#### Scenario: Mensagem com PDF
- **WHEN** o usuário enviou "qual é o total?" com o arquivo `nota.pdf`
- **THEN** o `content` é "qual é o total?" e `files` tem um item com o nome `nota.pdf`, o texto extraído e o caminho do PDF

#### Scenario: Mensagem antiga
- **WHEN** a mensagem foi gravada antes desta change
- **THEN** `files` vem vazio, e o resto da mensagem não muda

### Requirement: Contato no resumo das threads
Cada item de `GET /threads/summaries` SHALL ter `contact`: `{channel_id, id, name}` do contato de canal que usa a thread no momento, ou null.

#### Scenario: Thread de um contato
- **WHEN** a thread é a atual de um contato do Telegram
- **THEN** o resumo dela tem `contact` com o canal, o id e o nome dele

#### Scenario: Thread comum
- **WHEN** a thread foi criada pelo playground e nenhum contato a usa
- **THEN** `contact` é null

#### Scenario: Contato mudou de thread
- **WHEN** outra thread é escolhida para o contato
- **THEN** `contact` passa para o resumo da thread escolhida e fica null na anterior

### Requirement: Imagens na resposta do chat
A resposta `message` de `POST /chat` e de `POST /tools/result` SHALL trazer `images` com o caminho `/media/{id}` de cada imagem da resposta do assistente, na ordem, quando houver alguma; sem imagem, o campo não aparece. Com `stream: true`, o evento `message` traz o mesmo campo, e os eventos `delta` não mudam.

#### Scenario: Imagem gerada sem streaming
- **WHEN** o modelo gera uma imagem com `generate_image` e responde "Pronto."
- **THEN** a resposta é 200 com `type` `message`, `content` "Pronto." e `images` com um caminho `/media/med_...`
- **AND** `GET` desse caminho devolve a imagem

#### Scenario: Imagem gerada com streaming
- **WHEN** o mesmo pedido é feito com `stream: true`
- **THEN** o último evento é `message` com o mesmo `images`

#### Scenario: Resposta sem imagem
- **WHEN** o modelo responde só com texto
- **THEN** a resposta `message` não tem o campo `images`

#### Scenario: Histórico com a imagem gerada
- **WHEN** o cliente consulta `GET /threads/{id}/history` depois de uma resposta com imagem gerada
- **THEN** a resposta do assistente no histórico tem `images` com o mesmo caminho

### Requirement: Tokens e custo na resposta do chat
O `metadata` das respostas `message` do chat, com e sem streaming, SHALL trazer, além de `total_tokens`, os campos `prompt_tokens`, `completion_tokens` e `cost_usd`: a soma de todas as chamadas ao modelo daquele turno, inclusive as rodadas de system tools. `cost_usd` SHALL ser `null` quando alguma chamada do turno teve custo desconhecido.

#### Scenario: Resposta com system tool no meio
- **WHEN** o modelo pede `calculate` e depois responde em texto, com preço conhecido
- **THEN** o `metadata` traz os tokens das duas chamadas somados e `cost_usd` com o custo das duas

#### Scenario: Modelo sem preço
- **WHEN** o modelo que respondeu não tem preço conhecido
- **THEN** o `metadata` traz os tokens e `cost_usd` `null`

### Requirement: Parar a resposta da thread
`POST /threads/{id}/stop` SHALL parar a run do playground ativa na thread e responder 200 sem esperar o fim dela, com `{"run_id","stopped":true}`. Sem run do playground ativa, a resposta é 200 com `{"run_id":null,"stopped":false}` e nada muda. Thread inexistente responde 404.

#### Scenario: Parar durante a geração
- **WHEN** um `POST /chat` está gerando a resposta e o cliente envia `POST /threads/{id}/stop`
- **THEN** a resposta é 200 com `stopped` `true`, a run termina `cancelled` e um novo `POST /chat` na thread é aceito

#### Scenario: Resposta já terminada
- **WHEN** o cliente envia o pedido logo depois de a resposta terminar
- **THEN** a resposta é 200 com `stopped` `false` e a conversa não muda

#### Scenario: Esperando o resultado de uma tool
- **WHEN** a run do playground espera o resultado de uma tool do cliente e o cliente envia o pedido
- **THEN** a run termina `cancelled` e a tool call recebe um resultado de cancelamento

### Requirement: Resposta parada no chat
Quando a resposta de um `POST /chat` ou `POST /tools/result` for parada, ele SHALL terminar com 200 e uma resposta `message`, com o texto recebido até ali em `content` e `incomplete_reason` `run_cancelled`. Com `stream: true`, é o evento `message` final.

#### Scenario: Sem streaming
- **WHEN** o cliente envia `POST /chat` sem `stream` e a resposta é parada depois de parte do texto
- **THEN** o `POST /chat` responde 200 com esse texto e `incomplete_reason` `run_cancelled`

#### Scenario: Com streaming
- **WHEN** a resposta é parada depois de dois `delta`
- **THEN** o stream termina com um `message` cujo `content` é o texto dos dois, com `incomplete_reason` `run_cancelled`

### Requirement: Motivo de uma resposta incompleta
As respostas `message` do chat e os itens de `GET /threads/{id}/history` SHALL trazer `incomplete_reason`: `run_cancelled` na resposta interrompida, `max_completion_tokens` na cortada pelo limite e `null` nas demais.

#### Scenario: Resposta cortada
- **WHEN** o modelo para no limite de tokens
- **THEN** a resposta é 200 com o texto recebido e `incomplete_reason` `max_completion_tokens`, e o histórico traz o mesmo motivo

#### Scenario: Conversa antiga
- **WHEN** o cliente lê o histórico de uma conversa gravada antes desta mudança
- **THEN** todas as mensagens têm `incomplete_reason` `null`

### Requirement: Chamadas paralelas no chat
`POST /chat` e `POST /tools/result` SHALL chamar o modelo com o `parallel_tool_calls` do assistant da mensagem (ou do turno que pediu a tool); sem assistant, com chamadas paralelas ligadas. Várias tools do cliente na mesma resposta continuam saindo uma por resposta, como em **Várias tools do cliente entregues uma por vez**.

#### Scenario: Assistant com chamadas paralelas desligadas
- **WHEN** o assistant tem `parallel_tool_calls` `false` e o cliente envia `POST /chat` com ele
- **THEN** o modelo é chamado com uma tool por vez

### Requirement: Run do playground
Cada `POST /chat` aceito SHALL gravar uma run na thread com `metadata` `{"source":"playground"}`, o `assistant_id` da mensagem (ou null) e o modelo. Ela começa `in_progress` e termina nos estados de uma run do /v1: `completed`, `incomplete` (`max_tool_rounds`), `failed` com `last_error`, `cancelled` (o cliente do streaming desconectou) ou `requires_action` (tool do cliente). As respostas do `POST /chat` não mudam.

#### Scenario: Falha do modelo
- **WHEN** o modelo responde com erro a um `POST /chat`
- **THEN** a resposta é o erro de hoje e a run fica `failed` com `last_error`

### Requirement: Passos da run do playground
O `usage` da run do playground SHALL somar as chamadas ao modelo da run, e as mensagens e os eventos de auditoria da execução SHALL levar o id da run, de modo que `GET /v1/threads/{t}/runs/{r}/steps` mostre as tools chamadas, com argumentos, resultado, tipo e duração, como numa run do /v1.

#### Scenario: Mensagem com tool de fluxo
- **WHEN** o cliente envia `POST /chat` com `assistant_id` de um assistant com o fluxo publicado `consultar_pedido` e o modelo o chama
- **THEN** a resposta é a de hoje, a thread tem uma run `completed` com `metadata.source` `playground`, e os passos dela mostram a chamada de `consultar_pedido` com argumentos, resultado e tipo `flow`

### Requirement: Continuação da run do playground
`POST /tools/result` SHALL gravar o resultado na run do playground em `requires_action` da thread; quando a última tool call pendente recebe o resultado, a mesma run volta a `in_progress`, continua a execução e termina como em **Run do playground**, somando o uso. Enquanto faltam resultados, a run continua `requires_action`. A run do playground não expira: só uma mensagem nova, ou uma mensagem ou run do /v1 na thread, a encerram antes do resultado, como `cancelled`.

#### Scenario: Tool do cliente
- **WHEN** o modelo pede a tool do cliente `buscar_cep` num `POST /chat` e o cliente envia o resultado pelo `POST /tools/result`
- **THEN** a run passa por `requires_action`, depois termina `completed`, e os passos mostram `buscar_cep` com tipo `client` e o resultado enviado

### Requirement: Lista do playground
O sistema SHALL expor `GET /playground/messages?assistant_id=&limit=&before=`, com a API key, devolvendo `{"data":[...],"has_more"}` com as runs do playground, mais recentes primeiro. `limit` tem padrão 50 e máximo 100; `before` é o id da última run da página anterior, e um `before` desconhecido responde 400. `assistant_id` filtra pelo assistant; `assistant_id=none` lista os envios sem assistant.

#### Scenario: Página seguinte
- **WHEN** há 60 envios e o cliente lê a lista sem `limit` e depois com `before` igual ao último `run_id` recebido
- **THEN** a primeira página tem 50 itens e `has_more` true, e a segunda tem os 10 restantes e `has_more` false

### Requirement: Itens da lista do playground
Cada item de `GET /playground/messages` SHALL trazer os campos da run (`run_id`, `thread_id`, `assistant_id`, `status`, `model`, `created_at`, `completed_at`, `usage`, `last_error`, `incomplete_reason`); `input`, com o texto que começou a run (até 2000 caracteres, com `input_truncated`) e as contagens de imagens e arquivos; `tools` `{"count","failed","names"}`; e `answer`, o começo da resposta (até 300 caracteres) ou null.

#### Scenario: Tool com erro na lista
- **WHEN** um envio chamou `consultar_pedido`, cujo fluxo terminou em erro
- **THEN** o item tem `tools` `{"count":1,"failed":1,"names":["consultar_pedido"]}`; uma tool de sistema com erro ou uma tool não executada também conta como falha

#### Scenario: Envios de um assistant
- **WHEN** houve três envios no playground, dois com o assistant `asst_a` e um com `asst_b`, e o cliente lê `GET /playground/messages?assistant_id=asst_a`
- **THEN** a lista tem os dois envios de `asst_a`, o mais recente primeiro, cada um com o input, o status e o resumo das tools

### Requirement: Lista do playground sem as chamadas de programas
`GET /playground/messages` SHALL listar só as runs de origem `playground` (capability `api-runs`): um `POST /chat` feito com outra chave aceita é de origem `api` e fica fora dessa lista. As runs antigas sem origem, com `metadata.source` `playground`, continuam na lista.

#### Scenario: Envio do playground e chamada de um programa
- **WHEN** houve um envio no playground e um `POST /chat` de um programa com uma chave de `AGENT_API_KEYS`
- **THEN** `GET /playground/messages` lista só o envio do playground, e as duas runs têm `metadata.source` `playground`

### Requirement: Run do /chat reconhecida pela entrada
As regras que tratam à parte as runs do `POST /chat` (não bloqueiam a thread, não contam como run ativa do /v1, são paradas pelo chat) SHALL valer para as runs criadas pelo `POST /chat`, e não para uma run do /v1 que traga `metadata.source` `playground` no pedido.

#### Scenario: Run do /v1 com o metadata do playground
- **WHEN** um programa cria uma run pelo `/v1` com `metadata` `{"source":"playground"}` e ela fica em `requires_action`
- **THEN** um `POST /chat` na thread responde 400, como numa run ativa do /v1
