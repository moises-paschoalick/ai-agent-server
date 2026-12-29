# v1-runs Specification

## Purpose

Execução assíncrona de um assistant sobre uma thread, compatível com a OpenAI Assistants API: o cliente cria a run, acompanha o status por polling, executa as tools que o modelo pedir e lê a resposta nas mensagens da thread.

## Requirements

### Requirement: Criação de run
O sistema SHALL criar uma run em `POST /v1/threads/{id}/runs` com `assistant_id` obrigatório e os opcionais `model`, `instructions`, `additional_instructions`, `additional_messages`, `tools`, `tool_choice`, `parallel_tool_calls`, `temperature`, `top_p` e `metadata`, responder 200 com o objeto da run em `queued` (id `run_` + 24) e executá-la em segundo plano. Assistant ou thread inexistente → 404; `stream: true` → 400 `Streaming is not supported.`

#### Scenario: Run criada
- **WHEN** o cliente cria uma run com um `assistant_id` existente
- **THEN** a resposta é 200 com `id` casando `^run_[A-Za-z0-9]{24}$`, `object` `thread.run`, `status` `queued`, `thread_id` e `assistant_id`

#### Scenario: Streaming
- **WHEN** o cliente cria uma run com `stream: true`
- **THEN** a resposta é 400 com a mensagem `Streaming is not supported.`

#### Scenario: Assistant inexistente
- **WHEN** o cliente cria uma run com `assistant_id` `asst_nao_existe`
- **THEN** a resposta é 404

### Requirement: Configuração efetiva da run
A run SHALL usar `model`, `instructions`, `tools`, `temperature` e `top_p` da run ou, na falta, do assistant; `additional_instructions` vêm depois das instruções, separadas por uma linha em branco. Junto das tools entram as system tools habilitadas pelo modo (todas em `all`, só as declaradas em `declared`), nunca o catálogo global, e uma declaração de system tool não vira tool do cliente. `additional_messages` são gravadas na thread antes da execução.

#### Scenario: Instruções adicionais
- **WHEN** o assistant tem as instruções "Ajude com pedidos." e a run envia `additional_instructions` "Responda em uma frase."
- **THEN** o modelo recebe "Ajude com pedidos.\n\nResponda em uma frase." como mensagem de sistema

#### Scenario: Tools do assistant
- **WHEN** o assistant tem só a tool `get_order_status` e o catálogo global tem outras
- **THEN** o modelo recebe `get_order_status` e, no modo `all`, as system tools, e nenhuma tool do catálogo global

#### Scenario: System tool declarada
- **WHEN** o modo é `declared`, o assistant declara `calculate` e o modelo pede `calculate` com `2+2`
- **THEN** a run não passa por `requires_action`, o resultado `4` é gravado e a run segue até `completed`

### Requirement: Objeto da run
A run SHALL ser representada como o objeto `thread.run` da OpenAI, com os campos `id`, `object`, `created_at`, `thread_id`, `assistant_id`, `status`, `required_action`, `last_error`, `expires_at`, `started_at`, `cancelled_at`, `failed_at`, `completed_at`, `incomplete_details`, `model`, `instructions`, `tools`, `metadata`, `usage`, `temperature`, `top_p`, `tool_choice` e `parallel_tool_calls`, com `null` nos que não se aplicam.

#### Scenario: Run completa
- **WHEN** a run termina com uma resposta em texto
- **THEN** o objeto tem `status` `completed`, `completed_at` preenchido e `required_action` `null`

### Requirement: Uso de tokens da run
O campo `usage` SHALL trazer `prompt_tokens`, `completion_tokens` e `total_tokens` somados em todas as chamadas ao modelo da run, inclusive as retomadas após `submit_tool_outputs`, e ser `null` enquanto a run não chega a um estado terminal.

#### Scenario: Run com tool do cliente
- **WHEN** a run faz uma chamada de 10 tokens, para em `requires_action` e, após o resultado, faz outra de 20 tokens e completa
- **THEN** `usage.total_tokens` é 30
- **AND** enquanto estava em `requires_action`, `usage` era `null`

### Requirement: Máquina de estados
A run SHALL seguir os estados `queued`, `in_progress`, `requires_action`, `cancelling` (ativos) e `completed`, `failed`, `cancelled`, `incomplete`, `expired` (terminais): ao executar vai a `in_progress`; texto do modelo → `completed`; tool do cliente → `requires_action`; limite de rodadas → `incomplete` com `incomplete_details.reason` `max_tool_rounds`; falha do modelo → `failed` com `last_error`; uma run terminal nunca muda de estado.

#### Scenario: Resposta direta
- **WHEN** o modelo responde em texto
- **THEN** a run chega a `completed` e `GET /v1/threads/{id}/messages?limit=1` devolve a resposta com `run_id` e `assistant_id` da run

#### Scenario: Limite de rodadas
- **WHEN** o modelo pede system tools além do limite
- **THEN** a run chega a `incomplete` com `incomplete_details.reason` `max_tool_rounds`

#### Scenario: Falha do modelo
- **WHEN** a chamada ao modelo falha por limite de requisições
- **THEN** a run chega a `failed` com `last_error.code` `rate_limit_exceeded` e `GET` da run continua respondendo 200

### Requirement: Tool do cliente na run
Quando o modelo pedir tools dinâmicas, a run SHALL ir para `requires_action` com `required_action` `{"type":"submit_tool_outputs","submit_tool_outputs":{"tool_calls":[{"id","type":"function","function":{"name","arguments"}}]}}`, listando todas as tool calls pendentes do turno, com `arguments` sempre como string JSON.

#### Scenario: Pedido de tool
- **WHEN** o modelo pede `get_order_status` com `{"order_id":"A-1001"}`
- **THEN** a run fica em `requires_action` e `required_action.submit_tool_outputs.tool_calls[0]` tem `function.name` `get_order_status` e `function.arguments` `"{\"order_id\":\"A-1001\"}"`

#### Scenario: Duas tools no turno
- **WHEN** o modelo pede duas tools do cliente na mesma resposta
- **THEN** `tool_calls` lista as duas

### Requirement: Envio de resultados de tools
`POST /v1/threads/{id}/runs/{run_id}/submit_tool_outputs` com `{"tool_outputs":[{"tool_call_id","output"}]}` SHALL gravar os resultados, limpar `required_action`, voltar a run para `queued` e retomar a execução, respondendo 200 com a run. Só é aceito em `requires_action` (senão 400 `Runs in status "<status>" do not accept tool outputs.`); o conjunto de ids deve ser exatamente o das pendentes (senão 400 `Expected tool outputs for call ids [..], got [..].`); `output` nulo → 400; `""` é válido.

#### Scenario: Ciclo completo
- **WHEN** a run está em `requires_action` com `get_order_status`, o cliente envia o resultado "shipped" e o modelo então responde em texto
- **THEN** a run chega a `completed` e a última mensagem da thread é a resposta

#### Scenario: Id errado
- **WHEN** o cliente envia um `tool_call_id` que não está pendente
- **THEN** a resposta é 400 e a run continua em `requires_action`

#### Scenario: Run que não espera resultados
- **WHEN** o cliente envia resultados para uma run `completed`
- **THEN** a resposta é 400 com a mensagem `Runs in status "completed" do not accept tool outputs.`

### Requirement: Cancelamento
`POST /v1/threads/{id}/runs/{run_id}/cancel` SHALL levar uma run `queued` ou `requires_action` direto a `cancelled` (com `cancelled_at`), e uma run `in_progress` a `cancelling` e depois a `cancelled`, interrompendo a geração do modelo; o texto recebido antes do pedido é gravado como mensagem incompleta, e o que chegar depois é descartado; tool calls pendentes recebem o resultado `Tool call cancelled.`. Run terminal → 400 `Cannot cancel run with status '<status>'.`

#### Scenario: Cancelar em requires_action
- **WHEN** o cliente cancela uma run em `requires_action`
- **THEN** a resposta é 200 com `status` `cancelled` e a tool call pendente recebe `Tool call cancelled.`

#### Scenario: Cancelar run terminal
- **WHEN** o cliente cancela uma run `completed`
- **THEN** a resposta é 400 com a mensagem `Cannot cancel run with status 'completed'.`

#### Scenario: Cancelar durante a geração
- **WHEN** o cliente cancela uma run `in_progress` enquanto o modelo gera uma resposta longa
- **THEN** a resposta é 200 com `status` `cancelling`, e a run chega a `cancelled` em até 2 segundos, sem esperar o fim da geração

#### Scenario: Cancelar uma run do playground
- **WHEN** o cliente cancela uma run do playground enquanto o modelo gera a resposta
- **THEN** a resposta é 200 sem esperar a geração, e a run chega a `cancelled`

### Requirement: Expiração
Uma run em `requires_action` por mais de `agent.runs.expires-after` (padrão 10 minutos) SHALL ir para `expired`, e suas tool calls pendentes recebem o resultado `Tool call expired.`; `expires_at` informa quando isso acontecerá.

#### Scenario: Cliente não devolve o resultado
- **WHEN** uma run fica em `requires_action` além do prazo
- **THEN** ela passa a `expired` e `submit_tool_outputs` responde 400

### Requirement: Uma run ativa por thread
O sistema SHALL permitir no máximo uma run ativa (`queued`, `in_progress`, `requires_action`, `cancelling`) por thread: criar outra responde 400 `Thread <thread_id> already has an active run <run_id>.`

#### Scenario: Segunda run
- **WHEN** a thread tem uma run em `requires_action` e o cliente cria outra
- **THEN** a resposta é 400 com a mensagem citando a run ativa

### Requirement: Consulta e listagem de runs
`GET /v1/threads/{id}/runs/{run_id}` SHALL devolver a run ou 404 `No run found with id '<run_id>'.`; `GET /v1/threads/{id}/runs` devolve as runs da thread no formato de lista do /v1, da mais nova para a mais antiga por padrão.

#### Scenario: Listagem
- **WHEN** a thread teve duas runs e o cliente lista as runs
- **THEN** `data[0]` é a mais recente, `first_id` é o id dela e `data[0].thread_id` é a thread

### Requirement: Thread e run numa chamada
`POST /v1/threads/runs` com `{"assistant_id","thread":{"messages","metadata"}, ...}` SHALL criar a thread com as mensagens e iniciar a run, respondendo com o objeto da run.

#### Scenario: Thread nova com run
- **WHEN** o cliente envia `POST /v1/threads/runs` com uma mensagem de usuário
- **THEN** a resposta é 200 com uma run `queued` cujo `thread_id` contém essa mensagem

### Requirement: Campos sem efeito na run
Além dos campos do objeto da run, a run SHALL trazer `max_prompt_tokens` e `max_completion_tokens` (`null`), `truncation_strategy` (`{"type":"auto","last_messages":null}`) e `response_format` (`"auto"`), como no objeto `thread.run` da OpenAI. Nesta versão esses campos não têm efeito e os valores enviados pelo cliente são ignorados.

#### Scenario: Campos sem efeito
- **WHEN** o cliente cria uma run
- **THEN** a resposta tem `max_prompt_tokens` e `max_completion_tokens` `null`, `truncation_strategy` `{"type":"auto","last_messages":null}` e `response_format` `"auto"`

### Requirement: Run cortada pelo limite de tokens
Quando a resposta do modelo parar no limite de tokens, a run SHALL terminar em `incomplete` com `incomplete_details.reason` `max_completion_tokens`, e o texto recebido fica na thread com o `run_id` da run.

#### Scenario: Limite de tokens
- **WHEN** o modelo para por atingir o limite de tokens da resposta
- **THEN** a run chega a `incomplete` com `incomplete_details.reason` `max_completion_tokens`, e a mensagem com o texto recebido tem o `run_id` da run

### Requirement: Chamadas paralelas de tools da run
O `parallel_tool_calls` da run SHALL valer, nesta ordem: o enviado na criação da run, o do assistant, ou `true`. A run SHALL ser executada com esse valor: `true` deixa o modelo pedir várias tools na mesma resposta; `false` pede uma tool por vez. O objeto da run devolve o valor usado.

#### Scenario: Padrão do assistant
- **WHEN** o assistant tem `parallel_tool_calls` `false` e o cliente cria uma run sem o campo
- **THEN** a run traz `parallel_tool_calls` `false` e o modelo é chamado com uma tool por vez

#### Scenario: A run manda
- **WHEN** o assistant tem `parallel_tool_calls` `false` e a run é criada com `parallel_tool_calls` `true`
- **THEN** a run traz `true` e o modelo pode pedir várias tools na mesma resposta

### Requirement: Passos da run
`GET /v1/threads/{thread_id}/runs/{run_id}/steps` SHALL devolver uma lista (`object: "list"`) de passos `thread.run.step`, montados das mensagens que a run gravou na thread: um passo `tool_calls` por rodada em que o modelo pediu tools (cada tool com `id`, `type: "function"` e `function` com `name`, `arguments` e `output`) e um passo `message_creation` para a resposta. `order` aceita `asc` e `desc` (padrão `desc`). Run ou thread inexistente: 404.

#### Scenario: Run que chamou uma tool
- **WHEN** a run chamou `buscar_pedido` com `{"id":"A1"}`, recebeu o resultado e respondeu
- **THEN** com `order=asc` vêm um passo `tool_calls` com `buscar_pedido`, os argumentos e o resultado, e depois um passo `message_creation`

#### Scenario: Tool do cliente aguardando
- **WHEN** a run está em `requires_action` esperando o resultado de uma tool do cliente
- **THEN** o passo `tool_calls` vem com `status: "in_progress"` e a tool sem `output`

#### Scenario: Run inexistente
- **WHEN** o cliente pede os passos de uma run que não existe na thread
- **THEN** a resposta é 404

### Requirement: Detalhes do servidor nos passos
Além do formato da OpenAI, cada passo SHALL trazer `model`, `usage` (tokens) e `latency_ms` da chamada ao modelo que o produziu, quando a auditoria tem esse dado, e cada tool SHALL trazer `kind` (`flow`, `client`, `system`, `internal` ou `unknown`) e `duration_ms`. Uma tool que é um fluxo SHALL trazer `flow_execution` com `flow_id`, `id`, `status` e `duration_ms`. Um `output` com mais de 16 000 caracteres SHALL vir cortado, com `output_truncated: true`.

#### Scenario: Tool que é um fluxo
- **WHEN** a run chamou o fluxo publicado `buscar_pedido`
- **THEN** a tool vem com `kind: "flow"`, a duração e `flow_execution` com o id da execução, que `GET /flows/{flow_id}/executions/{id}` abre com os passos dos nós

#### Scenario: Resultado longo
- **WHEN** uma tool devolveu 50 000 caracteres
- **THEN** `output` vem com 16 000 caracteres e `output_truncated: true`

### Requirement: MCP nas tools da run
Sem `tools` no corpo, a run SHALL usar os itens `mcp` do assistant. Com `tools`, só SHALL valer os itens `mcp` enviados, e cada um precisa ter o `server_label` e o `server_id` de um item do assistant e um subconjunto das `allowed_tools` dele; senão, a resposta é 400.

#### Scenario: Reduzir
- **WHEN** o assistant permite `search` e `fetch`, e a run envia o item com só `search`
- **THEN** o modelo recebe só `search`

#### Scenario: MCP fora do assistant
- **WHEN** a run pede um servidor ou uma tool que o assistant não tem
- **THEN** a resposta é 400, e nenhuma run é criada

### Requirement: Tool MCP nos passos da run
Uma tool MCP SHALL aparecer nos passos como as outras tools do servidor, com `kind` `mcp`, `duration_ms`, os argumentos, o resultado e `mcp` com `server_id`, `server_label` e, na falha, `error_code`.

#### Scenario: Passo com falha
- **WHEN** a chamada passa do tempo limite
- **THEN** o passo traz `kind` `mcp` e `error_code` `mcp_timeout`, sem a credencial
