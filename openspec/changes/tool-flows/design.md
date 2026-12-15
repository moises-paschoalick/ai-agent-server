# Design

## Context

A motivação está em proposal.md, na seção Why. Os requisitos estão nas specs desta change. O estado atual relevante:

- **Motor (`engine.AgentRunner`):**
  - Monta a lista de tools com as do cliente (`RunConfig.tools`), mais as system tools e as internas permitidas por `RunConfig.systemTools` e `RunConfig.internalTools`. Um modelo que recusa tools não recebe as do servidor.
  - No loop, cada tool call cai em um de quatro ramos: system (executa e grava), internal (executa, grava a mídia e o resultado), dynamic (vai para `pending`) ou unknown (grava "Unknown tool").
  - Com `pending` vazio, conta a rodada e chama o modelo de novo. A auditoria registra `tool_call` com o tipo e a duração.
  - O cancelamento é lido em `RunContext.cancelRequested()` antes de cada chamada ao modelo.
- **Seleção por assistant (`assistants.AssistantToolPolicy`):**
  - Uma function declarada com o nome de uma system tool ou de uma interna é uma declaração, não uma tool do cliente.
  - Ele devolve `ExecutionTools(clientTools, systemTools, internalTools)`, que o `ChatService` e o `RunWorker` copiam para o `RunConfig`.
- **Catálogo (`tools.ToolService`):** junta as tools dinâmicas, de sistema e internas com `ToolKind`. Os nomes de system tools e internas são reservados na criação.
- **Segredos:** `SecretCipher.encrypt(ownerId, secret)` e `decrypt(ownerId, encrypted)` usam AES-GCM com o id do dono como dado associado. `SecretMasker.register(valor)` e `mask(texto)` trocam valores conhecidos por `***` nos logs.
- **Armazenamento:**
  - `StoreConfiguration` escolhe as implementações `Memory` ou `Postgres`.
  - Com `memory`, os arquivos de `data/` são gravados com `AtomicJsonFile`.
  - As tabelas seguem o padrão `id`, `seq`, `created_at` e `body json`. A última migração é `V5`.
  - `FileImporter` importa `data/` para tabelas vazias na subida com `postgres`.
  - `MediaConversationStore` apaga a mídia junto com a thread.
- **HTTP de saída:** o cliente do Telegram e o `GenerateImageTool` usam o `java.net.http.HttpClient`, com destinos fixos ou vindos do provedor. Nenhum destino vem do usuário.
- **Retenção:** `ChannelRetentionJob` roda com `@Scheduled(cron)` e apaga o que passou do prazo.
- **Front:**
  - O diagrama do canal é o `ChannelFlow.tsx`, com `@xyflow/react` 13 e os três nós fixos montados por `services/flow.ts` (`toFlow`). Ele já tem o canvas travado, as cores por estado (`toneOf`) e a abertura da configuração da etapa pelo `onConfigure`.
  - A configuração da etapa é o `ChannelEditor`, com `shows('run')` para a etapa da run.
  - O assistant é alterado por `api.updateAssistant` (`POST /v1/assistants/{id}`), com as tools como `{type: "function", function: {...}}`.
  - O `JsonEditor.tsx` já edita JSON com validação.
  - A interface é toda em inglês (spec "Interface em inglês").
- **Postgres:** o projeto usa HikariCP e `JdbcClient` para o próprio banco. O driver está como `runtimeOnly`. O `DatabaseUrl` já interpreta o `DATABASE_URL` em host, porta e banco.

## Goals / Non-Goals

**Goals:**
- Um motor de fluxos em que um tipo novo de nó (Function, Postgres nas próximas changes) entra sem mexer no motor nem no `AgentRunner`.
- O `AgentRunner` ganha um ramo de tool do servidor, igual ao das internas, sem mudar o comportamento das outras.
- A checagem de SSRF valida o mesmo endereço em que a conexão é aberta.
- O detalhe da execução é útil para depurar, mas não vaza segredos.
- O editor reaproveita o mesmo React Flow e as mesmas cores do diagrama do canal, para o fluxo parecer a continuação do nó da run.

**Non-Goals:**
- Executar nós em paralelo. Um fluxo roda numa única thread, um nó por vez.
- Retomar um fluxo depois de um restart.
- Mostrar o progresso do fluxo no streaming do `/chat`. O streaming fica parado até a tool terminar, como nas internas.
- Executar fluxos em mais de uma réplica.

## Decisions

### D1. Pacote `flows`, com o grafo guardado como JSON

- **Modelo:**
  - `FlowGraph(trigger, nodes, edges)`.
  - `Flow(id, name, draft: FlowGraph, versions: Map<Integer, FlowVersion>, publishedVersion, lastTestArguments, createdAt, updatedAt)`.
  - `FlowVersion(version, graph, publishedAt)`.
  - Uma versão nunca muda depois de criada.
  - Republicar o mesmo rascunho cria uma versão nova. Voltar para uma versão antiga, numa change futura, é copiar o grafo dela para o rascunho e publicar.
- **Nó:** `Node(id, type, config: JsonNode, errorPort: boolean, position: {x, y})`. A posição é só do editor; o motor a ignora. `Edge(source, sourcePort, target)`, em que `sourcePort` `"error"` é a porta de erro. O gatilho é o nó de id fixo `trigger`.
- **API:** segue o padrão das outras rotas, com JSON em snake_case, erros pelo `ApiException` e ids com o prefixo `flow_` gerados por `Ids.newId`.
- **Alternativa descartada:** tabelas normalizadas de nós e fios. O grafo é sempre lido e gravado inteiro, e a validação acontece no servidor. Uma coluna `json`, como nas outras tabelas, basta.

### D2. Contrato de nó e registro por tipo

`FlowNodeType`, uma implementação por tipo, registradas como beans:
- `type()`;
- `validate(config) → List<String>` para os erros de configuração;
- `outputs(config)` com o número de saídas (o Switch tem uma por regra);
- `run(Msg msg, NodeContext ctx) → NodeResult`.

`NodeResult` é uma lista de `(porta, msg)` ou uma falha `(mensagem)`. O `NodeContext` traz o prazo, o sinal de cancelamento, o avaliador de expressões, o cliente HTTP e as conexões.

A validação do grafo (spec "Validação do grafo") chama o `validate` de cada tipo e confere ids, fios e portas. A checagem de publicação acrescenta o Tool output alcançável e o nome livre no catálogo.

**Por quê:** a feature 023 prevê Function e Postgres nas próximas changes. Com o registro, cada um é uma classe nova com testes próprios.

### D3. Executor em fila, numa thread só

`FlowExecutor.execute(flow, version, arguments, scope) → FlowResult(resultJson, status, steps)`:
1. Valida os argumentos com o `SchemaValidator` que o catálogo já usa. Uma falha vira resultado de erro, sem executar nenhum nó.
2. Põe `(trigger, msg)` numa fila FIFO.
3. A cada passo, confere o cancelamento, o prazo total, o limite de passos e o tamanho do `msg` serializado. Depois executa o nó e grava o passo.
4. Para cada saída ligada, põe uma cópia profunda do `msg` na fila.
5. O primeiro Tool output alcançado encerra a execução e descarta o resto da fila.
6. Fila vazia sem Tool output resulta em "The flow ended without a result."

- **Concorrência:** um `Semaphore` justo com `agent.flows.max-concurrent` permissões. A espera conta no prazo total. Passar do prazo esperando vira erro de limite.
- **Alternativa descartada:** executar os ramos em paralelo, como o Node-RED faz de forma assíncrona. Fica difícil de depurar e de limitar, e os fluxos desta fase são curtos.

### D4. Ligação com o motor: `FlowToolSelection` e um ramo no `AgentRunner`

- **`RunConfig`:** ganha `FlowToolSelection` (padrão `none`), igual ao `InternalToolSelection`.
- **`AssistantToolPolicy.resolve`:**
  - Com fluxos ligados, uma function declarada cujo nome é de um fluxo publicado sai das tools do cliente e entra em `FlowToolSelection.only(nomes)`.
  - O `ChatService` sem assistant mantém `none`.
- **`FlowToolExecutor`** (bean):
  - `definitions(selection)` devolve os `ToolDefinition` dos gatilhos publicados.
  - `isFlow(name)`.
  - `execute(name, argumentsJson, scope)`.
  - Ele lê a versão publicada no momento da chamada: uma publicação no meio de uma run vale a partir da próxima chamada.
- **`AgentRunner`:**
  - Acrescenta as definições à lista de tools, como faz com as internas.
  - No loop, um ramo novo antes do ramo dynamic: `flowTools.isFlow(name) && config.flowTools().allows(name)`. Ele executa, grava o resultado com `StoredMessage.toolResult` e audita `tool_call` com o tipo `flow` e a duração.
  - As chamadas de fluxo do turno rodam em sequência, na ordem pedida pelo modelo.
- **Cancelamento:** o `scope` leva `ctx.cancelRequested()` ao `NodeContext`. O executor confere antes de cada nó. Depois do fluxo, o loop do `AgentRunner` já confere o cancelamento antes de chamar o modelo.
- **Uma vez por tool call:** antes de executar, o `FlowToolExecutor` consulta o `FlowExecutionStore` pelo `tool_call_id` da run. Se já houver uma execução, grava o mesmo resultado sem executar de novo. Um restart não repete nada, porque o `RunRecovery` já leva as runs em andamento a `failed`.
- **Alternativa descartada:** tratar o fluxo como uma ferramenta interna (`InternalTool`). As internas são beans fixos, cujos nomes ficam reservados mesmo desligados. As de fluxo são dados que mudam em tempo de execução e têm seleção própria.

### D5. Expressões só de caminho, com parser próprio

- `{{msg.a.b[0].c}}` e `{{env.NOME}}`, interpretadas por um parser pequeno de caminhos sobre `JsonNode`.
- Quando o campo é só a expressão, o valor mantém o tipo. Misturada com texto, vira texto (spec "Expressões").
- `env` lê só as variáveis listadas em `AGENT_FLOWS_ENV`. A validação do grafo recusa as outras.
- **Alternativas descartadas:** SpEL e JSONata. O SpEL executa código Java, o que é uma injeção esperando para acontecer. O JSONata é uma dependência e uma linguagem a mais. A feature 023 deixa o JSONata para depois.

### D6. HTTP com Apache HttpClient 5 e um `DnsResolver` que bloqueia destinos

- **Cliente:** um único `CloseableHttpClient` do pacote `flows`, com:
  - `PoolingHttpClientConnectionManagerBuilder.setDnsResolver(GuardedDnsResolver)`;
  - `disableRedirectHandling()`;
  - sem proxy do sistema;
  - timeouts por requisição vindos do nó.
- **`GuardedDnsResolver`:**
  - Resolve com o resolvedor do sistema e recusa o host inteiro se algum endereço for loopback, site-local ou privado (incluindo `fc00::/7`), link-local (incluindo `169.254.0.0/16` e `fe80::/10`), any-local, multicast, `100.64.0.0/10` ou IPv4 mapeado em IPv6 de um desses.
  - Os hosts de `AGENT_FLOWS_ALLOWED_HOSTS` passam direto.
  - Como a conexão usa os endereços que esse resolvedor devolveu, não há janela entre checar e conectar (DNS rebinding).
- **URL com IP direto:** o nó confere o IP antes da requisição com as mesmas regras, sem depender de o cliente chamar o resolvedor. Só `http` e `https` são aceitos.
- **Redirecionamentos:** o nó segue até 5 à mão, para `GET` e `HEAD`. Cada destino passa pela mesma checagem. Nos outros métodos, o 3xx é devolvido como status, sem seguir.
- **Resposta:** lida com um limite de bytes (`agent.flows.http-max-bytes`). Passar do limite aborta a leitura e vai para a porta de erro. O JSON é interpretado quando o content-type é `application/json` ou `+json`.
- **Por que não o `java.net.http.HttpClient`:** ele não aceita um resolvedor por cliente. A alternativa no JDK é um `InetAddressResolverProvider`, que vale para a JVM inteira e afetaria o Telegram, o banco e os provedores. Checar antes com `InetAddress` e conectar depois pelo nome deixa a janela de rebinding aberta. Fixar o IP na URL quebra o SNI do TLS.
- **Versão:** gerenciada pelo BOM do Spring Boot, sem número no `build.gradle`.

### D7. Conexões e segredos

- **Modelo:** `FlowConnection(id "fconn_...", name único, type http|postgres, config, encryptedSecret, createdAt, updatedAt)`.
  - `config` HTTP: `baseUrl`, `auth: {type, username?, headerName?}` e `headers`.
  - `config` Postgres: `host`, `port`, `database`, `username` e `sslMode`.
  - O segredo é o token, a senha do Basic, o valor do header ou a senha do banco.
- **Cifra:**
  - O segredo é cifrado com `SecretCipher.encrypt(connectionId, segredo)`. Isso chama `ensureKey()`, que gera a `secrets.key` se preciso, como no Telegram.
  - Uma edição sem o campo de segredo mantém o anterior.
  - A API devolve `secret_set`.
- **Uso:** o nó HTTP decifra o segredo só na hora da chamada e monta o header. Os headers de autenticação nunca entram em `msg.headers` de saída.
- **Máscara do detalhe:**
  - Ao decifrar, o valor é registrado num `SecretMasker` local da execução.
  - A entrada, a saída e o erro de cada passo, e o resultado da tool, passam pela máscara antes de gravar ou devolver.
  - O `SecretMasker` global também recebe o valor, para os logs.
- **Conexão em uso:** a remoção procura o id da conexão no rascunho e em todas as versões de todos os fluxos.
- **Teste:** HTTP faz um `GET` no caminho escolhido, com a mesma guarda de SSRF; Postgres faz `select 1`. As mensagens de erro passam pela máscara.

### D8. Armazenamento

- **Interfaces:** `FlowStore`, `FlowConnectionStore` e `FlowExecutionStore`, com uma implementação `Memory` e outra `Postgres` cada, ligadas pelo `StoreConfiguration`.
- **`memory`:**
  - Fluxos e conexões em `data/flows.json` e `data/flow-connections.json`, com `AtomicJsonFile`.
  - As execuções ficam num buffer em memória das últimas `agent.flows.memory-executions` (padrão 500).
- **`postgres`, migração `V6__flows.sql`:**
  - `flows (id, seq, created_at, body json)`.
  - `flow_connections (id, seq, name unique, created_at, body json)`.
  - `flow_executions (seq, id unique, flow_id, flow_version, thread_id references threads on delete cascade, run_id, tool_call_id, status, started_at, body json)`, com índices por `(flow_id, seq)`, `thread_id` e `(run_id, tool_call_id)`.
- **Execuções em `body`:** passos e resultado, já mascarados. Cada passo tem entrada e saída cortadas em 64 KB no registro. O fluxo em si não é limitado por isso.
- **Remoção junto com a thread:**
  - Com `postgres`, pelo `on delete cascade`.
  - Com `memory`, pelo mesmo caminho do `MediaConversationStore`: um decorador do `ConversationStore` chama `deleteThread` no store de execuções.
- **Importação:** o `FileImporter` ganha os dois arquivos, em tabelas vazias e com os mesmos ids. O segredo cifrado vai como está: o dado associado é o id da conexão, que não muda.
- **Retenção:** um `FlowRetentionJob` com `@Scheduled(cron = agent.flows.retention-cron)` apaga as execuções mais velhas que `AGENT_FLOWS_EXECUTION_RETENTION`.

### D9. Liga e desliga e configuração

- **Variáveis:**
  - `agent.flows.enabled` (`AGENT_FLOWS_ENABLED`, padrão `true`);
  - `allowed-hosts`, `env`, `execution-retention`, `retention-cron`, `max-concurrent`, `timeout`, `max-steps`, `max-msg-bytes`, `http-max-bytes`, `http-timeout` e `memory-executions`.
  - Valores inválidos impedem a subida com uma mensagem que cita a variável, como nas outras configurações.
- **Desligado:**
  - Os controllers respondem 404 `not_found`.
  - O `FlowToolExecutor` responde `isFlow` falso e `definitions` vazio.
  - Assim, uma function declarada com o nome de um fluxo volta a ser tool do cliente (spec "Fluxos desligados").
  - Os beans continuam existindo, para não espalhar `@ConditionalOnProperty`.
- **Padrão `true`:** a demonstração do projeto depende disso, e o risco é coberto pela checagem de SSRF e pelos limites. Quem precisa do perfil fintech do roadmap desliga a variável. A recomendação fica em `docs/security.md`.

### D10. Nome da tool e catálogo

- **`ToolKind.FLOW`.**
- **`ToolService.list`:** acrescenta os fluxos publicados, com `flow_id` e `flow_version` no `ToolView`.
- **Nome:**
  - A criação de tool dinâmica confere também os nomes de fluxos publicados.
  - A publicação de fluxo confere os nomes de tools dinâmicas, de sistema, internas (reservadas) e de outros fluxos publicados.
  - Um rascunho não reserva nome. Dois rascunhos com o mesmo nome podem existir, mas só um publica.
- **Edição pelo catálogo:** `PUT` e `DELETE /tools/{nome}` de um fluxo respondem 409 (spec `tool-registry`).

### D11. Nó Postgres: pool pequeno por conexão, parâmetros nomeados e transação somente leitura

- **Pool:** um `HikariDataSource` por conexão, criado na primeira execução e mantido em cache.
  - `maximumPoolSize` 2, `connectionTimeout` 5 s e `ApplicationName` `agent-server-flows`.
  - Editar ou apagar a conexão fecha o pool. O cache fecha tudo no desligamento.
  - A senha é decifrada só para montar o pool e não fica no objeto da conexão.
- **Execução:**
  - Usa `NamedParameterJdbcTemplate`, ou o `JdbcClient` com `:nome`, sobre o pool.
  - Cada execução abre uma transação. No modo somente leitura, `setReadOnly(true)` mais `SET TRANSACTION READ ONLY`. Em todos os modos, `SET LOCAL statement_timeout`.
  - `setMaxRows(max-rows + 1)` serve para detectar `truncated` sem ler tudo.
  - Uma consulta (com `ResultSet`) devolve linhas; um comando devolve `rowCount`. Escrita em modo somente leitura falha no banco e vai para a porta de erro.
- **Tipos:**
  - Números viram número JSON (`BigDecimal` sem perder precisão).
  - Datas e horas viram texto ISO 8601.
  - `json` e `jsonb` viram objeto.
  - `bytea` vira base64.
  - Arrays viram lista.
  - O resto vira texto.
- **SQL com `{{`:** recusado na validação. A única forma de passar dado do `msg` é a lista de parâmetros.
- **Banco do servidor:** ao salvar e ao executar, compara host (normalizado), porta e banco com o `DatabaseUrl` do `AGENT_STORE=postgres` e recusa se forem iguais.
- **Sem checagem de SSRF no Postgres:** o host vem só da conexão, nunca de uma expressão, e o caso de uso principal é justamente um banco na rede privada do cliente. O risco de alguém com uma chave apontar para um banco interno fica coberto pelo R7 e pelo `AGENT_FLOWS_ENABLED`.
- **Driver:** passa a `implementation`, porque o pool usa a classe do driver na configuração. A versão continua a do BOM.
- **Alternativa descartada:** uma conexão JDBC nova por execução. Cada consulta pagaria o handshake e o TLS. O pool de 2 por conexão limita a carga no banco do cliente.

### D12. Ligação ao assistant feita pela tela, não pelo backend

- **Publish no editor:** em sequência, `PUT /flows/{id}` (salva o rascunho), `POST /flows/{id}/publish` e, se o assistant do canal ainda não declara a tool, `POST /v1/assistants/{id}` com as tools atuais mais `{type: "function", function: {name, description, parameters}}` copiados do gatilho.
- **Remove from assistant:** tira essa function das tools do assistant. O fluxo continua publicado e disponível para outros assistants.
- **Por quê:** o motor já liga fluxo e assistant pela declaração (D4), então não há modelo novo no backend. A declaração aparece no editor de assistant como as outras tools e continua valendo no `/v1`.
- **A descrição e o schema declarados no assistant são só uma cópia.** O motor usa os do gatilho publicado (spec `agent-engine`), então uma republicação não exige atualizar o assistant.
- **Alternativa descartada:** um campo `flow_ids` no assistant ou no canal. Mudaria o contrato do `/v1`, que imita o da OpenAI, e ligaria o fluxo a um canal, quando ele deve valer em todo uso do assistant.

### D13. Editor de fluxo no front

- **Onde abre:** uma tela própria (`FlowEditor`), aberta pelo `ChannelEditor` na etapa da run, com "Back to channel". Não é um modal: o canvas precisa da largura da tela.
- **Estado:**
  - `services/flows.ts` converte entre o grafo da API (D1) e os `nodes`/`edges` do React Flow.
  - Posições e porta de cada fio ficam em `node.position` e `edge.sourceHandle`. A posição vai na API, num campo `position` de cada nó, que o motor ignora.
  - As funções são puras e testadas com Vitest.
- **Canvas:**
  - `nodesDraggable`, `nodesConnectable` e Delete ligados. O gatilho tem `deletable: false`.
  - Um tipo de nó React por tipo de fluxo, com um `Handle` por saída e um handle de erro quando `errorPort` está ligado.
  - `useUpdateNodeInternals` quando o Switch muda o número de regras.
  - Paleta por arrastar, ou clique que solta o nó no centro.
- **Painel do nó:** um formulário por tipo.
  - HTTP: método, conexão ou URL, caminho, headers e corpo com expressões, timeout.
  - Postgres: conexão, SQL num `textarea` com fonte mono, parâmetros nome → expressão, somente leitura.
  - Switch: propriedade, regras, modo.
  - Set: atribuições e remoções.
  - Tool output: caminho.
  - Tool: argumentos em lista sincronizada com o `JsonEditor`.
- **Teste e execuções:** reaproveitam `toneOf` e o estilo dos fios percorridos de `services/flow.ts`. Os passos da execução viram um mapa de nó para estado, e os fios entre nós `ok` consecutivos ficam destacados.
- **Nó da run no diagrama do canal:** `toFlow` recebe a contagem de fluxos publicados declarados pelo assistant e acrescenta a linha "N flows". A contagem vem de `GET /tools` (kind `flow`) cruzado com as tools do assistant.
- **Fluxos desligados:** um 404 em `GET /flows` esconde a lista e a linha, sem erro na tela.
- **Sem Monaco nesta change:** o SQL e o JSON são editados em campos de texto. O Monaco entra com o nó Function.

## Risks / Trade-offs

- **[Qualquer chave cria fluxos que chamam a rede]** → A checagem de SSRF bloqueia a rede interna. `AGENT_FLOWS_ENABLED=false` desliga tudo. O P4 de `docs/security.md` (chaves de admin) fecha o resto. O risco fica registrado na seção de riscos do `security.md`.
- **[Um fluxo `POST` repetido por um Retry do Telegram]** → O `tool_call_id` muda a cada run, então a deduplicação não cobre esse caso. O guia documenta o risco e recomenda chaves de idempotência na API chamada. Avisar na tela fica para a change do editor.
- **[Dados pessoais no detalhe das execuções]** → Há retenção, remoção junto com a thread, corte de 64 KB por passo e máscara dos segredos. O texto do `msg` não entra na auditoria.
- **[Latência da run]** → O timeout total de 30 s e o timeout do HTTP de 10 s, com a duração de cada passo no detalhe.
- **[O `DnsResolver` não é chamado para URL com IP direto]** → A checagem no nó antes da requisição (D6) cobre isso, e um teste cobre os dois caminhos.
- **[Um `AGENT_FLOWS_ALLOWED_HOSTS` amplo demais]** → Só aceita nomes de host exatos, sem curingas nem faixas de IP.
- **[Execuções em memória perdidas no restart]** → É o mesmo comportamento das threads com `memory`, e está documentado.
- **[Um fluxo publicado pela tela do canal vale para todo uso do assistant]** → O editor avisa isso no Publish (spec "Publicação pelo editor"). É o comportamento desejado: a tool é do assistant.
- **[Postgres com escrita ligada]** → O padrão é somente leitura, e desligar mostra um aviso no painel. A auditoria registra a edição do fluxo.
- **[Postgres do cliente sobrecarregado]** → Pool de 2 conexões por conexão de fluxo, `statement_timeout` e limite de linhas.
- **[A change ficou grande]** → As tarefas estão em grupos que entregam valor sozinhos: o backend com HTTP funciona pela API antes do editor. Se for preciso, os grupos do editor viram uma change separada sem mudar as specs do backend.

## Migration Plan

1. Deploy normal. A `V6` só cria tabelas, e o servidor sobe igual sem nenhum fluxo.
2. Nenhuma run muda de comportamento até um fluxo ser publicado e declarado por um assistant.
3. **Volta atrás:** `AGENT_FLOWS_ENABLED=false` devolve as declarações ao cliente na hora, sem deploy. Voltar a imagem anterior deixa as tabelas `V6` sem uso, e o Flyway não reclama de tabelas a mais.

## Open Questions

- Os padrões dos limites (30 s, 200 passos, 1 MB, 20 simultâneas) foram copiados da feature 023. Podem mudar depois do smoke com uma API real, sem mudar as specs, que tratam os valores como configuráveis.
