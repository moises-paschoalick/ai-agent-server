# SPEC — Agent Server (ia-java-spring-langchain4j)

Oct 25, 2026 · @Moisés · versão 0.3 (0.2 unificou `spec.md` e `SPEC-assistants-api-compat.txt`; 0.3, de 26/10/2026, adiciona o monorepo com o frontend, Fase 8)

## 1. Introdução

O Agent Server é um servidor de agentes em Java/Spring com LangChain4j que expõe uma API compatível com a OpenAI Assistants API (/v1), com tools executadas no servidor e pelo cliente, e que roteia cada execução para o provedor de LLM escolhido (OpenAI, Anthropic, Gemini, Grok, OpenRouter ou qualquer API compatível com OpenAI).

**Propósito.** Esta SPEC transforma os PRDs 001 (motor do agente) e 002 (camada /v1) em requisitos verificáveis, com IDs, critérios de aceite e ordem de entrega. É o documento de plano do projeto; o comportamento já implementado passa a ser descrito em `openspec/specs/` à medida que as changes são arquivadas.

**Objetivo de compatibilidade.** Um cliente HTTP (ex.: fluxo Node-RED) que hoje usa uma API de Assistants no formato /v1 deve funcionar contra este backend trocando **somente três valores**:

1. a base URL dos nós http request → `http://backend:8080`
2. a variável da chave → `ASSISTANTS_API_KEY`
3. o `assistant_id` → id gerado no cadastro

Nenhuma lógica do fluxo muda: caminhos, corpos, status HTTP, formatos de erro e campos lidos são os mesmos. O contrato /v1 é sempre no formato OpenAI, independente do provedor de LLM que atende a run.

**Contrato mínimo de referência (100% compatível).**

| # | Chamada | Campos lidos pelo cliente |
| --- | --- | --- |
| C1 | `POST /v1/threads` | `id` |
| C2 | `POST /v1/threads/{id}/messages` | status 200 (400 se houver run ativa) |
| C3 | `POST /v1/threads/{id}/runs` `{assistant_id, tool_choice, parallel_tool_calls}` | `id`, `status` |
| C4 | `GET /v1/threads/{id}/runs/{run_id}` | `status`, `required_action.submit_tool_outputs.tool_calls[0].{id, function.name, function.arguments}` |
| C5 | `POST /v1/threads/{id}/runs/{run_id}/submit_tool_outputs` | objeto run; `error.message` em caso de erro |
| C6 | `GET /v1/threads/{id}/messages?limit=2` | `data[0].content[0].text.value` |
| C7 | `GET /v1/threads/{id}/runs` | `first_id`, `data[0].thread_id` |
| C8 | `POST /v1/threads/{id}/runs/{run_id}/cancel` | status 200 |

**Escopo.** Inclui fundação técnica, provedores de LLM, tools, motor do agente, contrato síncrono, segurança, API /v1, testes e deploy em container. A partir da Fase 8 inclui também o playground web (`frontend/`), no mesmo repositório (monorepo).

**Fora do escopo.**

- Multi-tenant, login de usuários e múltiplas instâncias / fila externa de runs.
- Interface web para o /v1 (o playground da Fase 8 usa só o contrato síncrono, Q-1).
- Streaming no /v1 (`stream: true` / SSE nas runs) e run steps (`/runs/{id}/steps`); o contrato síncrono ganha streaming na Fase 15 (D-29).
- Files, vector stores, `file_search`, `code_interpreter` e imagens.
- Persistência de threads, mensagens e runs até a Fase 14, que leva tudo para o PostgreSQL (D-27).
- Importar assistant preservando o id de origem.
- Execução de tools de negócio no servidor (só system tools rodam aqui).
- Extended thinking / reasoning blocks devolvidos ao provedor (ver R-7).

**Definições.**

| Termo | Significado |
| --- | --- |
| Assistant | Configuração reutilizável: modelo, instruções, tools, temperatura, `top_p`, metadata (`asst_` + 24) |
| Thread | Conversa com histórico de mensagens (`thread_` + 24); mesmo id no `ConversationStore` |
| Message | Mensagem visível (user/assistant com texto) (`msg_` + 24) |
| Run | Uma execução do assistant sobre uma thread, com máquina de estados (`run_` + 24) |
| Tool call | Pedido do LLM para executar uma tool (`call_` + 24, ou o id devolvido pelo LLM) |
| System tool | Tool executada no próprio servidor (ex.: `get_current_datetime`) |
| Dynamic tool | Tool executada pelo cliente; a run para em `requires_action` e espera `submit_tool_outputs` (ou `/tools/result` no contrato síncrono) |
| Turn | Uma resposta do LLM; todos os tool calls dela têm o mesmo `turn_id` |
| Provedor | Entrada configurada em `agent.llm.providers.<id>` com um tipo de adaptador, chave e base URL |
| Tipo de adaptador | `openai-compatible`, `anthropic` ou `gemini`; define a classe do LangChain4j usada |
| Alias de modelo | Nome lógico mapeado para provedor, modelo e temperatura |
| Terminal | Status `completed`, `failed`, `cancelled`, `incomplete`, `expired` |
| Ativo | Status `queued`, `in_progress`, `requires_action`, `cancelling` |

**Referências.** PRD 001 (motor), PRD 002 (API /v1), análise de viabilidade Java/LangChain4j, documentação do LangChain4j 1.21.0 (OpenAI-compatible, Anthropic, Google AI Gemini) e do Spring Boot 4.1.

## 2. Estado atual e stack

O projeto compila e chama o LLM após o upgrade de 25/10/2026; cobre cerca de 10% dos PRDs, e o restante é construído do zero.

| Camada | Escolha | Versão |
| --- | --- | --- |
| Linguagem | Java (toolchain) | 21 |
| Framework | Spring Boot (webmvc) | 4.1.2 |
| LLM | LangChain4j via BOM: `langchain4j`, `langchain4j-open-ai` (hoje); `langchain4j-anthropic`, `langchain4j-google-ai-gemini` (a adicionar) | 1.21.0 |
| Modelo padrão | Configurável por `agent.llm.default` (hoje: OpenAI, `gpt-5.4-mini`) | — |
| JSON da aplicação | Jackson 3 (`tools.jackson`), padrão do Boot 4 | — |
| Validação / segurança | `spring-boot-starter-validation`, `spring-boot-starter-security` (a adicionar) | via Boot |
| Concorrência | Virtual threads (`spring.threads.virtual.enabled=true`) | Java 21 |
| Build | Gradle + io.spring.dependency-management | 1.1.7 |
| Testes | JUnit 5, MockMvc, AssertJ, JSONAssert | via Boot |

**Já feito no upgrade:**

- `ChatLanguageModel` trocado por `ChatModel`, com bean único configurado por `agent.llm.*`.
- `PromptController` injeta o bean e usa `chat()`; o endpoint `/ai/joke` responde.
- `ToolConverter` migrado de `ToolParameters` para `JsonObjectSchema` (só tipos primitivos).
- `.env` importado via `spring.config.import=optional:file:.env[.properties]`.

**Pendências conhecidas:**

| Item | Problema |
| --- | --- |
| `.gitignore` | `.env` **não** está ignorado (verificado com `git check-ignore`); nunca foi commitado |
| `LangChainConfig` | Um único provedor OpenAI; sem timeout, retries nem registro de provedores |
| `ChatService` | Não chama o LLM; devolve `"processing: " + prompt` |
| `ThreadController` | `@DeleteMapping("/{conversationID}")` não casa com `@PathVariable conversationId` |
| `MemoryService` | Guarda só texto; `getHistory` devolve lista vazia em vez de 404; `addMessage` cria a conversa implicitamente |
| `ToolConverter` | `getRequired()` nulo causa NPE; `required` pode duplicar nomes |
| `ToolProperty` / `ToolParameters` | Só `type` e `description`; sem `enum`, `array`, objetos aninhados ou nulos |
| `ToolRepository` | Lê `tools.json` do classpath; sem escrita nem CRUD |
| Erros | Sem `@RestControllerAdvice`; erros saem no formato padrão do Spring |
| Classes vazias | `ModelController`, `SystemController`, `DynamicToolController`, `AgentTools`, `AiAgentFactory`, `ChatRequest`, `ThreadResponse` |
| Testes | Só `contextLoads()` |
| README | Fala em Maven, versões antigas e `/ai/joke` |

## 3. Decisões de projeto

Status: **confirmada** pelo autor ou **proposta** (aguarda confirmação; ver seção 18).

| ID | Decisão | Status |
| --- | --- | --- |
| D-1 | Compatível por contrato: migrar um fluxo = trocar valores, nunca lógica | confirmada |
| D-2 | Auth do /v1 com chaves do próprio backend (`agent.api-keys`). Chaves dos provedores de LLM ficam só no servidor; nunca são aceitas do cliente, devolvidas ou logadas | confirmada |
| D-3 | Headers extras de versão/beta são aceitos e ignorados; campos legados (`file_ids`, tool `retrieval`) são aceitos e ignorados | confirmada |
| D-4 | Mocks fictícios: nenhum prompt, schema ou dado real de empresa entra no repositório. Assistant real só existe em memória (`agent.assistants.persist=false`) e é cadastrado via API | confirmada |
| D-5 | Todos os ids são gerados pelo backend (prefixo + 24 alfanuméricos, `SecureRandom`) | confirmada |
| D-6 | **Multi-provedor.** O core depende só de `ChatModel` e `ChatRequestParameters` genéricos. Classes específicas de fornecedor (`OpenAiChatModel`, `AnthropicChatModel`, `GoogleAiGeminiChatModel` e seus `*ChatRequestParameters`) só podem ser importadas no pacote `llm/provider/`. Nomes de fornecedor podem aparecer como ids de provedor na configuração | confirmada |
| D-7 | API de baixo nível do LangChain4j (`ChatModel.chat(ChatRequest)`). `AiServices` não é usado, porque executa tools automaticamente e o contrato exige que o cliente execute as dynamic tools | confirmada |
| D-8 | Histórico em modelo próprio (`StoredMessage`) convertido para `ChatMessage` do LangChain4j a cada chamada, mantendo sob controle os ids `msg_`/`run_`/`call_` e a visibilidade | confirmada |
| D-9 | Uma run ativa por thread; um lock por thread serializa worker, submit, cancel e inserção de mensagens | confirmada |
| D-10 | Workers de run em virtual threads | confirmada |
| D-11 | Campo `model` aceita alias, `provider:modelo` (prefixo só reconhecido se for um id de provedor declarado) ou nome puro (vai para o provedor padrão). Ver seção 10 | confirmada |
| D-12 | Toda rota exige `Authorization: Bearer <chave>` de `agent.api-keys`, exceto `GET /health` e `OPTIONS` (Q-3, decidido em 2026-10-26) | confirmada |
| D-14 | `/ai/joke` é mantido como health check do LLM e easter egg: não aparece no README nem nas tabelas públicas de endpoints, só neste documento | confirmada |
| D-13 | Dois formatos de erro, escolhidos pelo caminho: síncrono `{"error":{"message","code"}}` e /v1 `{"error":{"message","type","param","code"}}` (decidido em 2026-10-26) | confirmada |
| D-15 | **Monorepo.** O backend Java fica em `backend/` e o playground web em `frontend/`. Na raiz ficam `docs/`, `openspec/`, `e2e/`, composes, CI e README. O front vem do projeto Python (`front-web`) só com os arquivos, sem o histórico (decidido em 2026-10-26) | confirmada |
| D-16 | O front chama o backend pela mesma origem (`/api`), por um proxy (Vite em dev, nginx no container) que injeta `Authorization: Bearer`. A chave nunca vai para o JavaScript do navegador e o backend não precisa de CORS (decidido em 2026-10-26) | confirmada |
| D-17 | `GET /models` no contrato síncrono lista o modelo padrão, os aliases e os modelos declarados por provedor ativo, para o seletor do front (decidido em 2026-10-26) | confirmada |
| D-18 | Node-RED de integração é um projeto separado, fora deste repositório e sem referência ao Agent Server. Ele se integra por uma rede Docker de nome fixo, criada pelo compose de integração; o E2E continua aqui, descartável (decidido em 2026-10-26) | confirmada |
| D-19 | Node-RED 5 (`nodered/node-red:5.0.9`, imagem oficial, sem MCP) no E2E e na integração (decidido em 2026-10-26) | confirmada |
| D-20 | Assistants continuam no arquivo `data/assistants.json` (`AssistantRepository`), com volume persistente em `/app/data` no compose e na Railway; banco fica para a Q-7 (decidido em 2026-10-27) | confirmada |
| D-21 | O front lista e faz o CRUD dos assistants direto pelas rotas do `/v1`, via proxy `/api`, num dropdown no topo da sidebar; escolher um assistant carrega modelo, instructions e tools dele no chat síncrono pelas rotas que já existem (`/model`, `/system-prompt`, `/tools`); nenhum contrato ganha campo nem rota nova (decidido e revisado duas vezes em 2026-10-27) | confirmada |
| D-22 | Como na OpenAI, a thread do contrato síncrono não pertence a nenhum assistant. `POST /chat` aceita `assistant_id` opcional e aquela mensagem usa modelo, instructions, tools, `temperature` e `top_p` dele, como uma run; `/tools/result` segue com o assistant do turno que pediu a tool; sem `assistant_id`, vale o estado global (`/system-prompt`, `/model`, `/tools`). Substitui o "carregar no chat" da D-21 (decidido em 2026-10-27; revisado no mesmo dia: a primeira versão prendia o assistant à thread pela metadata) | confirmada |
| D-23 | `GET /threads` continua devolvendo só ids; o resumo para o menu de threads vem da rota nova `GET /threads/summaries` (decidido em 2026-10-27) | confirmada |
| D-24 | System tools são um conjunto fixo do servidor. O assistant declara as que usa como tool `function` com o mesmo nome (a definição do servidor prevalece); `agent.tools.system-mode` = `all` (padrão, todas em toda execução) ou `declared` (execução com assistant recebe só as declaradas; sem assistant, todas) (decidido em 2026-10-27) | confirmada |
| D-25 | Novas system tools `calculate` (parser próprio com `BigDecimal`, sem `eval`), `date_calc` (dias úteis com feriados nacionais do Brasil) e `convert_timezone`; tools com acesso externo nunca são system tools (decidido em 2026-10-27) | confirmada |
| D-26 | O front gera tools com o modelo atual: `POST /tools/generate {description, model?}` devolve `{name, description, parameters}` validados pelo `SchemaValidator` (uma nova tentativa se o modelo errar) e não grava nada; o usuário revisa e salva pelo fluxo de sempre (decidido em 2026-10-28) | confirmada |
| D-27 | Com `AGENT_STORE=postgres` (`DATABASE_URL`), assistants, tools, threads, mensagens, runs e auditoria ficam no PostgreSQL, a fonte da verdade; `memory` (arquivos e memória) continua o padrão. Redis fica para quando houver várias réplicas (lock, cancelamento, pub/sub), nunca como fonte da verdade (decidido em 2026-10-28) | confirmada |
| D-28 | Auditoria em `audit_events`: chamadas ao modelo (latência, tokens), tools, status de run e mudanças de assistants, tools e threads, sem conteúdo de mensagem e com hash da chave; consulta em `GET /audit/events`; retenção de 90 dias. Depois de um restart, runs `queued`/`in_progress` viram `failed` e `requires_action` continua (decidido em 2026-10-28) | confirmada |
| D-29 | Streaming por SSE no contrato síncrono (`stream: true` em `/chat` e `/tools/result`): eventos `delta`, `message`, `tool_call` e `error`; só a mensagem completa é gravada; `ttft_ms` no `metadata` e na auditoria; o /v1 continua sem streaming (decidido em 2026-10-28) | confirmada |

## 4. Requisitos funcionais

Cada requisito só é dado como pronto quando o critério de aceite passa num teste automatizado ou num `curl` documentado.

### Fase 1 — Fundação

| ID | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-F01 | `.env` e `data/*.json` fora do controle de versão | `git check-ignore .env data/tools.json data/assistants.json` retorna os arquivos; nenhuma chave no histórico |
| RF-F02 | Corrigir `DELETE` de thread | `DELETE /threads/{id}` remove a conversa e responde 200 `{"message":"Thread deleted"}`; id desconhecido → 404 |
| RF-F03 | Conversa inexistente responde 404 | `GET /threads/{id}/history` com id desconhecido devolve 404 no formato de erro síncrono; `addMessage` não cria conversa implicitamente |
| RF-F04 | Tratamento global de erros | Exceções de domínio (14.1) e `ApiErrorAdvice` (14.2), que escolhe o formato pelo caminho; JSON inválido, validação, 404 de rota e 405 sempre em JSON; whitelabel desligado |
| RF-F05 | README atualizado | Gradle, versões atuais, variáveis do `.env`, provedores suportados e passos para rodar |
| RF-F06 | Limpeza de classes vazias | Classes vazias implementadas conforme a seção 7 ou removidas; `/ai/joke` mantido (RF-H01) |
| RF-F07 | Geração de ids | `Ids` gera prefixo + 24 alfanuméricos com `SecureRandom`; `POST /threads` passa a devolver `thread_...` em vez de UUID |

### Fase 1b — Health check do LLM (easter egg)

| ID | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-H01 | Health check do modelo | `GET /ai/joke` sorteia `adjective` e `content` do dicionário, chama o LLM e responde 200 `{"adjective","content","joke","model","latency_ms"}` |
| RF-H02 | Dicionário de piadas | Arquivo de recursos com pelo menos 20 adjetivos e 20 temas, todos fictícios e genéricos (D-4); `POST /ai/joke` aceita `adjective`/`content` opcionais, sorteando os ausentes ou vazios |
| RF-H03 | Falha visível | Erro do LLM vira 429 / 502 / 504 no formato síncrono, para o health check acusar a falha |
| RF-H04 | Rota protegida | `/ai/**` exige API key (entra com a Fase 5, RF-S01) |

### Fase 2 — Provedores de LLM

| ID | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-L01 | Registro de provedores | `agent.llm.providers.<id>` com `type`, `api-key`, `base-url`, `timeout`, `max-retries`; cada provedor com chave vira um `LlmProvider` no `ProviderRegistry` |
| RF-L02 | Adaptadores | Tipos `openai-compatible` (OpenAI, OpenRouter, Grok, etc.), `anthropic` e `gemini`; adicionar um provedor compatível com OpenAI exige só configuração |
| RF-L03 | Roteamento de modelo | Regras da seção 10 resolvem qualquer `model` para (provedor, modelo, temperatura); provedor declarado sem chave → 400 `Provider '<id>' is not configured.` |
| RF-L04 | Tradução de parâmetros | Cada adaptador traduz `CallOptions` (derivado do `RunConfig`) para `ChatRequestParameters` próprios (tabela da seção 10.3) |
| RF-L05 | Fail-fast | Inicialização falha se o provedor padrão não tiver chave |

### Fase 3 — Tools

| ID | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-T01 | Schema JSON completo nas tools | `parameters` guardado como JSON Schema bruto (`Map<String,Object>`); `SchemaConverter` cobre `enum`, `array`, objetos aninhados e `["string","null"]`; `get_weather` e `list_orders` passam |
| RF-T02 | CRUD de tools dinâmicas | `POST /tools` (201), `GET /tools`, `GET/PUT/DELETE /tools/{name}`; itens com `kind` (`dynamic`/`system`); schema validado (400 com o caminho); nome repetido ou de system tool → 409; system tool não editável |
| RF-T03 | Persistência atômica | `data/tools.json` com escrita em arquivo temporário + `Files.move(ATOMIC_MOVE, REPLACE_EXISTING)`; reinício preserva as tools; arquivo inválido no startup não é sobrescrito (log ERROR, inicia vazio) |
| RF-T04 | System tools | `get_current_datetime()` devolve `ZonedDateTime.now(agent.timezone)` em `ISO_OFFSET_DATE_TIME` (ex.: `2026-10-25T14:05:00-03:00`); sempre disponível |

### Fase 4 — Motor do agente (PRD 001) e contrato síncrono

| ID | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-M01 | Chamada real ao LLM | `AgentRunner` usa `ChatModel.chat(ChatRequest)` com `toolSpecifications` e parâmetros traduzidos pelo adaptador |
| RF-M02 | Memória com modelo próprio | `StoredMessage` (seção 8.1) guarda user, assistant com tool calls e resultados de tool; `MessageMapper` reproduz o histórico para o LangChain4j |
| RF-M03 | Loop do `AgentRunner` | System tool executa no servidor e repete; dynamic tool devolve `ToolCallsOutcome`; texto devolve `MessageOutcome` (seção 9) |
| RF-M04 | Limite de rodadas | Ao passar de `agent.engine.max-tool-rounds` (padrão 10), o runner grava um aviso e devolve `IncompleteOutcome("max_tool_rounds")` |
| RF-M05 | Uso de tokens | `ChatResponse.tokenUsage()` somado no `usage` da run e no `metadata` da resposta síncrona |
| RF-M06 | Várias tools no mesmo turno | Se vierem N tool calls apesar do pedido de uma por vez, o motor trata todas (seção 9.4) |
| RF-M07 | Erros do LLM | Rate limit, timeout e demais erros viram `FailedOutcome` tipado; a mensagem nunca contém chave de provedor |
| RF-C01 | `/chat` | `POST /chat {conversation_id, prompt}` usa o motor e responde `message` ou `tool_call` (seção 11) |
| RF-C02 | `/tools/result` | Grava o resultado da tool e retoma o motor; regras de `tool_call_id` e `tool_output` da seção 11 |
| RF-C03 | Configuração global | `GET/PUT /system-prompt` e `GET/PUT /model` para o contrato síncrono; `/model` aceita os formatos da seção 10.2 e rejeita provedor sem chave com 400 |

### Fase 5 — Segurança

| ID | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-S01 | Autenticação por API key com Spring Security | Toda rota exceto `GET /health` e `OPTIONS` sem `Authorization: Bearer <chave>` válida responde 401: formato /v1 (seção 12.2) em `/v1/**`, formato síncrono com `code` `invalid_api_key` nas demais |
| RF-S02 | Comparação em tempo constante | `MessageDigest.isEqual` sobre bytes UTF-8 contra todas as chaves de `agent.api-keys`, sem curto-circuito; chaves separadas das chaves de LLM |
| RF-S03 | API stateless | Sem sessão HTTP, cookie ou CSRF; `GET /health` (`{"status":"UP"}`) e `OPTIONS` abertos (D-12) |
| RF-S04 | Mascaramento | Chave do cliente mascarada em respostas e logs: 5 primeiros + `***` + 3 últimos (só `***` se curta) |

### Fase 6 — API /v1 (PRD 002)

| ID | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-V01 | Assistants | CRUD da seção 12.3; aceita JSON exportado como está; id/object/created_at do request ignorados; DTO ignora campos desconhecidos |
| RF-V02 | Aliases de modelo | `agent.llm.aliases.<nome>` → `provider:modelo` + temperatura opcional, aplicados por run |
| RF-V03 | Threads e messages | Seções 12.4 e 12.5; records em snake_case; paginação `limit`, `order`, `after`, `before`; mensagem com run ativa → 400 |
| RF-V04 | Runs e máquina de estados | Estados `queued`, `in_progress`, `requires_action`, `cancelling`, `completed`, `failed`, `cancelled`, `incomplete`, `expired`; transições da seção 13; inválidas rejeitadas |
| RF-V05 | `submit_tool_outputs` | Só em `requires_action`; conjunto de `tool_call_id` igual ao pendente; run volta a `queued` e o worker é reagendado |
| RF-V06 | Cancelamento e expiração | Cancel conforme 12.6; run em `requires_action` expira após `agent.runs.expires-after` (padrão 600 s) |
| RF-V07 | Thread + run em uma chamada | `POST /v1/threads/runs` cria thread e run |

### Fase 7 — Testes e entrega

| ID | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-Q01 | LLM falso | `FakeChatModel` com respostas roteirizadas, registrado como provedor de teste; motor testado sem rede (entra junto com a Fase 4) |
| RF-Q02 | Testes de contrato | MockMvc cobre os endpoints /v1 com fixtures no formato OpenAI (seção 15.4) |
| RF-Q03 | E2E com Node-RED | Fluxos fictícios com dynamic tool executada pelo Node-RED, reaproveitados do projeto Python |
| RF-Q04 | Container | Dockerfile (bootJar, JRE 21) + `docker-compose`; deploy compatível com Railway |

### Fase 8 — Frontend e monorepo

| ID | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-W01 | Monorepo | Java em `backend/` com histórico preservado (`git mv`); `cd backend && ./gradlew test` passa; links de docs resolvem |
| RF-W02 | Front no repositório | `frontend/` com a versão atual do `front-web` do projeto Python, sem chave nem restos do AI Studio |
| RF-W03 | Cliente adaptado ao backend | Base `/api`; `GET /threads` como lista de ids; `kind` para tools de sistema; `tool_call_id` no `/tools/result`; `error.message` do backend exibido |
| RF-W04 | Chave fora do navegador | Proxy injeta `Authorization`; chave ausente do bundle e de variáveis `VITE_*` (D-16) |
| RF-W05 | Lista de modelos | `GET /models` → lista de strings: padrão, aliases e `agent.llm.providers.<id>.models` dos provedores ativos (D-17) |
| RF-W06 | Compose e CI | `docker compose up --build` sobe front e back; E2E continua verde; CI testa o backend e faz o build do front |
| RF-W07 | Documentação | README do monorepo, deploy de dois serviços na Railway, `frontend/README.md` |

### Fase 9 — Node-RED 5 e integração

| ID | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-N01 | E2E com Node-RED 5 | `docker-compose.e2e.yml` com `nodered/node-red:5.0.9`; E2E verde |
| RF-N02 | Compose de integração | Backend e frontend numa rede Docker de nome fixo (`agent-server-net`); backend alcançável como `backend:8080` |
| RF-N03 | Projeto Node-RED separado | `~/Desktop/DEV/node-red-local/` com `node-red-data/` e README; nada cita o Agent Server |
| RF-N04 | Instruções de integração | README do Node-RED: subir na rede compartilhada, variáveis dos flows, persistência e backup, troca de destino |
| RF-N05 | Documentação deste lado | README do monorepo com a seção de integração e o conflito de porta com o `mcp-host` |

### Fase 10 — Armazenamento dos assistants e listagem no front

| ID | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-A01 | Armazenamento completo | Todos os campos do assistant voltam iguais de `GET /v1/assistants/{id}` depois de recriar o repositório a partir do arquivo |
| RF-A02 | Sobrevive a restart | `persist=true`: restart mantém a lista, `down -v` apaga; `persist=false`: nenhum arquivo |
| RF-A03 | Volume na Railway | README: volume em `/app/data` obrigatório com `persist=true` |
| RF-A04 | Cliente da API | `listAssistants()` percorre todas as páginas (`limit=100`, `after`, `has_more`); `getAssistant(id)`; erros como `ApiError` |
| RF-A05 | Dropdown de assistants | Topo da sidebar: todos, mais novo primeiro (nome · modelo); recarregar; estados vazio e erro; escolher carrega modelo, instructions e tools no chat; sidebar recolhível |
| RF-A06 | CRUD | Criar e editar em modal com todos os campos (tools em JSON no formato OpenAI); apagar com confirmação; erros no modal |
| RF-A07 | Chave fora do navegador | Só pelo proxy `/api`; nenhuma `VITE_*` nova; checagem do bundle verde (D-16) |
| RF-A08 | Testes | Vitest (paginação e mapeamento) e `./gradlew test` (ida e volta do arquivo) |
| RF-A09 | Documentação | README do monorepo e `frontend/README.md` |

### Fase 11 — Chat por assistant e menu de threads

| ID | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-P01 | Mensagem com assistant | `POST /chat {assistant_id?}`: a mensagem usa a configuração do assistant; a thread não pertence a nenhum; id desconhecido → 404 sem gravar |
| RF-P02 | Configuração do assistant | Modelo, instructions, tools, `temperature` e `top_p` do assistant, lidos a cada chamada; sem `assistant_id`, o estado global; dois assistants podem responder na mesma thread |
| RF-P03 | Tool pelo assistant do turno | `/tools/result` segue com o assistant do turno que pediu a tool; apagado nesse meio tempo → 404 sem chamar o LLM |
| RF-P04 | Resumo das threads | `GET /threads/summaries`: id, `created_at`, `assistant_id` (último que respondeu), `title`, `message_count`, `last_activity_at`; mais recente primeiro |
| RF-P05 | Menu de threads | Cabeçalho do chat: busca, nova thread, grupos pelo último assistant que respondeu, histórico e apagar; abrir seleciona esse assistant; cada mensagem vai com o assistant selecionado |
| RF-P06 | Sidebar do assistant | Modelo, instructions e tools da sidebar são os do assistant selecionado; "Sem assistant" usa o estado global; sai o "Load into chat" |
| RF-P07 | Debug no cabeçalho | Botão `</>` no canto direito do cabeçalho do chat |
| RF-P08 | Testes | MockMvc (RF-P01 a RF-P04) e Vitest (cliente e agrupamento das threads) |
| RF-P09 | Documentação | README do monorepo, `frontend/README.md` e §11 |

### Fase 12 — Catálogo de system tools e opt-in por assistant

| ID | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-K01 | Declaração no assistant | Tool `function` com nome de system tool é aceita; o modelo recebe a definição do servidor e a execução fica no servidor |
| RF-K02 | Modo `all` | Padrão; comportamento atual |
| RF-K03 | Modo `declared` | Com assistant, só as system tools declaradas; sem assistant, todas |
| RF-K04 | `calculate` | Expressão aritmética com funções; erros como `Error: ...`; sem `eval` |
| RF-K05 | `date_calc` | `add`/`diff` em dias, semanas, meses, anos e dias úteis com feriados nacionais do Brasil |
| RF-K06 | `convert_timezone` | Converte entre fusos IANA; resultado ISO 8601 com offset |
| RF-K07 | Front | Caixas de seleção de system tools no editor de assistant; declaradas com cadeado na sidebar |
| RF-K08 | Testes | Unitários das tools, MockMvc dos dois modos, Vitest do editor |
| RF-K09 | Documentação | README, `.env.example`, master spec |

### Fase 13 — Gerador de tools com o modelo

| ID | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-G01 | Rota de geração | `POST /tools/generate {description, model?}` → 200 `{name, description, parameters}`; nada gravado |
| RF-G02 | Modelo | `model` informado ou, vazio, o global; modelo inválido → 400 sem chamar o LLM |
| RF-G03 | Validação da entrada | `description` obrigatória, até 2.000 caracteres → senão 400 |
| RF-G04 | Validação da resposta | Nome, nome de system tool, JSON e schema validados; uma nova tentativa com o erro; segunda falha → 502 |
| RF-G05 | Erros do LLM | Mesmo mapeamento do `/chat` (504, 429, 502) |
| RF-G06 | Sidebar | Modal de nova tool com descrição e **Generate**; resultado editável |
| RF-G07 | Editor de assistant | Painel **Generate tool** com JSON editável e **Add** no JSON de tools; nome repetido não entra |
| RF-G08 | Testes | MockMvc com o LLM falso (inclusive a nova tentativa) e Vitest |
| RF-G09 | Documentação | README do monorepo, `frontend/README.md` e §11 |

### Fase 14 — Persistência no PostgreSQL e auditoria

| ID | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-B01 | Escolha do store | `AGENT_STORE` `memory` (padrão) ou `postgres` com `DATABASE_URL` (Railway ou JDBC); outro valor impede a subida |
| RF-B02 | Assistants e tools no banco | CRUD igual pelo `/v1` e `/tools`; sobrevive ao restart sem volume |
| RF-B03 | Conversas e runs no banco | Threads, metadata, mensagens, resumo, histórico e runs iguais depois de reiniciar |
| RF-B04 | Importação | Tabelas vazias importam `assistants.json` e `tools.json` com os mesmos ids; sem arquivo, seed; com dados, nada |
| RF-B05 | Retomada | `queued`/`in_progress` → `failed` (`server_error`); `requires_action` completa com `submit_tool_outputs` |
| RF-B06 | Auditoria | `llm_call`, `tool_call`, `run_status`, `assistant_*`, `tool_*`, `thread_deleted`; sem conteúdo; hash da chave; retenção |
| RF-B07 | Consulta da auditoria | `GET /audit/events` com filtros e `limit` até 500; em `memory`, últimos 1.000 eventos |
| RF-B08 | Banco fora do ar | Subida falha sem mostrar a senha; em execução, 503 genérico; `/health` `UP` |
| RF-B09 | Compose, Railway e testes | Perfil `postgres` (imagem com pgvector); README; contrato com Testcontainers; CI |
| RF-B10 | Documentação | README, `.env.example`, §6, §8, §11, Q-7 |

### Fase 15 — Streaming das respostas

| ID | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-E01 | Pedido com streaming | `stream: true` em `/chat` e `/tools/result` → `text/event-stream`; sem o campo, JSON de hoje |
| RF-E02 | Eventos | `delta` em ordem; termina com um `message`, `tool_call` ou `error`; soma dos `delta` = `content` |
| RF-E03 | System tools | `delta` da chamada seguinte no mesmo stream; resultado igual ao sem streaming |
| RF-E04 | Erros | Antes do stream: HTTP + JSON; depois: evento `error` com o código do `/chat` |
| RF-E05 | Gravação e desconexão | Só a mensagem completa é gravada; desconectar cancela a geração e libera a thread |
| RF-E06 | TTFT | `metadata.ttft_ms` com e sem streaming; `ttft_ms` no `llm_call` |
| RF-E07 | Provedores | `StreamingChatModel` nos três adaptadores, com os mesmos parâmetros e erros |
| RF-E08 | Proxy | `X-Accel-Buffering: no`; buffering desligado no nginx; primeiro `delta` antes do fim |
| RF-E09 | Front | Texto conforme chega; `tool_call` e `error`; interruptor **Stream responses** |
| RF-E10 | Testes e documentação | MockMvc, Vitest, README, `frontend/README.md`, §11 |

## 5. Requisitos não funcionais

Segurança e consistência sob concorrência são as prioridades; desempenho fica limitado pela latência do LLM, não pelo servidor.

| ID | Categoria | Requisito |
| --- | --- | --- |
| RNF-01 | Segurança | Nenhum segredo no código ou no git; chaves só por variável de ambiente ou `.env` ignorado; chaves de provedor nunca em resposta ou log |
| RNF-02 | Isolamento de fornecedor | Classes de fornecedor só em `llm/provider/` (D-6), verificado por teste |
| RNF-03 | Segurança | Logs de requisição do LLM desligados por padrão; prompts e chaves nunca logados em produção |
| RNF-04 | Privacidade | Dados reais de assistants só em memória; `agent.assistants.persist=false` desliga a gravação em disco |
| RNF-05 | Concorrência | Runs em virtual threads; no máximo uma run ativa por thread de conversa, garantido por lock por thread; mapas `ConcurrentHashMap` |
| RNF-06 | Concorrência | Transições de estado da run atômicas; leituras concorrentes nunca veem estado intermediário; nenhuma run fica presa em estado ativo após exceção |
| RNF-07 | Configuração | Inicialização falha se o provedor padrão não tiver chave; `agent.api-keys` vazio não impede a subida, mas loga WARN e todas as rotas protegidas respondem 401 (Q-8) |
| RNF-08 | Configuração | Provedores, modelo padrão, aliases, base URL, temperatura, timeout e retries trocáveis por variável de ambiente, sem recompilar |
| RNF-09 | Compatibilidade | Contrato /v1 compatível com clientes da OpenAI Assistants API (formato de ids, objetos e erros), qualquer que seja o provedor |
| RNF-10 | Resiliência | Timeout por chamada ao LLM (padrão 60 s) e retries configuráveis; rate limit e timeout viram `last_error` tipado |
| RNF-11 | Desempenho | `POST /runs` responde em < 50 ms (só agenda o worker) |
| RNF-12 | Persistência | `tools.json` e `assistants.json` com escrita atômica; arquivo inválido no startup não é sobrescrito |
| RNF-13 | Observabilidade | Log por run (`run_id`, `thread_id`, provedor, modelo, status, latência, tokens), sem conteúdo das mensagens em nível INFO |
| RNF-14 | Instância única | Estado em memória; documentado no README |
| RNF-15 | Manutenibilidade | Pacotes por responsabilidade (seção 7); cobertura de testes no motor, no roteamento de modelo e na máquina de estados |
| RNF-16 | Portabilidade | Deploy em container compatível com Railway |
| RNF-17 | Segurança | O front publicado nunca expõe a chave da API ao navegador; o acesso ao front deve ser protegido quando público (R-11, Q-12) |

## 6. Configuração

Todas as propriedades ficam sob `agent.*`, lidas por `@ConfigurationProperties`.

| Propriedade | Variável | Padrão | Uso |
| --- | --- | --- | --- |
| `agent.llm.default` | `AGENT_LLM_DEFAULT` | `openai:gpt-5.4-mini` | modelo quando a run/assistant não define |
| `agent.llm.providers.<id>.type` | — | — | `openai-compatible` \| `anthropic` \| `gemini` |
| `agent.llm.providers.<id>.api-key` | ex.: `OPENAI_API_KEY`, `ANTHROPIC_API_KEY`, `GEMINI_API_KEY`, `OPENROUTER_API_KEY`, `XAI_API_KEY` | vazio = provedor desativado | chave do provedor; nunca sai do servidor |
| `agent.llm.providers.<id>.base-url` | — | padrão do adaptador | obrigatório para OpenRouter, Grok e afins |
| `agent.llm.timeout` | `AGENT_LLM_TIMEOUT` | `60s` | timeout padrão da chamada ao LLM |
| `agent.llm.max-retries` | `AGENT_LLM_MAX_RETRIES` | `2` | retentativas padrão do cliente LLM |
| `agent.llm.providers.<id>.timeout` / `.max-retries` | — | herdam os padrões acima | sobrescrita por provedor |
| `agent.llm.providers.<id>.max-tokens` | — | padrão do adaptador | limite de saída (relevante para `anthropic`) |
| `agent.llm.aliases.<nome>` | — | `{}` | `provider:modelo`, com temperatura opcional |
| `agent.llm.temperature` | `AGENT_LLM_TEMPERATURE` | `0.3` | temperatura padrão |
| `agent.engine.max-tool-rounds` | `AGENT_MAX_TOOL_ROUNDS` | `10` | teto de rodadas de tool por input do usuário |
| `agent.engine.parallel-tool-calls` | — | `false` | padrão pedido ao LLM |
| `agent.timezone` | `AGENT_TIMEZONE` | `America/Sao_Paulo` | fuso da system tool de data/hora |
| `agent.api-keys` | `AGENT_API_KEYS` | (obrigatória) | chaves aceitas no /v1, separadas por `,` |
| `agent.runs.expires-after` | `AGENT_RUN_EXPIRES` | `600s` | expiração de run em `requires_action` |
| `agent.assistants.persist` | `AGENT_ASSISTANTS_PERSIST` | `true` | `false` = assistants só em memória |
| `agent.data-dir` | `AGENT_DATA_DIR` | `./data` | `tools.json`, `assistants.json` (com `memory`; com `postgres`, só a importação inicial) |
| `agent.store.type` | `AGENT_STORE` | `memory` | `memory` ou `postgres` (D-27) |
| `agent.store.database-url` | `DATABASE_URL` | — | `postgresql://user:senha@host:porta/db` ou `jdbc:postgresql://...`; obrigatória com `postgres` |
| `agent.audit.retention` | `AGENT_AUDIT_RETENTION` | `90d` | idade máxima dos eventos de auditoria (D-28) |
| `server.port` | `PORT` | `8080` | porta HTTP; a Railway injeta `PORT` (Q-5) |

Exemplo:

```properties
agent.llm.default=openai:gpt-5.4-mini
agent.llm.providers.openai.type=openai-compatible
agent.llm.providers.openai.api-key=${OPENAI_API_KEY:}
agent.llm.providers.anthropic.type=anthropic
agent.llm.providers.anthropic.api-key=${ANTHROPIC_API_KEY:}
agent.llm.providers.gemini.type=gemini
agent.llm.providers.gemini.api-key=${GEMINI_API_KEY:}
agent.llm.providers.openrouter.type=openai-compatible
agent.llm.providers.openrouter.base-url=https://openrouter.ai/api/v1
agent.llm.providers.openrouter.api-key=${OPENROUTER_API_KEY:}
agent.llm.providers.xai.type=openai-compatible
agent.llm.providers.xai.base-url=https://api.x.ai/v1
agent.llm.providers.xai.api-key=${XAI_API_KEY:}
agent.llm.aliases.fast=openrouter:meta-llama/llama-3.3-70b-instruct:free
```

A propriedade atual `agent.llm.api-key=${LLM_API_KEY}` é substituída por `agent.llm.providers.<id>.api-key`. Node-RED (E2E) usa `ASSISTANTS_BASE_URL`, `ASSISTANTS_API_KEY` e `ASSISTANT_ID`.

## 7. Arquitetura e pacotes

A arquitetura tem quatro camadas: segurança, controllers (síncronos e /v1), motor (worker + `AgentRunner`) e integrações (provedores de LLM, tools, memória, persistência).

```
 cliente /v1 (Node-RED)                     front-web / testes
       | Authorization: Bearer                     |
       v                                           v
 +-- security (filtro /v1/**) ---------+   +-- api.sync (/chat, /tools, /threads) --+
 |  api.v1 controllers -> dto          |   |  ChatController, ToolController, ...   |
 |  RunService -> RunWorker (VT)       |   |                                        |
 +-----------------+-------------------+   +-------------------+--------------------+
                   |                                           |
                   +---------------------+---------------------+
                                         v
                       engine.AgentRunner.run(threadId, RunConfig, ctx)
                         |            |                    |
                         |            |                    +--> engine.SystemToolExecutor
                         |            +--> memory.ConversationStore
                         v
                   llm.ModelRouter (alias / provider:modelo / padrão)
                         |
                         v
                   llm.ProviderRegistry
                         |
       +-----------------+-----------------+------------------+
       v                 v                 v                  v
   openai-compatible  openai-compatible  anthropic          gemini
   (OpenAI, Grok)     (OpenRouter)       (Claude)           (Gemini)
```

Na Fase 8 o front-web passa a viver em `frontend/` e chega ao `api.sync` por um proxy de mesma origem (`/api`), que injeta a chave (D-16).

O `AgentRunner` é o centro: recebe a run do worker (ou a chamada síncrona), pede ao `ModelRouter` o provedor, chama o `ChatModel`, executa as system tools e devolve `ToolCallsOutcome` quando a tool é do cliente.

| Pacote (`ai.agent`) | Conteúdo |
| --- | --- |
| `config` | `AgentProperties` (`@ConfigurationProperties("agent")`), `ExecutorConfig` (virtual threads), `SchedulingConfig`, `Clock` como bean |
| `llm` | `ModelRouter`, `ProviderRegistry`, `LlmProvider` (interface: `chatModel()`, `parameters(RunConfig)`), `ResolvedModel` |
| `llm.provider` | `OpenAiCompatibleProvider`, `AnthropicProvider`, `GeminiProvider` — **únicos** arquivos com classes de fornecedor |
| `security` | `SecurityConfig`, `ApiKeyAuthFilter`, entry point de erro 401 no formato /v1 |
| `common` | `Ids` (prefixo + 24 alfanuméricos, `SecureRandom`) |
| `errors` | `ApiException` e subclasses, `ApiErrorAdvice` (formato pelo caminho) |
| `engine` | `AgentRunner`, `RunConfig`, `RunContext`, `RunOutcome` (sealed), `MessageMapper`, `SchemaConverter`, `SystemToolExecutor` |
| `memory` | `ConversationStore` (`ConcurrentHashMap`), `StoredMessage` |
| `tools` | `ToolDefinition`, `ToolRepository` (arquivo, escrita atômica), `ToolService` |
| `assistants` | `Assistant`, `AssistantRepository` (memória ou arquivo), `AssistantService` |
| `runs` | `Run`, `RunStatus`, `RequiredAction`, `LastError`, `RunService`, `RunWorker`, `RunExpirationJob`, `ThreadLocks` |
| `api.sync` | `ChatController`, `ThreadController`, `ToolController`, `ToolResultController`, `ModelController`, `SystemController` |
| `api.v1` | `AssistantsController`, `ThreadsController`, `MessagesController`, `RunsController`; `dto/` com records em snake_case |

## 8. Modelo de dados

### 8.1 StoredMessage (interno)

| Campo | Tipo | Observação |
| --- | --- | --- |
| `id` | String | `msg_...` |
| `threadId` | String | |
| `role` | enum | `USER`, `ASSISTANT`, `TOOL`, `SYSTEM` |
| `content` | String | texto (pode ser vazio quando há `toolCalls`) |
| `toolCalls` | `List<ToolCall>` | só `ASSISTANT`; `ToolCall = (id, name, argumentsJson)` |
| `toolCallId`, `toolName` | String | só `TOOL` |
| `turnId` | String | agrupa tool calls da mesma resposta do LLM |
| `runId` | String | nulo no contrato síncrono |
| `assistantId` | String | |
| `createdAt` | long | epoch em segundos |
| `metadata` | `Map<String,String>` | |
| `visible` | boolean | true só para USER/ASSISTANT com texto e sem `toolCalls` |

`argumentsJson` é guardado como string JSON exatamente como o LLM devolveu (`ToolExecutionRequest.arguments()`). Isso já é o `function.arguments` do /v1 e o `tool_input` (desserializado) do contrato síncrono.

### 8.2 Conversão para LangChain4j (MessageMapper)

| StoredMessage | ChatMessage |
| --- | --- |
| `USER` | `UserMessage.from(content)` |
| `ASSISTANT` sem `toolCalls` | `AiMessage.from(content)` |
| `ASSISTANT` com `toolCalls` | `AiMessage.from(List<ToolExecutionRequest>)` |
| `TOOL` | `ToolExecutionResultMessage.from(toolCallId, toolName, content)` |
| instructions | `SystemMessage.from(...)` sempre na posição 0, não gravada |

### 8.3 Thread, Assistant, ToolDefinition e Run

- **Thread:** `id`, `createdAt`, `metadata`, `List<StoredMessage> messages`, `List<Run> runs`.
- **Assistant:** `id`, `object = "assistant"`, `createdAt`, `name`, `description`, `model`, `instructions`, `tools` (só `type=function`), `metadata`, `temperature`, `topP`, `responseFormat` (`"auto"` ou `{type:"text"}`).
- **ToolDefinition:** `name`, `description`, `parameters` (`Map<String,Object>` = JSON Schema bruto), `strict`. Substitui `ToolParameters`/`ToolProperty`.
- **Run:** `id`, `object = "thread.run"`, `createdAt`, `threadId`, `assistantId`, `status`, `requiredAction`, `lastError {code, message}`, `expiresAt`, `startedAt`, `cancelledAt`, `failedAt`, `completedAt`, `incompleteDetails {reason}`, `model`, `instructions`, `tools`, `metadata`, `usage {prompt_tokens, completion_tokens, total_tokens}`, `temperature`, `topP`, `toolChoice`, `parallelToolCalls`. Internos: `pendingToolCallIds`, `cancelRequested` (volatile), `requiresActionSince`, `rounds`.

### 8.4 Tabelas no PostgreSQL (Fase 14)

`assistants`, `tools`, `threads`, `messages` (ordem por `seq`), `runs` e `audit_events`, criadas por Flyway (`V1__init.sql`). Cada objeto (o record de domínio) fica inteiro em `body` (`json`, que mantém a ordem das chaves do JSON Schema das tools); colunas próprias só para o que é filtrado ou ordenado. `metadata` e `detail` são `jsonb`. `messages` e `runs` têm FK para `threads` com cascade; `audit_events` não tem FK, para sobreviver à remoção da thread. Detalhes em `docs/features/017-postgres-persistencia.md`.

## 9. Motor do agente (AgentRunner)

### 9.1 Assinatura

`RunOutcome run(String threadId, RunConfig config, RunContext ctx)`, com `ctx = (runId nulo no síncrono, assistantId, Supplier<Boolean> cancelRequested)`.

`RunOutcome` é sealed: `MessageOutcome | ToolCallsOutcome | IncompleteOutcome | FailedOutcome | CancelledOutcome`.

### 9.2 Algoritmo

1. Carregar o histórico da thread; thread inexistente → `NotFoundException`.
2. Resolver o modelo com `ModelRouter` → (`LlmProvider`, modelo, temperatura).
3. Montar `messages = [SystemMessage(instructions)] + MessageMapper(histórico)`.
4. Montar `tools = config.tools` (via `SchemaConverter`) + system tools.
5. `rounds = 0`. Loop:
   1. Se `ctx.cancelRequested` → `CancelledOutcome`.
   2. `ChatRequest` com messages, toolSpecifications e `provider.parameters(config)`.
   3. `response = chatModel.chat(request)`; acumular `response.tokenUsage()`.
   4. Se `ctx.cancelRequested` → descartar a resposta e devolver `CancelledOutcome`.
   5. Sem `toolExecutionRequests`: gravar `ASSISTANT(texto)` e devolver `MessageOutcome`.
   6. Com `toolExecutionRequests`: gravar **um** `ASSISTANT` com todos os tool calls (mesmo `turnId`); id ausente → gerar `call_`.
      - Todos são system tools: executar cada uma, gravar `TOOL`, `rounds++`; se `rounds > max-tool-rounds`, gravar `ASSISTANT` com aviso e devolver `IncompleteOutcome("max_tool_rounds")`; senão voltar ao passo 1.
      - Há dynamic tools: executar as system tools do turno, gravar `TOOL` e devolver `ToolCallsOutcome` com os dinâmicos pendentes.

   `rounds` conta por input do usuário: na retomada após `submit_tool_outputs` ou `/tools/result`, a contagem continua a da run (campo `Run.rounds`) e só zera numa nova mensagem do usuário.

   Sem `instructions`, a `SystemMessage` é omitida.
6. Exceções do LLM:
   - `RateLimitException` → `FailedOutcome(rate_limit_exceeded)`
   - `TimeoutException` → `FailedOutcome(server_error, "timeout")`
   - demais (inclui `AuthenticationException`) → `FailedOutcome(server_error)`

   A mensagem nunca inclui chave de provedor.

### 9.3 Retomada após resultado de tool

Não há reconstrução especial: o resultado é gravado como `TOOL` e o runner é chamado de novo; o `MessageMapper` reproduz `[ai(tool_calls)] + [tool(result)]` e o LLM continua. O LLM só é reinvocado quando **todos** os tool calls do último turno têm resultado.

### 9.4 Uma tool por vez

O motor pede uma tool por vez ao provedor (seção 10.3). Como nem todo provedor garante isso, se vierem N calls:

- contrato síncrono: entrega um por resposta, sem reinvocar o LLM, até todos terem resultado;
- contrato /v1: expõe os N em `required_action` e exige os N no submit.

### 9.5 SchemaConverter

Converte JSON Schema genérico em `JsonObjectSchema`/`JsonSchemaElement`:

- `string` (+`enum`) → `JsonStringSchema` / `JsonEnumSchema`
- `integer`, `number`, `boolean` → `JsonIntegerSchema`, `JsonNumberSchema`, `JsonBooleanSchema`
- `array` (`items`) → `JsonArraySchema`
- `object` (`properties`, `required`, `additionalProperties`) → `JsonObjectSchema`
- `["x","null"]` / `anyOf` com null → elemento nullable (ou `JsonAnyOfSchema`)
- descrição preservada em todos os níveis; campo não suportado → `JsonRawSchema` do fragmento.

O `strict` por tool é guardado, mas só o adaptador `openai-compatible` o considera (R-2).

## 10. Provedores e roteamento de modelo

### 10.1 Adaptadores

| Tipo | Classe LangChain4j | Cobre |
| --- | --- | --- |
| `openai-compatible` | `OpenAiChatModel` + `baseUrl` | OpenAI, OpenRouter, Grok (xAI), Groq, DeepSeek, Ollama, vLLM |
| `anthropic` | `AnthropicChatModel` | Claude (API oficial) |
| `gemini` | `GoogleAiGeminiChatModel` | Gemini (API oficial) |

Um provedor compatível com OpenAI exige só configuração; um adaptador novo só é necessário para APIs fora desse formato. Há um único `ChatModel` por provedor; modelo, temperatura e demais parâmetros vão por requisição em `ChatRequestParameters`.

### 10.2 Resolução do campo `model` (D-11)

1. vazio → `agent.llm.default`.
2. igual a um alias → alvo do alias (provedor, modelo, temperatura).
3. prefixo antes do **primeiro** `:` igual a um id de provedor declarado → esse provedor; o resto é o nome do modelo (`openrouter:meta-llama/llama-3.3-70b-instruct:free` funciona). Provedor declarado sem chave → 400 `Provider '<id>' is not configured.`
4. caso contrário → provedor padrão, com a string inteira como nome do modelo.

O assistant e a run guardam o `model` como recebido; a resolução acontece a cada run. Se o provedor deixar de estar disponível entre o cadastro e a run, a run vai para `failed` com `last_error {code: "invalid_model"}`.

**Precedência de temperatura e `top_p`:** run → assistant → alias → `agent.llm.temperature`. A mesma ordem vale para o modelo (run → assistant → `agent.llm.default`).

### 10.3 Tradução de parâmetros

| Recurso | `openai-compatible` | `anthropic` | `gemini` |
| --- | --- | --- | --- |
| Uma tool por vez | `parallelToolCalls=false` | `disableParallelToolUse=true` | sem flag; fallback da seção 9.4 |
| `tool_choice` | `ToolChoice` | `ToolChoice` / `toolChoiceName` | configuração de tool do adaptador |
| `strict` | `strictTools` global (padrão `false`) | ignorado | ignorado |
| Id de tool call | devolvido pelo LLM | devolvido pelo LLM | pode faltar → gerar `call_` |
| `max-tokens` | opcional | definido no provedor | opcional |

## 11. Contrato síncrono (/chat, /tools, /threads)

Usado pelo front-web e pelos testes. Exige `Authorization: Bearer <chave>` em todas as rotas, exceto `GET /health` (D-12). JSON em snake_case.

**Health check do LLM (easter egg, D-14).** Fora do README de propósito.

| Chamada | Resposta |
| --- | --- |
| `GET /ai/joke` | 200 `{"adjective","content","joke","model","latency_ms"}` com os dois termos sorteados |
| `POST /ai/joke {adjective?, content?}` | idem; campos ausentes ou vazios são sorteados; acima de 100 caracteres → 400 |

`model` é o nome devolvido pelo provedor; `latency_ms` mede só a chamada ao LLM. Falha do LLM → 429 / 502 / 504 (seção 14).

| Chamada | Resposta |
| --- | --- |
| `POST /threads` | 200 `{"conversation_id":"thread_..."}` |
| `GET /threads` | 200 `["thread_...", ...]` |
| `GET /threads/summaries` | 200 `[{conversation_id, created_at, assistant_id, title, message_count, last_activity_at}]`, mais recente primeiro (D-23) |
| `GET /threads/{id}/history` | 200 `[StoredMessage visível + tool_input]` \| 404 |
| `DELETE /threads/{id}` | 200 `{"message":"Thread deleted"}` \| 404 |
| `POST /chat {conversation_id, prompt, assistant_id?}` | ver abaixo (`conversationId` antigo → 400); `assistant_id` desconhecido → 404 (D-22) |
| `POST /tools/result {conversation_id, tool_name, tool_output, tool_call_id?}` | ver abaixo |
| `GET /tools`, `POST /tools`, `GET/PUT/DELETE /tools/{name}` | catálogo com `kind`; CRUD de dynamic tools (persistido em `data/tools.json`, seed fictício `get_weather`, `get_order_status`, `list_orders`) |
| `POST /tools/generate {description, model?}` | 200 `{name, description, parameters}` gerados pelo modelo e validados, sem gravar; `description` inválida ou modelo que não resolve → 400; resposta inválida duas vezes → 502 (D-26) |
| `GET /audit/events?thread_id&run_id&assistant_id&type&since&limit` | 200 `[AuditEvent]`, mais novo primeiro; `limit` padrão 50, máximo 500 (D-28) |
| `POST /chat` ou `POST /tools/result` com `stream: true` | 200 `text/event-stream` com `delta`, e no fim um `message`, `tool_call` ou `error`; nada é enviado antes do primeiro evento, então erros antes dele (validação, 404, run ativa, erro do modelo antes de qualquer texto) saem em JSON como sem streaming (D-29) |
| `GET/PUT /system-prompt` (`{"system_prompt"}`), `GET/PUT /model` (`{"model"}`) | configuração global do `/chat`, em memória até o reinício |
| `GET /models` | 200 `["<padrão>", "<alias>", "<provedor:modelo>", ...]` sem duplicatas, para o seletor do front (D-17, Fase 8) |

Com `assistant_id` (D-22), a mensagem usa modelo, instructions, tools, `temperature` e `top_p` do assistant + system tools, e `/tools/result` segue com o assistant do turno que pediu a tool. Sem `assistant_id`, usa o catálogo global `/tools` + system tools, o prompt de `/system-prompt` e o modelo de `/model`. Chamadas síncronas pegam o mesmo lock por thread do /v1 (D-9).

Regras de `/tools/result`:

- `tool_output` `""` é válido; null ou ausente → 400.
- `tool_call_id` ausente → usa o pendente mais antigo; não pendente → 409.
- Conversa inexistente → 404 sem chamar o LLM.

Resposta 200 de `/chat` e `/tools/result`:

```json
{"type":"message","content":"...","metadata":{"latency_ms":0,"total_tokens":0,"model":"..."}}
{"type":"tool_call","tool":"get_order_status","tool_input":{"order_id":"A-1001"},"tool_call_id":"call_..."}
```

Mapeamento de `RunOutcome` no síncrono: `MessageOutcome` → `message`; `ToolCallsOutcome` → `tool_call` (um por resposta, 9.4); `IncompleteOutcome` → `message` com o aviso gravado; `FailedOutcome` → erro 502 (`server_error`), 504 (`timeout`) ou 429 (`rate_limit_exceeded`).

## 12. Contrato /v1

### 12.1 Regras gerais

- Todas as rotas `/v1/**` passam pelo filtro de API key.
- JSON snake_case; campos nulos **são** serializados como `null` (`@JsonInclude(ALWAYS)` nos DTOs v1).
- Campos desconhecidos no request ignorados; headers extras de versão/beta ignorados (D-3).
- Datas em epoch segundos (long).
- Listas: `{"object":"list","data":[...],"first_id","last_id","has_more"}`; parâmetros `limit` (1–100, padrão 20), `order` (`desc` padrão \| `asc`), `after`, `before`.

### 12.2 Autenticação

Header `Authorization: Bearer <key>`, com `key` em `agent.api-keys`. Falha → 401:

```json
{"error":{"message":"Incorrect API key provided: sk-lo***xyz",
          "type":"invalid_request_error","param":null,"code":"invalid_api_key"}}
```

### 12.3 Assistants

| Chamada | Comportamento |
| --- | --- |
| `POST /v1/assistants` | cria; aceita JSON exportado como está; novo id gerado |
| `GET /v1/assistants` | lista paginada |
| `GET /v1/assistants/{id}` | |
| `POST /v1/assistants/{id}` | atualiza (merge parcial) |
| `DELETE /v1/assistants/{id}` | `{"id","object":"assistant.deleted","deleted":true}` |

- `id`, `object`, `created_at` do request são ignorados.
- Tool `code_interpreter` ou `file_search` → 400 `Tool type '<tipo>' is not supported.`; `retrieval` → ignorada.
- `response_format` diferente de `"auto"`/`{type:"text"}` → aceito e ignorado.
- `model` validado pelas regras da seção 10.2.
- Assistant é autocontido: usa só as tools dele + system tools, nunca o catálogo global `/tools`.
- Inexistente → 404 `No assistant found with id '<id>'.`

### 12.4 Threads

- `POST /v1/threads {messages?, metadata?}` → `{"id":"thread_...","object":"thread","created_at":...,"metadata":{}}`
- `GET /v1/threads/{id}`, `POST /v1/threads/{id} {metadata}`
- `DELETE /v1/threads/{id}` → `{"id","object":"thread.deleted","deleted":true}`
- Inexistente → 404 `No thread found with id '<id>'.`

### 12.5 Messages

- `POST /v1/threads/{id}/messages {role:"user"|"assistant", content, metadata?}`; `content` é string ou `[{"type":"text","text":"..."}]`.
  - partes `image_*` ou `attachments` não vazios → 400.
  - run ativa → 400 `Can't add messages to thread_x while a run run_y is active.`
- `GET /v1/threads/{id}/messages?limit&order&after&before&run_id`
- `GET /v1/threads/{id}/messages/{msg_id}`

Só mensagens visíveis aparecem (8.1). Objeto:

```json
{"id":"msg_...","object":"thread.message","created_at":0,
 "thread_id":"thread_...","role":"assistant",
 "content":[{"type":"text","text":{"value":"...","annotations":[]}}],
 "assistant_id":"asst_...","run_id":"run_...",
 "attachments":[],"metadata":{}}
```

### 12.6 Runs

`POST /v1/threads/{id}/runs` com `assistant_id` (obrigatório), `model?`, `instructions?`, `additional_instructions?`, `additional_messages?`, `tools?`, `tool_choice?`, `parallel_tool_calls?`, `temperature?`, `top_p?`, `metadata?`, `stream?`:

- `stream:true` → 400 `Streaming is not supported.`
- outra run ativa → 400 `Thread thread_x already has an active run run_y.`
- instructions efetivas = `(instructions ?? assistant.instructions) + "\n\n" + additional_instructions` (se houver).
- `additional_messages` gravadas na thread antes da run.
- responde 200 com status `queued` e agenda o `RunWorker`.

Demais rotas:

- `POST /v1/threads/runs {assistant_id, thread:{messages, metadata}, ...}` cria thread e run.
- `GET /v1/threads/{id}/runs` (lista paginada, `desc`) e `GET /v1/threads/{id}/runs/{run_id}`.
- `POST .../submit_tool_outputs {"tool_outputs":[{"tool_call_id":"call_...","output":"..."}]}`
  - status ≠ `requires_action` → 400 `Runs in status "<status>" do not accept tool outputs.`
  - conjunto de ids ≠ pendentes → 400 `Expected tool outputs for call ids [..], got [..].`
  - `output` null → 400; `""` é válido.
  - grava `TOOL`, status → `queued`, reagenda o worker e responde o run (200).
- `POST .../cancel`
  - não terminal → `cancelling` (e `cancelled` quando o worker parar); 200.
  - sem worker rodando (`queued` sem início ou `requires_action`) → direto para `cancelled`.
  - terminal → 400 `Cannot cancel run with status '<status>'.`
  - tool calls pendentes recebem `TOOL` `"Tool call cancelled."` no histórico.
- Run inexistente → 404 `No run found with id '<run_id>'.`

`required_action` (status `requires_action`), com `arguments` sempre string JSON:

```json
{"type":"submit_tool_outputs",
 "submit_tool_outputs":{"tool_calls":[
   {"id":"call_...","type":"function",
    "function":{"name":"get_order_status","arguments":"{\"order_id\":\"A-1001\"}"}}]}}
```

## 13. Máquina de estados da run

```
               create / submit_tool_outputs
                         |
                         v
          +---------> queued --worker--> in_progress --+--> completed
          |                                  |         +--> failed     (last_error)
          |                                  |         +--> incomplete (max_tool_rounds)
          |                                  v
          +---- submit_tool_outputs --- requires_action --(expires-after)--> expired

          qualquer ativo --cancel--> cancelling --(worker parou)--> cancelled
```

Todas as transições acontecem sob `ThreadLocks.get(threadId)`.

| De | Evento | Para | Efeito |
| --- | --- | --- | --- |
| (novo) | `POST /runs` | `queued` | `expires_at = now + expires-after` |
| `queued` | worker inicia | `in_progress` | `started_at` (1ª vez) |
| `in_progress` | `MessageOutcome` | `completed` | `completed_at`, `usage` |
| `in_progress` | `ToolCallsOutcome` | `requires_action` | `required_action`, pendentes |
| `in_progress` | `IncompleteOutcome` | `incomplete` | `incomplete_details.reason` |
| `in_progress` | `FailedOutcome` | `failed` | `failed_at`, `last_error` |
| `requires_action` | submit válido | `queued` | `required_action = null`; reagenda |
| `requires_action` | job: `now > since + expires-after` | `expired` | pendentes recebem `TOOL` "expired" |
| `queued` / `requires_action` | cancel | `cancelled` | `cancelled_at` |
| `in_progress` | cancel | `cancelling` | `cancelRequested = true` |
| `cancelling` | worker retorna | `cancelled` | resposta do LLM descartada |

**Worker.** Roda num `ExecutorService` de virtual threads (um `Runnable` por etapa). O lock **não** é segurado durante a chamada ao LLM: o worker pega o lock para ler o estado, solta, chama o `AgentRunner` e pega o lock de novo para gravar o resultado (checando `cancelRequested`). Exceção não tratada → `failed` (`server_error`), nunca run presa em `in_progress`. Ao iniciar, o worker relê o status sob o lock e encerra sem fazer nada se a run não estiver mais `queued` (ex.: cancelada antes de começar).

**RunExpirationJob.** `@Scheduled(fixedDelay = 30_000)` varre runs em `requires_action`; `Clock` injetável para teste.

## 14. Erros

### 14.1 Exceções de domínio

| Exceção | HTTP | `type` /v1 | `code` |
| --- | --- | --- | --- |
| `ValidationException` | 400 | `invalid_request_error` | `invalid_request` |
| `ActiveRunException` | 400 | `invalid_request_error` | `null` |
| `NotFoundException` | 404 | `invalid_request_error` | `not_found` |
| `ConflictException` | 409 | `invalid_request_error` | `conflict` |
| `AuthException` | 401 | `invalid_request_error` | `invalid_api_key` |
| (método HTTP não suportado) | 405 | `invalid_request_error` | `method_not_allowed` |
| `LlmUpstreamException` | 502 | `server_error` | `server_error` |
| `LlmTimeoutException` | 504 | `server_error` | `timeout` |
| `LlmRateLimitException` | 429 | `rate_limit_error` | `rate_limit_exceeded` |
| qualquer outra | 500 | `server_error` | `server_error` |

### 14.2 Serialização (D-13)

- **/v1** (`ApiErrorAdvice`, quando o caminho começa com `/v1/`): `{"error":{"message","type","param","code"}}`
- **demais rotas** (mesmo `ApiErrorAdvice`): `{"error":{"message","code"}}`

Também tratados: `HttpMessageNotReadableException` → 400; `MethodArgumentNotValidException` → 400; `HttpRequestMethodNotSupportedException` → 405; `NoResourceFoundException` → 404 no formato do prefixo da rota (nunca HTML). O 401 do filtro é escrito no formato /v1. `server.error.whitelabel.enabled=false`.

### 14.3 Erros do LLM dentro de runs

Não viram resposta HTTP de erro: a run vai para `failed` com `last_error {code: "server_error" | "rate_limit_exceeded", message}` e os GETs continuam 200.

## 15. Testes

### 15.1 LLM falso

`FakeChatModel implements ChatModel`: fila de respostas roteirizadas (`AiMessage` com texto, `AiMessage` com `ToolExecutionRequest`, exceção). Registra os `ChatRequest` recebidos para asserts. Registrado como provedor `fake` via `@TestConfiguration`. Nenhum teste acessa rede.

### 15.2 Mocks fictícios (`src/test/resources/mocks/`)

| Assistant mock | Tools | Padrão exercitado |
| --- | --- | --- |
| `orders-support` | `get_order_status(order_id)`; `list_orders(start_time, end_time, status?)` | arg obrigatório; opcional null encadeado com data |
| `weather` | `get_weather(city, unit?)` | enum + opcional |
| `flaky` | `flaky_tool()` | output vazio / mensagem de erro |

### 15.3 Cenários (MockMvc, simulando C1–C8 com polling)

| ID | Cenário |
| --- | --- |
| T-01 | Caminho feliz com `get_order_status` até `completed` + C6 |
| T-02 | Encadeamento: system tool executada no servidor + `list_orders` visível |
| T-03 | Run ativa → C2 400 → C7 → C8 → retry C2 200 |
| T-04 | Submit com `tool_call_id` errado → 400 |
| T-05 | Auth: sem header, chave errada → 401 |
| T-06 | `expired` com `Clock` avançado |
| T-07 | `failed` por exceção do LLM; GETs continuam 200 |
| T-08 | Dois tool calls no mesmo turno: /v1 expõe os dois; síncrono entrega um por vez e só reinvoca após o segundo |
| T-09 | `max-tool-rounds` → `incomplete` |
| T-10 | Cadastro a partir de export: id/object/created_at descartados |
| T-11 | `code_interpreter` / `file_search` → 400; `retrieval` ignorada |
| T-12 | `stream:true` → 400; rota /v1 inexistente → 404 JSON |
| T-13 | Contrato síncrono: `/chat` + `/tools/result` até `message`; 404 de conversa; `tool_output ""` aceito; `tool_call_id` repetido → 409 |
| T-14 | Persistência de tools: recria o contexto e `GET /tools` mantém os dados |
| T-15 | Roteamento de modelo: alias, `provider:modelo`, `...:free`, nome puro, provedor sem chave → 400 |
| T-16 | Tradução de parâmetros por adaptador (unitário, sem rede): uma tool por vez, `tool_choice`, `strict` |
| T-17 | Tool call sem id (estilo Gemini) recebe `call_` gerado |

### 15.4 Teste de contrato e de isolamento

Fixtures JSON versionadas em `src/test/resources/contract/`: assistant, thread, message, run (cada status), list, error. Cada resposta é validada campo a campo: presença, tipo, prefixo e tamanho de ids, `arguments` como string.

Teste de isolamento de fornecedor (D-6): varre `src/main/java` e falha se algum arquivo fora de `llm/provider/` importar `dev.langchain4j.model.openai`, `dev.langchain4j.model.anthropic` ou `dev.langchain4j.model.googleai`.

### 15.5 E2E Node-RED (`e2e/node-red/`)

`docker-compose.e2e.yml` com o backend (imagem bootJar) + `nodered/node-red`. Flows fictícios `orders-flow.json`, `weather-flow.json` e `retry-flow.json` lendo `ASSISTANTS_BASE_URL`, `ASSISTANTS_API_KEY` e `ASSISTANT_ID`. `setup.sh` cadastra os assistants mock, captura os ids e injeta no Node-RED. Os flows podem ser os mesmos do projeto Python (contrato idêntico).

## 16. Critérios de aceite globais

| ID | Critério |
| --- | --- |
| CA-01 | Um `flows.json` fictício escrito para /v1 roda contra o backend com diff contendo só base URL, variável da chave e `assistant_id` |
| CA-02 | Assistant cadastrado de um export recebe id novo `asst_` + 24 |
| CA-03 | `function.arguments` é string JSON; `data[0].content[0].text.value` traz a resposta final; `first_id` e `data[0].thread_id` existem em `GET /runs` |
| CA-04 | Mensagem com run ativa → 400; cancel → `cancelled`; retry → 200 |
| CA-05 | Sem chave ou chave inválida → 401 `invalid_api_key`; chaves de provedor ausentes de respostas e logs |
| CA-06 | Run em `requires_action` além de `expires-after` → `expired` |
| CA-07 | Chave de provedor inválida → run `failed` com `last_error`; GETs 200 |
| CA-08 | Headers extras não alteram o resultado |
| CA-09 | `./gradlew test` passa sem rede; E2E passa com `docker compose -f docker-compose.e2e.yml up` |
| CA-10 | Teste de isolamento de fornecedor (15.4) passa |
| CA-11 | Contrato síncrono: ciclo `/chat` → `tool_call` → `/tools/result` → `message` funciona pelo front-web |
| CA-12 | O mesmo assistant mock completa T-01 trocando só o `model` entre um provedor `openai-compatible`, `anthropic` e `gemini` (smoke manual com chaves reais) |
| CA-13 | `docker compose up --build` na raiz sobe backend e frontend; o ciclo `/chat` → `tool_call` → `/tools/result` funciona pelo front sem a chave no navegador |
| CA-14 | Um flow no Node-RED 5 do projeto separado completa C1–C8 contra o backend pela rede Docker compartilhada, trocando só base URL, chave e `assistant_id` |
| CA-15 | Um assistant cadastrado por `POST /v1/assistants` aparece no front com todas as informações e continua lá depois de `docker compose restart backend` |
| CA-16 | Mensagens com assistants diferentes respondem cada uma com o prompt e as tools do seu assistant, inclusive na mesma thread, e o menu de threads do front as agrupa pelo último assistant, junto com as criadas pelo Node-RED |
| CA-17 | Com `declared`, um assistant que declara só `calculate` responde "quanto é 15% de 1.250 mais 32?" com 219,5 e não recebe `get_current_datetime`; um assistant sem declarações não recebe system tools |
| CA-18 | No front, gerar uma tool a partir de "consulta o status de um pedido pelo número", adicioná-la a um assistant e salvar; "qual o status do pedido A-1001?" leva a um `tool_call` dessa tool com `A-1001` no parâmetro gerado |
| CA-19 | Com `AGENT_STORE=postgres` e o backend recriado sem volume, assistants, tools e uma conversa do front continuam, uma run do Node-RED em `requires_action` completa e `GET /audit/events` mostra latência e tokens das chamadas ao modelo |
| CA-20 | Pelo stack do compose (com o nginx), uma resposta longa mostra as primeiras palavras antes do fim da geração, termina igual ao histórico e tem `ttft_ms` menor que `latency_ms` no debug e na auditoria |

## 17. Plano de entrega

As fases seguem a ordem de dependência: cada uma só começa quando a anterior está com os critérios de aceite passando. Cada fase vira uma change do OpenSpec.

1. **Fundação** (RF-F01 a RF-F07): base limpa, erros padronizados e bugs conhecidos corrigidos.
1b. **Health check do LLM** (RF-H01 a RF-H03): `/ai/joke` como easter egg com dicionário; RF-H04 entra com a Fase 5.
2. **Provedores de LLM** (RF-L01 a RF-L05): registro, adaptadores, roteamento e tradução de parâmetros.
3. **Tools** (RF-T01 a RF-T04): o schema completo é pré-requisito do motor.
4. **Motor do agente e contrato síncrono** (RF-M01 a RF-M07, RF-C01 a RF-C03): equivale ao PRD 001; o `FakeChatModel` (RF-Q01) entra aqui.
5. **Segurança** (RF-S01 a RF-S04): todo endpoint /v1 já nasce protegido; `/ai/**` também (RF-H04).
6. **API /v1** (RF-V01 a RF-V07): equivale ao PRD 002; as runs são a parte mais trabalhosa.
7. **Testes e entrega** (RF-Q02 a RF-Q04): contrato, E2E, container e README final com guia de migração em 4 passos (cadastrar assistant, trocar URL, trocar variável da chave, trocar `assistant_id`).
8. **Frontend e monorepo** (RF-W01 a RF-W07): backend em `backend/`, playground em `frontend/` com proxy que injeta a chave, `GET /models`, compose e CI dos dois.
9. **Node-RED 5 e integração** (RF-N01 a RF-N05): E2E no Node-RED 5; compose de integração com rede de nome fixo; projeto Node-RED separado, só com dados e instruções.
10. **Assistants no front** (RF-A01 a RF-A09): teste de ida e volta do `assistants.json`, volume na Railway, dropdown e CRUD no front via `/v1`.
11. **Chat por assistant** (RF-P01 a RF-P09): `assistant_id` por mensagem no `/chat`, como uma run; resumo e menu de threads no front.
12. **System tools** (RF-K01 a RF-K09): opt-in por assistant e as tools `calculate`, `date_calc` e `convert_timezone`.
13. **Gerador de tools** (RF-G01 a RF-G09): `POST /tools/generate` com o modelo atual e o botão **Generate** na sidebar e no editor de assistant.
14. **PostgreSQL e auditoria** (RF-B01 a RF-B10): tudo no Postgres (`AGENT_STORE=postgres`), importação dos arquivos, retomada depois do restart e `GET /audit/events`.
15. **Streaming** (RF-E01 a RF-E10): SSE no `/chat` e no `/tools/result`, `ttft_ms`, proxy sem buffer e texto conforme chega no front.

**Caminho crítico:** Fundação → Provedores → `StoredMessage`/`ConversationStore` → `AgentRunner` → Runs (`RunService`, `RunWorker`, `ThreadLocks`) → submit/cancel/expiração → T-01..T-17.

**Tarefas imediatas:**

- [ ] Colocar `.env` no `.gitignore`
- [ ] Corrigir o `@DeleteMapping` do `ThreadController`
- [ ] 404 no `MemoryService.getHistory` e fim da criação implícita em `addMessage`
- [x] Criar o tratador de erros (hoje `ApiErrorAdvice`) e desligar o whitelabel
- [ ] Atualizar o README

## 18. Riscos e questões em aberto

O maior risco é a máquina de estados das runs sob concorrência; o segundo é a diferença de comportamento entre provedores.

| ID | Risco | Impacto | Mitigação |
| --- | --- | --- | --- |
| R-1 | Concorrência nas runs (duas runs na mesma thread, estado inconsistente) | Alto | Lock por thread, transições atômicas, testes com LLM falso e chamadas paralelas |
| R-2 | `strictTools` é global no `OpenAiChatModel`; schemas com opcional null (`list_orders`) exigem `strict=false` | Médio | Padrão global `false`; validar com o modelo real |
| R-3 | Jackson 2 (LangChain4j) e Jackson 3 (Boot 4) no mesmo classpath | Médio | DTOs e `ObjectMapper` da aplicação em Jackson 3; conversor de tools baseado em `Map`; se houver atrito, `langchain4j-jackson3` |
| R-4 | Cancel não interrompe a chamada HTTP ao LLM | Baixo | Marcar a flag e descartar o resultado; latência de cancel ≤ timeout |
| R-5 | Estado em memória: restart perde threads e runs (cliente recebe 404) | Baixo | Documentado (RNF-14) |
| R-6 | Modelos gratuitos do OpenRouter e o Gemini podem ignorar o pedido de uma tool por vez ou não suportar tools | Médio | Fallback da seção 9.4; validar o modelo padrão antes do E2E |
| R-7 | Anthropic com extended thinking exige devolver os blocos de thinking junto com tool calls; `StoredMessage` não os guarda | Médio | Thinking desligado nesta versão (fora do escopo) |
| R-8 | Gemini aceita um subconjunto menor de JSON Schema (`anyOf`, nullable, `additionalProperties`) | Médio | Spike antes da Fase 3; ajuste do `SchemaConverter` por adaptador se necessário |
| R-9 | Mapeamento de exceções (`RateLimitException`, `TimeoutException`) pode não ser uniforme entre adaptadores | Médio | Teste de spike por adaptador na Fase 2 |
| R-10 | Mudanças de API do LangChain4j (módulos ainda em beta) | Baixo | Versões fixadas pelo BOM; upgrades com testes de regressão |
| R-11 | O proxy do front injeta a chave: quem acessa o front usa a API | Alto | Não publicar o front sem proteção (Q-12); documentar no README |
| R-12 | Mover o Java para `backend/` quebra caminhos (CI, Docker, E2E, links de docs) | Médio | `git mv`, checagem de links, E2E completo e CI na verificação da Fase 8 |
| R-13 | A pasta do Node-RED de integração fica fora do repositório; flows podem se perder | Médio | README orienta versionar `node-red-data/` ou fazer backup do `flows.json`, sem `flows_cred.json` |
| R-14 | O front passa a exibir e alterar os assistants; quem acessa o front lê os prompts e pode mudar ou apagar assistants usados por flows | Alto | Basic auth antes de expor o front (Q-12); dados reais com `persist=false` (D-4) |
| R-15 | Com o chat usando o assistant de cada mensagem, editar um assistant no front muda as respostas dos flows que usam o mesmo assistant | Médio | Basic auth (Q-12); o editor mostra o id do assistant |
| R-16 | Trocar para `system-mode=declared` tira `get_current_datetime` dos assistants que não a declaram, inclusive de flows do Node-RED | Médio | Padrão `all`; README com o passo de migração |
| R-17 | Cada geração de tool é uma chamada paga ao modelo, aberta a quem acessa o front | Baixo | Mesma autenticação da API; descrição até 2.000 caracteres; no máximo duas chamadas por geração |
| R-18 | O banco guarda conversas, prompts e auditoria; credencial vazada ou porta exposta vaza tudo | Alto | Porta não publicada no compose; rede privada na Railway; `DATABASE_URL` nunca logada com senha; auditoria sem conteúdo de mensagem e sem a chave |
| R-19 | Proxies no caminho seguram os eventos SSE ou cortam conexões longas | Médio | `X-Accel-Buffering: no`; buffering desligado e `proxy_read_timeout` acima do timeout do modelo no nginx; CA-20 testado pelo nginx; interruptor no front |

**Questões em aberto:**

- [x] Decisões propostas confirmadas (D-8, D-11, D-12, D-13)
- [x] Q-1: o front-web fica no contrato síncrono (decidido em 2026-10-26); o /v1 atende clientes da API de Assistants
- [x] Q-2: assistants em disco por padrão (`agent.assistants.persist=true`); `false` para dados reais (decidido em 2026-10-26)
- [x] Q-3: sim, toda rota exige API key, exceto `GET /health` e `OPTIONS` (decidido em 2026-10-26)
- [x] Q-4: o CI (GitHub Actions) roda só `./gradlew test`; o E2E com Node-RED roda localmente com `docker compose -f docker-compose.e2e.yml up --build --exit-code-from e2e-runner`, com LLM mock (decidido em 2026-10-26)
- [x] Q-5: porta 8080, ou a `PORT` injetada pela plataforma (Railway); os flows leem a base URL de variável, então a porta não fica fixa neles (decidido em 2026-10-26)
- [x] Q-6: `max-tool-rounds` = 10 e `expires-after` = 600 s (10 minutos), configuráveis por `AGENT_MAX_TOOL_ROUNDS` e `AGENT_RUN_EXPIRES` (decidido em 2026-10-26)
- [x] Q-7: persistência em PostgreSQL para assistants, tools, threads, mensagens, runs e auditoria, com `memory` como padrão; Redis só com várias réplicas; pgvector na fase de RAG (decidido em 2026-10-28, D-27)
- [x] Q-8: com `agent.api-keys` vazio a aplicação sobe, loga WARN e responde 401 nas rotas protegidas (decidido em 2026-10-26)
- [x] Q-10: o contrato síncrono e o /v1 compartilham as mesmas threads, num único `ConversationStore` (decidido em 2026-10-26; lock compartilhado na Fase 6)
- [x] Q-11: o CI do front roda `tsc --noEmit`, Vitest (cliente da API e mapeadores) e build, e confere que a chave não está no bundle (decidido em 2026-10-26)
- [x] Q-12: basic auth opcional no nginx do front (`FRONTEND_USER`/`FRONTEND_PASSWORD`), obrigatório na prática antes de expor o front (decidido em 2026-10-26)
- [x] Q-13: Tailwind 4 instalado no build do Vite; fonte no build; o front roda sem internet (decidido em 2026-10-26)
- [x] Q-14: um `.env` na raiz para backend, frontend e composes; o backend importa `../.env` e depois `.env` (decidido em 2026-10-26)

## 19. Rastreabilidade PRD → SPEC

| PRD | Requisito | SPEC |
| --- | --- | --- |
| 001 | RF-01 reinvocar após resultado | 9.3, 11, RF-M03, RF-C02 |
| 001 | RF-02 persistir argumentos | 8.1 (`argumentsJson`), RF-M02 |
| 001 | RF-03 uma tool por vez | 9.4, 10.3, RF-M06 |
| 001 | RF-04 system tools no servidor | 9.2, RF-T04 |
| 001 | RF-05 tools persistidas | 8.3, RF-T03, RNF-12 |
| 001 | RF-06 conversa inexistente 404 | 9.2, 11, RF-F03 |
| 001 | RF-07 erros padronizados | 14, RF-F04 |
| 001 | RF-08 limites | 6, 9.2, RF-M04, RNF-10 |
| 001 | RF-09 mocks genéricos | D-4, 15.2 |
| 002 | RF-01 autenticação | 12.2, RF-S01 a RF-S04 |
| 002 | RF-02 assistants | 8.3, 12.3, RF-V01 |
| 002 | RF-03 model | 10, RF-L03, RF-V02 |
| 002 | RF-04 threads e mensagens | 12.4, 12.5, RF-V03 |
| 002 | RF-05 runs | 12.6, 13, RF-V04 a RF-V07 |
| 002 | RF-06 integração com o motor | 9.1, 13 (worker) |
| 002 | RF-07 erros /v1 | 14 |
| 002 | RF-08 testes | 15 |
| 002 | RF-09 documentação | 17 (fase 7), RF-F05 |
| — | Playground web (front-web do projeto Python) | Q-1, D-15 a D-17, 4 (Fase 8), RF-W01 a RF-W07 |
| 002 | RF-08 testes (E2E Node-RED) e integração real | 15.5, D-18, D-19, 4 (Fase 9), RF-N01 a RF-N05 |
| 002 | RF-02 assistants (armazenamento e consulta pelo front) | 12.3, D-20, D-21, 4 (Fase 10), RF-A01 a RF-A09 |
| — | Playground: chat por assistant e menu de threads | 11, D-22, D-23, 4 (Fase 11), RF-P01 a RF-P09 |
| — | System tools opt-in e novas tools | D-24, D-25, 4 (Fase 12), RF-K01 a RF-K09 |
| — | Gerador de tools | D-26, 4 (Fase 13), §11, RF-G01 a RF-G09 |
| — | Persistência no PostgreSQL e auditoria | D-27, D-28, Q-7, 4 (Fase 14), §6, §8.4, §11, RF-B01 a RF-B10 |
| — | Streaming das respostas | D-29, 4 (Fase 15), §11, RF-E01 a RF-E10 |
