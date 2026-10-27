# Check-list — AgentCore

Painel único do que falta fazer: ordem, cronograma, features, specs, código e critérios de aceite.
Atualize as caixas conforme as changes do OpenSpec forem aplicadas e arquivadas.

**Fonte de verdade**

| O quê | Onde |
| --- | --- |
| Plano completo (requisitos, contratos, decisões) | [`docs/prds/agentcore-master-spec.md`](../prds/agentcore-master-spec.md) |
| Detalhe de cada feature | `docs/features/00X-*.md` (links abaixo) |
| Comportamento já implementado | [`openspec/specs/`](../../openspec/specs/) |
| Changes em andamento / arquivadas | [`openspec/changes/`](../../openspec/changes/) · [`archive/`](../../openspec/changes/archive/) |

**Ciclo de cada feature:** `/opsx:propose <change>` → revisar artefatos → `/opsx:apply` → testes verdes → `/opsx:archive` → commit.

---

## 1. Visão geral

| # | Feature | Change OpenSpec | Depende de | Esforço | Status |
| --- | --- | --- | --- | --- | --- |
| 001 | [Fundação](001-fundacao.md) | `foundation-fixes` | — | 1 d | ✅ arquivada em 2026-10-25 |
| 010 | [Health check `/ai/joke` (easter egg)](010-joke-easter-egg.md) | `joke-easter-egg` | 001 | 0,5 d | ✅ arquivada em 2026-10-26 |
| 002 | [Provedores de LLM](002-provedores-llm.md) | `multi-provider-llm` | 001 | 3 d | ✅ arquivada em 2026-10-26 |
| 003 | [Tools](003-tools.md) | `tool-schema-crud` | 001 | 2 d | ✅ arquivada em 2026-10-26 |
| 004 | [Motor do agente](004-motor-agente.md) | `agent-engine` | 002, 003 | 4 d | ✅ arquivada em 2026-10-26 |
| 005 | [Contrato síncrono](005-contrato-sincrono.md) | `sync-chat-api` | 004 | 2 d | ✅ arquivada em 2026-10-26 |
| 006 | [Segurança da API](006-seguranca.md) | `api-key-security` | 001 | 1,5 d | ✅ arquivada em 2026-10-26 |
| 007 | [/v1 assistants, threads, messages](007-v1-assistants-threads-messages.md) | `v1-assistants-threads` | 002, 004, 006 | 3 d | ✅ arquivada em 2026-10-26 |
| 008 | [/v1 runs](008-v1-runs.md) | `v1-runs` | 004, 007 | 5 d | ✅ arquivada em 2026-10-26 |
| 009 | [Testes, E2E e entrega](009-testes-e-entrega.md) | `contract-e2e-delivery` | 008 | 3 d | ✅ arquivada em 2026-10-26 (CA-12 pendente) |
| 011 | [Frontend e monorepo](011-frontend.md) | `monorepo-frontend` | 005, 006, 009 | 3 d | ✅ arquivada em 2026-10-26 (CI pendente) |

Esforço em dias úteis de uma pessoa (estimativa; inclui propose, apply, testes e archive).

## 2. Ordem e dependências

```
   001 Fundação (feito)
    |
    +--> 010 Health check /ai/joke (antes da 002)
    |
    +------------------+------------------+
    v                  v                  v
   002 Provedores     003 Tools          006 Segurança
    |                  |                  |
    +--------+---------+                  |
             v                            |
            004 Motor                     |
             |                            |
     +-------+--------+                   |
     v                v                   |
    005 Síncrono     007 /v1 assistants <-+
                      |
                      v
                     008 /v1 runs
                      |
                      v
                     009 Testes, E2E, entrega
                      |
                      v
                     011 Frontend e monorepo (backend/ + frontend/)
```

A 010 é pequena e vem primeiro: vira o teste rápido de que o modelo responde durante a 002.

**Caminho crítico:** 002 → 004 → 007 → 008 → 009 (Provedores → Motor → /v1 → Runs → Entrega).
**Paralelizáveis:** 003 e 006 podem andar junto com a 002; 005 junto com a 007.

## 3. Cronograma

Uma pessoa, sequência pelo caminho crítico. Datas são metas, não compromissos.

| Semana | Período | Feature(s) | Marco |
| --- | --- | --- | --- |
| 1 | 26/10 – 30/10 | 010 Health check (0,5 d) · 002 Provedores (3 d) · início da 003 | `/ai/joke` como health check; LLM multi-provedor configurável |
| 2 | 02/11 – 06/11 | 003 Tools (fim) · 004 Motor (4 d) | Tools com schema completo; agente chama o LLM e executa system tools |
| 3 | 09/11 – 13/11 | 005 Síncrono (2 d) · 006 Segurança (1,5 d) · início da 007 | Front-web completa o ciclo `/chat` → `tool_call` → `/tools/result` |
| 4 | 16/11 – 20/11 | 007 /v1 assistants (fim) · início da 008 | Cadastro de assistants por export; threads e messages /v1 |
| 5 | 23/11 – 27/11 | 008 Runs (fim) | Fluxo C1–C8 completo com polling |
| 6 | 30/11 – 04/12 | 009 Testes e entrega · folga | E2E Node-RED verde; container pronto para deploy |
| 7 | 07/12 – 11/12 | 011 Frontend e monorepo (3 d) | `docker compose up` sobe front e back; ciclo síncrono pelo front (CA-11, CA-13) |

20/11 (Consciência Negra) é feriado nacional; a folga da semana 6 absorve esse e outros atrasos.

---

## 4. Features

### 001 — Fundação ✅

- **Feature:** [001-fundacao.md](001-fundacao.md) · **Master:** §2, §4 Fase 1, §14
- **Change:** [`archive/2026-10-25-foundation-fixes`](../../openspec/changes/archive/2026-10-25-foundation-fixes/)
- **Specs:** [`sync-api`](../../openspec/specs/sync-api/spec.md) · [`error-handling`](../../openspec/specs/error-handling/spec.md)
- **Código:** [`errors/`](../../backend/src/main/java/com/agentcore/errors/) · [`common/Ids.java`](../../backend/src/main/java/com/agentcore/common/Ids.java) · `MemoryService` (substituído pelo [`ConversationStore`](../../backend/src/main/java/com/agentcore/memory/ConversationStore.java) na 004) · [`ThreadController`](../../backend/src/main/java/com/agentcore/controller/ThreadController.java)
- **Testes:** [`ApiErrorAdviceTest`](../../backend/src/test/java/com/agentcore/errors/ApiErrorAdviceTest.java) · [`ThreadControllerTest`](../../backend/src/test/java/com/agentcore/controller/ThreadControllerTest.java) · [`IdsTest`](../../backend/src/test/java/com/agentcore/common/IdsTest.java)

- [x] RF-F01 `.env` e `data/*.json` no `.gitignore`
- [x] RF-F02 `DELETE /threads/{id}` → 200 / 404
- [x] RF-F03 conversa inexistente → 404, sem criação implícita
- [x] RF-F04 exceções de domínio + tratador de erros (hoje `ApiErrorAdvice`), whitelabel desligado
- [x] RF-F05 README atualizado
- [x] RF-F06 classes vazias removidas
- [x] RF-F07 ids `thread_` + 24
- [x] Change arquivada e commits no branch `feat/foundation-fixes`
- [ ] Merge de `feat/foundation-fixes` no `main`
- [x] Decidir sobre `/ai/joke`: mantido como health check e easter egg (feature 010)

### 010 — Health check `/ai/joke` (easter egg) ✅

- **Feature:** [010-joke-easter-egg.md](010-joke-easter-egg.md) · **Master:** §3 (D-12, D-14), §4 Fase 1b, §11
- **Change:** [`archive/2026-10-26-joke-easter-egg`](../../openspec/changes/archive/2026-10-26-joke-easter-egg/) · **Spec:** [`llm-health-check`](../../openspec/specs/llm-health-check/spec.md)
- **Código atual afetado:** [`PromptController`](../../backend/src/main/java/com/agentcore/controller/PromptController.java) · [`README.md`](../../README.md)
- **Código novo:** [`jokes/dictionary.json`](../../backend/src/main/resources/jokes/dictionary.json) · [`JokeDictionary`](../../backend/src/main/java/com/agentcore/services/JokeDictionary.java)
- **Testes:** [`PromptControllerTest`](../../backend/src/test/java/com/agentcore/controller/PromptControllerTest.java) · [`JokeDictionaryTest`](../../backend/src/test/java/com/agentcore/services/JokeDictionaryTest.java) · [`StubChatModel`](../../backend/src/test/java/com/agentcore/support/StubChatModel.java)

- [x] `/opsx:propose joke-easter-egg`
- [x] RF-H02 dicionário com ≥ 20 adjetivos e ≥ 20 temas fictícios
- [x] RF-H01 `GET /ai/joke` sorteia e responde `{adjective, content, joke, model, latency_ms}`
- [x] RF-H02 `POST /ai/joke` com campos opcionais; > 100 caracteres → 400
- [x] RF-H03 erros do LLM → 429 / 502 / 504 no formato síncrono
- [x] Remover `/ai/joke` do README (D-14)
- [x] Testes com `ChatModel` falso
- [x] `/opsx:archive`
- [ ] Commit
- [ ] RF-H04 proteção com API key → feito na 006

### 002 — Provedores de LLM ✅

- **Feature:** [002-provedores-llm.md](002-provedores-llm.md) · **Master:** §3 (D-6, D-11), §6, §10, R-6..R-9
- **Change:** [`archive/2026-10-26-multi-provider-llm`](../../openspec/changes/archive/2026-10-26-multi-provider-llm/) · branch `feat/multi-provider-llm` · **Specs:** [`llm-providers`](../../openspec/specs/llm-providers/spec.md) (nova) · [`llm-health-check`](../../openspec/specs/llm-health-check/spec.md) (modificada)
- **Código atual afetado:** `LangChainConfig` (removido) · [`PromptController`](../../backend/src/main/java/com/agentcore/controller/PromptController.java) · [`application.properties`](../../backend/src/main/resources/application.properties) · [`build.gradle`](../../backend/build.gradle)
- **Código novo:** [`AgentLlmProperties`](../../backend/src/main/java/com/agentcore/configuration/AgentLlmProperties.java) · [`llm/`](../../backend/src/main/java/com/agentcore/llm/) (`ModelRouter`, `ProviderRegistry`, `LlmGateway`) · [`llm/provider/`](../../backend/src/main/java/com/agentcore/llm/provider/) (fábricas `OpenAiCompatible`, `Anthropic`, `Gemini`)
- **Testes:** [`llm/`](../../backend/src/test/java/com/agentcore/llm/) · [`VendorIsolationTest`](../../backend/src/test/java/com/agentcore/VendorIsolationTest.java) · [`StubProviderFactory`](../../backend/src/test/java/com/agentcore/support/StubProviderFactory.java)

- [x] `/opsx:propose multi-provider-llm`
- [ ] Spike R-9: exceções de rate limit/timeout iguais nos 3 adaptadores (OpenAI-compatible no smoke; Anthropic e Gemini sem chave → CA-12)
- [ ] Spike R-8: schema de `list_orders` aceito pelo Gemini (sem chave → feature 003 / CA-12)
- [x] Dependências `langchain4j-anthropic` e `langchain4j-google-ai-gemini`
- [x] RF-L01 registro `agent.llm.providers.<id>` (type, api-key, base-url, timeout, max-retries, max-tokens)
- [x] RF-L02 adaptadores `openai-compatible`, `anthropic`, `gemini`
- [x] RF-L03 roteamento do `model` (alias · `provider:modelo` · nome puro → padrão)
- [x] RF-L04 tradução de parâmetros por adaptador
- [x] RF-L05 fail-fast sem chave do provedor padrão
- [x] RF-V02 aliases `agent.llm.aliases.<nome>`
- [x] Teste T-15 roteamento · T-16 tradução · isolamento de fornecedor (CA-10)
- [x] README: variáveis por provedor
- [x] `/opsx:archive`
- [ ] Commit
- [ ] Smoke real OpenRouter/Grok (falta a chave no `.env`)

### 003 — Tools ✅

- **Feature:** [003-tools.md](003-tools.md) · **Master:** §4 Fase 3, §8.3, §9.5, RNF-12
- **Change:** [`archive/2026-10-26-tool-schema-crud`](../../openspec/changes/archive/2026-10-26-tool-schema-crud/) · branch `feat/tool-schema-crud` · **Spec:** [`tool-registry`](../../openspec/specs/tool-registry/spec.md) (nova)
- **Código removido:** `ToolConverter`, `entity/ToolDefinition`, `ToolParameters`, `ToolProperty`, `repository/ToolRepository`, `ToolRegistryService`, `controller/ToolController`
- **Código novo:** [`tools/`](../../backend/src/main/java/com/agentcore/tools/) (`ToolService`, `ToolController`, `ToolRepository`, `SchemaValidator`, `SchemaConverter`, `SystemToolExecutor`) · seed [`tools.json`](../../backend/src/main/resources/tools.json)
- **Testes:** [`tools/`](../../backend/src/test/java/com/agentcore/tools/)

- [x] `/opsx:propose tool-schema-crud`
- [x] RF-T01 `parameters` como JSON Schema bruto + `SchemaConverter` (enum, array, aninhado, nullable)
- [x] RF-T02 CRUD `/tools` e `/tools/{name}` com `kind`; 409 para nome repetido ou de system tool
- [x] RF-T03 `data/tools.json` com escrita atômica; seed a partir do classpath
- [x] RF-T04 system tool `get_current_datetime`
- [x] Testes do `SchemaConverter` com os mocks do seed · T-14 persistência
- [x] `/opsx:archive`
- [ ] Commit
- [ ] Verificar o schema de `list_orders` no Gemini (R-8, sem chave)

### 004 — Motor do agente ✅

- **Feature:** [004-motor-agente.md](004-motor-agente.md) · **Master:** §3 (D-7, D-8), §8, §9
- **Change:** [`archive/2026-10-26-agent-engine`](../../openspec/changes/archive/2026-10-26-agent-engine/) · branch `feat/agent-engine` · **Specs:** [`agent-engine`](../../openspec/specs/agent-engine/spec.md) (nova) · [`sync-api`](../../openspec/specs/sync-api/spec.md) (modificada)
- **Código removido:** `MemoryService`, `entity/Message` · **Alterado:** [`ChatService`](../../backend/src/main/java/com/agentcore/services/ChatService.java), [`ThreadController`](../../backend/src/main/java/com/agentcore/controller/ThreadController.java), [`LlmGateway`](../../backend/src/main/java/com/agentcore/llm/LlmGateway.java)
- **Código novo:** [`memory/`](../../backend/src/main/java/com/agentcore/memory/) · [`engine/`](../../backend/src/main/java/com/agentcore/engine/) · [`StubChatModel`](../../backend/src/test/java/com/agentcore/support/StubChatModel.java) com fila roteirizada
- **Testes:** [`engine/`](../../backend/src/test/java/com/agentcore/engine/) · [`memory/`](../../backend/src/test/java/com/agentcore/memory/) · [`ChatControllerTest`](../../backend/src/test/java/com/agentcore/controller/ChatControllerTest.java)

- [x] `/opsx:propose agent-engine`
- [x] Confirmar D-8 (`StoredMessage` próprio)
- [x] RF-Q01 LLM roteirizado (`StubChatModel` com fila)
- [x] RF-M02 `StoredMessage` + `ConversationStore` + `MessageMapper`
- [x] RF-M01 chamada real com parâmetros do adaptador
- [x] RF-M03 loop: system tool repete · dynamic tool para · texto termina
- [x] RF-M04 `max-tool-rounds` → `IncompleteOutcome`
- [x] RF-M05 uso de tokens acumulado
- [x] RF-M06 vários tool calls no mesmo turno
- [x] RF-M07 erros do LLM → `FailedOutcome` sem vazar chave
- [x] T-17 tool call sem id recebe `call_`
- [x] `/opsx:archive`
- [ ] Commit

### 005 — Contrato síncrono ✅

- **Feature:** [005-contrato-sincrono.md](005-contrato-sincrono.md) · **Master:** §11, CA-11
- **Change:** [`archive/2026-10-26-sync-chat-api`](../../openspec/changes/archive/2026-10-26-sync-chat-api/) · branch `feat/sync-chat-api` · **Spec:** [`sync-api`](../../openspec/specs/sync-api/spec.md) (modificada)
- **Código alterado:** [`ChatController`](../../backend/src/main/java/com/agentcore/controller/ChatController.java) · [`ChatService`](../../backend/src/main/java/com/agentcore/services/ChatService.java) · `ChatRequestDTO`/`ChatResponseDTO` (removidos)
- **Código novo:** [`ToolResultController`](../../backend/src/main/java/com/agentcore/controller/ToolResultController.java) · [`SystemController`](../../backend/src/main/java/com/agentcore/controller/SystemController.java) · [`ModelController`](../../backend/src/main/java/com/agentcore/controller/ModelController.java) · [`ChatSettings`](../../backend/src/main/java/com/agentcore/services/ChatSettings.java) · [`dto/`](../../backend/src/main/java/com/agentcore/dto/)
- **Testes:** [`ChatControllerTest`](../../backend/src/test/java/com/agentcore/controller/ChatControllerTest.java) · [`ToolResultControllerTest`](../../backend/src/test/java/com/agentcore/controller/ToolResultControllerTest.java) · [`ChatSettingsControllerTest`](../../backend/src/test/java/com/agentcore/controller/ChatSettingsControllerTest.java)

- [x] `/opsx:propose sync-chat-api`
- [x] Responder Q-1 (front fica no síncrono) e Q-10 (threads compartilhadas)
- [x] Trocar `conversationId` → `conversation_id` (MODIFIED na spec `sync-api`)
- [x] RF-C01 `/chat` usando o motor → `message` / `tool_call`
- [x] RF-C02 `/tools/result` (regras de `tool_call_id` e `tool_output`)
- [x] RF-C03 `/system-prompt` e `/model`
- [x] T-13 ciclo completo · T-08 (parte síncrona)
- [x] README: novos endpoints
- [x] `/opsx:archive`
- [ ] Commit

### 006 — Segurança da API ✅

- **Feature:** [006-seguranca.md](006-seguranca.md) · **Master:** §3 (D-2, D-12), §12.2
- **Change:** [`archive/2026-10-26-api-key-security`](../../openspec/changes/archive/2026-10-26-api-key-security/) · branch `feat/api-key-security` · **Spec:** [`api-auth`](../../openspec/specs/api-auth/spec.md) (nova)
- **Código novo:** [`security/`](../../backend/src/main/java/com/agentcore/security/) (`SecurityConfig`, `ApiKeyAuthFilter`, `ApiKeyAuthenticationEntryPoint`, `ApiKeys`) · [`HealthController`](../../backend/src/main/java/com/agentcore/controller/HealthController.java)
- **Testes:** [`security/`](../../backend/src/test/java/com/agentcore/security/) · [`DefaultApiKeyMockMvc`](../../backend/src/test/java/com/agentcore/support/DefaultApiKeyMockMvc.java)

- [x] `/opsx:propose api-key-security`
- [x] Responder Q-3 (toda rota com chave, exceto `/health`) e Q-8 (sem chaves sobe e responde 401)
- [x] RF-S01 Bearer em toda rota → 401 (formato /v1 em `/v1/**`)
- [x] RF-S02 comparação em tempo constante contra todas as chaves
- [x] RF-S03 stateless, sem CSRF, só `/health` e `OPTIONS` abertos
- [x] RF-S04 chave mascarada em respostas e logs
- [x] RF-H04 `/ai/**` protegido (401 no formato síncrono)
- [x] T-05 auth
- [x] CA-08 headers extras → feito na 007
- [x] `/opsx:archive`
- [ ] Commit
- [ ] Definir `AGENT_API_KEYS` na Railway e no front-web/Postman

### 007 — /v1 assistants, threads, messages ✅

- **Feature:** [007-v1-assistants-threads-messages.md](007-v1-assistants-threads-messages.md) · **Master:** §12.1–12.5, §14
- **Change:** [`archive/2026-10-26-v1-assistants-threads`](../../openspec/changes/archive/2026-10-26-v1-assistants-threads/) · branch `feat/v1-assistants-threads` · **Specs:** [`v1-assistants`](../../openspec/specs/v1-assistants/spec.md), [`v1-threads-messages`](../../openspec/specs/v1-threads-messages/spec.md) (novas) · [`error-handling`](../../openspec/specs/error-handling/spec.md) (modificada)
- **Código novo:** [`api/v1/`](../../backend/src/main/java/com/agentcore/api/v1/) · [`assistants/`](../../backend/src/main/java/com/agentcore/assistants/) · [`common/`](../../backend/src/main/java/com/agentcore/common/) (`ListQuery`, `Page`, `MetadataRules`, `AtomicJsonFile`) · [`ApiErrorAdvice`](../../backend/src/main/java/com/agentcore/errors/ApiErrorAdvice.java)
- **Testes:** [`api/v1/`](../../backend/src/test/java/com/agentcore/api/v1/) · [`assistants/`](../../backend/src/test/java/com/agentcore/assistants/) · [`ApiErrorAdviceTest`](../../backend/src/test/java/com/agentcore/errors/ApiErrorAdviceTest.java)

- [x] `/opsx:propose v1-assistants-threads`
- [x] Responder Q-2 (assistants em disco por padrão)
- [x] Formato /v1 `{"error":{message,type,param,code}}` (`ApiErrorAdvice`, pelo caminho)
- [x] RF-V01 CRUD de assistants a partir de export
- [x] RF-V03 threads e messages com paginação
- [x] T-10 export · T-11 tools não suportadas · T-12 (404 JSON)
- [ ] Fixtures de contrato: assistant, thread, message, list, error → 009 (RF-Q02)
- [x] CA-08 headers extras (`OpenAI-Beta`, `OpenAI-Organization`)
- [x] `/opsx:archive`
- [ ] Commit

### 008 — /v1 runs ✅

- **Feature:** [008-v1-runs.md](008-v1-runs.md) · **Master:** §12.6, §13, D-9, D-10
- **Change:** [`archive/2026-10-26-v1-runs`](../../openspec/changes/archive/2026-10-26-v1-runs/) · branch `feat/v1-runs` · **Specs:** [`v1-runs`](../../openspec/specs/v1-runs/spec.md) (nova) · [`v1-threads-messages`](../../openspec/specs/v1-threads-messages/spec.md), [`sync-api`](../../openspec/specs/sync-api/spec.md) (modificadas)
- **Código novo:** [`runs/`](../../backend/src/main/java/com/agentcore/runs/) · [`RunsConfiguration`](../../backend/src/main/java/com/agentcore/configuration/RunsConfiguration.java) · [`RunsController`](../../backend/src/main/java/com/agentcore/api/v1/RunsController.java) · [`RunView`](../../backend/src/main/java/com/agentcore/api/v1/dto/RunView.java)
- **Testes:** [`RunsControllerTest`](../../backend/src/test/java/com/agentcore/api/v1/RunsControllerTest.java) · [`runs/`](../../backend/src/test/java/com/agentcore/runs/)

- [x] `/opsx:propose v1-runs`
- [x] Responder Q-6 (`max-tool-rounds` = 10, `expires-after` = 600 s)
- [x] RF-V04 máquina de estados completa
- [x] RF-V05 `submit_tool_outputs`
- [x] RF-V06 cancel e expiração (`RunExpirationJob`)
- [x] RF-V07 `POST /v1/threads/runs`
- [x] RNF-05/06 `ThreadLocks` + teste de concorrência
- [x] T-01, T-03, T-04, T-06, T-07, T-08, T-09, T-12 (T-02 coberto pelo motor na 004)
- [ ] Fixtures de contrato de run → 009 (RF-Q02)
- [x] `/opsx:archive`
- [ ] Commit

### 009 — Testes, E2E e entrega ✅

- **Feature:** [009-testes-e-entrega.md](009-testes-e-entrega.md) · **Master:** §15.4, §15.5, §16, §17
- **Change:** [`archive/2026-10-26-contract-e2e-delivery`](../../openspec/changes/archive/2026-10-26-contract-e2e-delivery/) · branch `feat/contract-e2e-delivery` · **Specs:** [`api-contract`](../../openspec/specs/api-contract/spec.md), [`delivery`](../../openspec/specs/delivery/spec.md), [`e2e-node-red`](../../openspec/specs/e2e-node-red/spec.md) (novas) · [`v1-assistants`](../../openspec/specs/v1-assistants/spec.md), [`v1-threads-messages`](../../openspec/specs/v1-threads-messages/spec.md), [`v1-runs`](../../openspec/specs/v1-runs/spec.md) (modificadas)
- **Código novo:** [`contract/`](../../backend/src/test/resources/contract/) · [`ContractTest`](../../backend/src/test/java/com/agentcore/api/v1/ContractTest.java) · [`ContractValidator`](../../backend/src/test/java/com/agentcore/support/ContractValidator.java) · [`e2e/`](../../e2e/) · [`docker-compose.e2e.yml`](../../docker-compose.e2e.yml) · [`Dockerfile`](../../backend/Dockerfile) · [`docker-compose.yml`](../../docker-compose.yml) · [`ci.yml`](../../.github/workflows/ci.yml)

- [x] `/opsx:propose contract-e2e-delivery`
- [x] Responder Q-4 (CI só com `./gradlew test`; E2E local) e Q-5 (8080 ou `PORT`)
- [x] RF-Q02 testes de contrato campo a campo (fixtures = objetos oficiais da OpenAI; campos faltantes adicionados com valores neutros)
- [x] RF-Q03 E2E Node-RED com flows fictícios e LLM mock
- [x] RF-Q04 Dockerfile + compose (Railway) + CI
- [x] README final com guia de migração em 4 passos
- [ ] Smoke multi-provedor (CA-12): `e2e/smoke-providers.sh` passa com OpenAI; Anthropic e Gemini sem chave no `.env`
- [x] CI verde no primeiro push da branch
- [x] `/opsx:archive`
- [ ] Commit

### 011 — Frontend e monorepo ✅

- **Feature:** [011-frontend.md](011-frontend.md) · **Master:** §3 (D-15 a D-17), §4 Fase 8, §11, §16 (CA-11, CA-13), §18 (R-11, R-12)
- **Change:** [`archive/2026-10-26-monorepo-frontend`](../../openspec/changes/archive/2026-10-26-monorepo-frontend/) · branch `feat/monorepo-frontend` · **Specs:** [`web-frontend`](../../openspec/specs/web-frontend/spec.md) (nova) · [`sync-api`](../../openspec/specs/sync-api/spec.md) (`GET /models`) · [`delivery`](../../openspec/specs/delivery/spec.md) (compose e CI com o front)
- **Origem do front:** `front-web` do projeto Python `ai-langchain-openrouter-agent` (versão do HEAD, sem histórico)
- **Código novo:** [`backend/`](../../backend/) (Java movido) · [`frontend/`](../../frontend/) · [`ModelsController`](../../backend/src/main/java/com/agentcore/controller/ModelsController.java) · [`ModelCatalog`](../../backend/src/main/java/com/agentcore/llm/ModelCatalog.java) · [`docker-compose.yml`](../../docker-compose.yml)
- **Testes:** [`ModelCatalogTest`](../../backend/src/test/java/com/agentcore/llm/ModelCatalogTest.java) · [`ModelsControllerTest`](../../backend/src/test/java/com/agentcore/controller/ModelsControllerTest.java) · [`api.test.ts`](../../frontend/services/api.test.ts) · [`mappers.test.ts`](../../frontend/services/mappers.test.ts)

- [x] `/opsx:propose monorepo-frontend`
- [x] Responder Q-11 (CI com `tsc`, Vitest e build), Q-12 (basic auth opcional), Q-13 (Tailwind no build) e Q-14 (um `.env` na raiz)
- [x] RF-W01 Java em `backend/` com `git mv`; testes, Docker, CI e E2E ajustados
- [x] RF-W02 front em `frontend/`, sem restos do AI Studio
- [x] RF-W03 cliente da API adaptado (`/api`, threads, `kind`, `tool_call_id`, erros)
- [x] RF-W04 proxy com a chave (Vite e nginx); chave fora do bundle
- [x] RF-W05 `GET /models`
- [x] RF-W06 compose com os dois serviços e CI do front
- [x] RF-W07 README do monorepo e Railway com dois serviços
- [x] Atualizar os links deste checklist para `backend/src/...`
- [ ] Confirmar o CI verde (jobs backend e frontend) no push da branch
- [ ] Railway: root directory `backend` no serviço atual e novo serviço do front
- [x] `/opsx:archive`
- [ ] Commit

---

## 5. Specs do OpenSpec

| Capability | Criada/alterada por | Status |
| --- | --- | --- |
| [`sync-api`](../../openspec/specs/sync-api/spec.md) | 001 (criada) · 004 (`/chat` com o modelo) · 005 (modifica) | ✅ existe |
| [`error-handling`](../../openspec/specs/error-handling/spec.md) | 001 (criada) · 007 (formato /v1, feito) | ✅ existe |
| [`llm-health-check`](../../openspec/specs/llm-health-check/spec.md) | 010 (criada) · 002 (`?model=`) · 006 (proteção) | ✅ existe |
| [`llm-providers`](../../openspec/specs/llm-providers/spec.md) | 002 | ✅ existe |
| [`tool-registry`](../../openspec/specs/tool-registry/spec.md) | 003 | ✅ existe |
| [`agent-engine`](../../openspec/specs/agent-engine/spec.md) | 004 | ✅ existe |
| [`api-auth`](../../openspec/specs/api-auth/spec.md) | 006 | ✅ existe |
| [`v1-assistants`](../../openspec/specs/v1-assistants/spec.md) | 007 · 009 (`tool_resources`) | ✅ existe |
| [`v1-threads-messages`](../../openspec/specs/v1-threads-messages/spec.md) | 007 · 008 · 009 (campos neutros) | ✅ existe |
| [`v1-runs`](../../openspec/specs/v1-runs/spec.md) | 008 · 009 (campos neutros) | ✅ existe |
| [`api-contract`](../../openspec/specs/api-contract/spec.md) | 009 | ✅ existe |
| [`delivery`](../../openspec/specs/delivery/spec.md) | 009 | ✅ existe |
| [`e2e-node-red`](../../openspec/specs/e2e-node-red/spec.md) | 009 | ✅ existe |
| [`web-frontend`](../../openspec/specs/web-frontend/spec.md) | 011 | ✅ existe |

## 6. Decisões e questões em aberto

Resolver antes de propor a feature indicada (detalhes no master §3 e §18).

- [x] D-8 `StoredMessage` próprio → confirmada
- [x] D-11 formato do campo `model` → confirmada (prefixo + alias)
- [x] D-12 auth → toda rota, exceto `/health` (confirmada)
- [x] D-13 dois formatos de erro → confirmada (pelo caminho)
- [x] Q-1 front-web → fica no síncrono
- [x] Q-2 `assistants.persist` → `true` por padrão
- [x] Q-3 rotas fora do /v1 → toda rota com chave, exceto `/health`
- [x] Q-4 CI só com `./gradlew test`; E2E local com LLM mock
- [x] Q-5 porta 8080, ou `PORT` da plataforma
- [x] Q-6 `max-tool-rounds` = 10 e `expires-after` = 600 s
- [ ] Q-7 persistência futura (arquivo ou PostgreSQL) → pós-entrega
- [x] Q-8 `agent.api-keys` vazio → sobe e responde 401
- [x] Q-10 síncrono e /v1 → compartilham threads
- [x] D-15 monorepo `backend/` + `frontend/`; front sem histórico do repo Python
- [x] D-16 front via proxy de mesma origem que injeta a chave (sem CORS, chave fora do navegador)
- [x] D-17 `GET /models` no backend para o seletor do front
- [x] Q-11 CI do front com `tsc`, Vitest e build
- [x] Q-12 basic auth opcional no nginx
- [x] Q-13 Tailwind 4 no build do Vite
- [x] Q-14 um `.env` na raiz
- [ ] Apagar ou arquivar `docs/prds/SPEC-assistants-api-compat.txt` (já está no histórico do git)
- [ ] Commitar ou não `.claude/` (comandos e skills do OpenSpec)

## 7. Critérios de aceite globais

Fecham o projeto (master §16).

- [x] CA-01 flow /v1 roda trocando só base URL, chave e `assistant_id` → 009
- [x] CA-02 assistant de export recebe id novo `asst_` → 007
- [x] CA-03 `arguments` string; `text.value`; `first_id` e `thread_id` em `GET /runs` → 008
- [x] CA-04 mensagem com run ativa 400; cancel; retry 200 → 008
- [ ] CA-05 401 `invalid_api_key`; chaves de provedor fora de respostas e logs → 006
- [x] CA-06 `requires_action` além do prazo → `expired` → 008
- [x] CA-07 chave de provedor inválida → run `failed`; GETs 200 → 008
- [x] CA-08 headers extras não alteram o resultado → 007
- [x] CA-09 `./gradlew test` sem rede; E2E com docker compose → 009
- [x] CA-10 isolamento de fornecedor → 002 (`VendorIsolationTest`)
- [x] CA-11 ciclo síncrono pelo front-web → 011
- [ ] CA-12 mesmo assistant em 3 tipos de provedor → 009 (OpenAI ✅; Anthropic e Gemini aguardam chaves)
- [x] CA-13 `docker compose up --build` sobe front e back; ciclo pelo front sem chave no navegador → 011
