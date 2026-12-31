# Check-list — Agent Server

Painel único do que falta fazer: ordem, cronograma, features, specs, código e critérios de aceite.
Atualize as caixas conforme as changes do OpenSpec forem aplicadas e arquivadas.

**Fonte de verdade**

| O quê | Onde |
| --- | --- |
| Plano completo (requisitos, contratos, decisões) | [`docs/prds/master-spec.md`](../prds/master-spec.md) |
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
| 012 | [Node-RED 5 e integração](012-node-red-integracao.md) | `node-red-integration` | 009, 011 | 1 d | ✅ arquivada em 2026-12-09 |
| 013 | [Assistants: armazenamento e front](013-assistants-no-front.md) | `assistants-web-view` | 007, 011 | 1,5 d | ✅ arquivada em 2026-10-27 |
| 014 | [Chat por assistant e menu de threads](014-chat-por-assistant.md) | `assistant-scoped-chat` | 013 | 2 d | ✅ arquivada em 2026-10-27 |
| 015 | [System tools: catálogo e opt-in](015-system-tools.md) | `system-tools-catalog` | 014 | 2 d | ✅ arquivada em 2026-10-28 |
| 016 | [Gerador de tools com o modelo](016-gerador-de-tools.md) | `tool-generator` | 015 | 1,5 d | ✅ arquivada em 2026-10-28 |
| 017 | [Persistência no PostgreSQL e auditoria](017-postgres-persistencia.md) | `postgres-store` | 016 | 3,5 d | ✅ arquivada em 2026-10-28 |
| 018 | [Streaming das respostas](018-streaming-respostas.md) | `chat-streaming` | 017 | 2,5 d | ✅ arquivada em 2026-10-29 |
| 019 | [UI de fluxo e canal Telegram](019-ui-flow.md) | `telegram-channel` | 018 | 7 d | ✅ arquivada em 2026-12-06 (teste com bot real pendente) |
| 020 | [Áudio e imagem nos canais](020-midia-nos-canais.md) | `channel-media` | 019 | 5 d | ✅ arquivada em 2026-12-06 (teste com bot real pendente) |
| 021 | [Áudio e PDF no chat](021-arquivos-no-chat.md) | `chat-files` | 020 | 7 d | ✅ arquivada em 2026-12-06 (teste com bot real pendente) |
| 022 | [Thread do contato no canal](022-thread-do-contato.md) | `contact-thread` | 021 | 2,5 d | ✅ arquivada em 2026-12-07 (falta o teste com bot real) |
| 023 | [Flows de tools](023-tool-calling-edit-flow.md) | `tool-flows` | 022 | — | ✅ arquivada em 2026-12-15 (smoke HTTP pelo bot pendente; Function e contexto do fluxo ficam para depois) |
| 024 | [Visualizador de tabelas e conexão Supabase](024-visualizador-de-tabelas.md) | `table-viewer` | 023 | — | ✅ arquivada em 2026-12-27 (conferida no navegador, Supabase pelos dois poolers) |
| 025 | [Log da run](025-log-da-run.md) | `run-log` | 019 | — | ✅ arquivada em 2026-12-23 |
| 026 | [O fluxo define a tool](026-fluxo-define-a-tool.md) | `flow-tool-sync` | 023, 024 | — | ✅ arquivada em 2026-12-27 (conferida no navegador) |
| 027 | [Runs do playground](027-runs-do-playground.md) | `playground-runs` | 025 | — | ✅ arquivada em 2026-12-22 |
| 028 | [Várias tools numa resposta](028-tools-em-paralelo.md) | `parallel-tool-calls` | 008, 023 | — | ✅ arquivada em 2026-12-22 |
| 029 | [Onboarding de assistants](029-onboarding-de-assistants.md) | `assistant-onboarding` | 016, 026 | — | ✅ arquivada em 2026-12-22 |
| 030 | [Bases de conhecimento (RAG)](030-bases-de-conhecimento.md) | `knowledge-bases` | 007, 017, 021, 025 | — | ✅ arquivada em 2026-12-28, sem o teste num canal |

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
                      |
                      v
                     012 Node-RED 5 e integração (rede Docker compartilhada)

   007 + 011 --> 013 Assistants: armazenamento e listagem no front
   013 --> 014 Chat por assistant e menu de threads
   014 --> 015 System tools: catálogo e opt-in por assistant
   015 --> 016 Gerador de tools com o modelo
   016 --> 017 Persistência no PostgreSQL e auditoria
   017 --> 018 Streaming das respostas
   018 --> 019 UI de fluxo e canal Telegram
   019 --> 020 Áudio e imagem nos canais
   020 --> 021 Áudio e PDF no chat
   021 --> 022 Thread do contato no canal
   022 --> 023 Flows de tools
   023 --> 024 Visualizador de tabelas
   019 --> 025 Log da run
   024 --> 026 O fluxo define a tool
   025 --> 027 Runs do playground
   023 --> 028 Várias tools numa resposta
   026 --> 029 Onboarding de assistants
   017 --> 030 Bases de conhecimento (RAG)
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
| 7 | 07/12 – 11/12 | 011 Frontend e monorepo (3 d) · 012 Node-RED 5 (1 d) | `docker compose up` sobe front e back; ciclo síncrono pelo front (CA-11, CA-13); Node-RED 5 integrado pela rede (CA-14) |
| 8 | 14/12 – 18/12 | 013 Assistants no front (1,5 d) | Assistants do `/v1` listados no front e persistidos no volume (CA-15) |

20/11 (Consciência Negra) é feriado nacional; a folga da semana 6 absorve esse e outros atrasos.

---

## 4. Features

### 001 — Fundação ✅

- **Feature:** [001-fundacao.md](001-fundacao.md) · **Master:** §2, §4 Fase 1, §14
- **Change:** [`archive/2026-10-25-foundation-fixes`](../../openspec/changes/archive/2026-10-25-foundation-fixes/)
- **Specs:** [`sync-api`](../../openspec/specs/sync-api/spec.md) · [`error-handling`](../../openspec/specs/error-handling/spec.md)
- **Código:** [`errors/`](../../backend/src/main/java/ai/agent/errors/) · [`common/Ids.java`](../../backend/src/main/java/ai/agent/common/Ids.java) · `MemoryService` (substituído pelo [`ConversationStore`](../../backend/src/main/java/ai/agent/memory/ConversationStore.java) na 004) · [`ThreadController`](../../backend/src/main/java/ai/agent/controller/ThreadController.java)
- **Testes:** [`ApiErrorAdviceTest`](../../backend/src/test/java/ai/agent/errors/ApiErrorAdviceTest.java) · [`ThreadControllerTest`](../../backend/src/test/java/ai/agent/controller/ThreadControllerTest.java) · [`IdsTest`](../../backend/src/test/java/ai/agent/common/IdsTest.java)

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
- **Código atual afetado:** [`PromptController`](../../backend/src/main/java/ai/agent/controller/PromptController.java) · [`README.md`](../../README.md)
- **Código novo:** [`jokes/dictionary.json`](../../backend/src/main/resources/jokes/dictionary.json) · [`JokeDictionary`](../../backend/src/main/java/ai/agent/services/JokeDictionary.java)
- **Testes:** [`PromptControllerTest`](../../backend/src/test/java/ai/agent/controller/PromptControllerTest.java) · [`JokeDictionaryTest`](../../backend/src/test/java/ai/agent/services/JokeDictionaryTest.java) · [`StubChatModel`](../../backend/src/test/java/ai/agent/support/StubChatModel.java)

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
- **Código atual afetado:** `LangChainConfig` (removido) · [`PromptController`](../../backend/src/main/java/ai/agent/controller/PromptController.java) · [`application.properties`](../../backend/src/main/resources/application.properties) · [`build.gradle`](../../backend/build.gradle)
- **Código novo:** [`AgentLlmProperties`](../../backend/src/main/java/ai/agent/configuration/AgentLlmProperties.java) · [`llm/`](../../backend/src/main/java/ai/agent/llm/) (`ModelRouter`, `ProviderRegistry`, `LlmGateway`) · [`llm/provider/`](../../backend/src/main/java/ai/agent/llm/provider/) (fábricas `OpenAiCompatible`, `Anthropic`, `Gemini`)
- **Testes:** [`llm/`](../../backend/src/test/java/ai/agent/llm/) · [`VendorIsolationTest`](../../backend/src/test/java/ai/agent/VendorIsolationTest.java) · [`StubProviderFactory`](../../backend/src/test/java/ai/agent/support/StubProviderFactory.java)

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
- **Código novo:** [`tools/`](../../backend/src/main/java/ai/agent/tools/) (`ToolService`, `ToolController`, `ToolRepository`, `SchemaValidator`, `SchemaConverter`, `SystemToolExecutor`) · seed [`tools.json`](../../backend/src/main/resources/tools.json)
- **Testes:** [`tools/`](../../backend/src/test/java/ai/agent/tools/)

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
- **Código removido:** `MemoryService`, `entity/Message` · **Alterado:** [`ChatService`](../../backend/src/main/java/ai/agent/services/ChatService.java), [`ThreadController`](../../backend/src/main/java/ai/agent/controller/ThreadController.java), [`LlmGateway`](../../backend/src/main/java/ai/agent/llm/LlmGateway.java)
- **Código novo:** [`memory/`](../../backend/src/main/java/ai/agent/memory/) · [`engine/`](../../backend/src/main/java/ai/agent/engine/) · [`StubChatModel`](../../backend/src/test/java/ai/agent/support/StubChatModel.java) com fila roteirizada
- **Testes:** [`engine/`](../../backend/src/test/java/ai/agent/engine/) · [`memory/`](../../backend/src/test/java/ai/agent/memory/) · [`ChatControllerTest`](../../backend/src/test/java/ai/agent/controller/ChatControllerTest.java)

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
- **Código alterado:** [`ChatController`](../../backend/src/main/java/ai/agent/controller/ChatController.java) · [`ChatService`](../../backend/src/main/java/ai/agent/services/ChatService.java) · `ChatRequestDTO`/`ChatResponseDTO` (removidos)
- **Código novo:** [`ToolResultController`](../../backend/src/main/java/ai/agent/controller/ToolResultController.java) · [`SystemController`](../../backend/src/main/java/ai/agent/controller/SystemController.java) · [`ModelController`](../../backend/src/main/java/ai/agent/controller/ModelController.java) · [`ChatSettings`](../../backend/src/main/java/ai/agent/services/ChatSettings.java) · [`dto/`](../../backend/src/main/java/ai/agent/dto/)
- **Testes:** [`ChatControllerTest`](../../backend/src/test/java/ai/agent/controller/ChatControllerTest.java) · [`ToolResultControllerTest`](../../backend/src/test/java/ai/agent/controller/ToolResultControllerTest.java) · [`ChatSettingsControllerTest`](../../backend/src/test/java/ai/agent/controller/ChatSettingsControllerTest.java)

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
- **Código novo:** [`security/`](../../backend/src/main/java/ai/agent/security/) (`SecurityConfig`, `ApiKeyAuthFilter`, `ApiKeyAuthenticationEntryPoint`, `ApiKeys`) · [`HealthController`](../../backend/src/main/java/ai/agent/controller/HealthController.java)
- **Testes:** [`security/`](../../backend/src/test/java/ai/agent/security/) · [`DefaultApiKeyMockMvc`](../../backend/src/test/java/ai/agent/support/DefaultApiKeyMockMvc.java)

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
- **Código novo:** [`api/v1/`](../../backend/src/main/java/ai/agent/api/v1/) · [`assistants/`](../../backend/src/main/java/ai/agent/assistants/) · [`common/`](../../backend/src/main/java/ai/agent/common/) (`ListQuery`, `Page`, `MetadataRules`, `AtomicJsonFile`) · [`ApiErrorAdvice`](../../backend/src/main/java/ai/agent/errors/ApiErrorAdvice.java)
- **Testes:** [`api/v1/`](../../backend/src/test/java/ai/agent/api/v1/) · [`assistants/`](../../backend/src/test/java/ai/agent/assistants/) · [`ApiErrorAdviceTest`](../../backend/src/test/java/ai/agent/errors/ApiErrorAdviceTest.java)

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
- **Código novo:** [`runs/`](../../backend/src/main/java/ai/agent/runs/) · [`RunsConfiguration`](../../backend/src/main/java/ai/agent/configuration/RunsConfiguration.java) · [`RunsController`](../../backend/src/main/java/ai/agent/api/v1/RunsController.java) · [`RunView`](../../backend/src/main/java/ai/agent/api/v1/dto/RunView.java)
- **Testes:** [`RunsControllerTest`](../../backend/src/test/java/ai/agent/api/v1/RunsControllerTest.java) · [`runs/`](../../backend/src/test/java/ai/agent/runs/)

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
- **Código novo:** [`contract/`](../../backend/src/test/resources/contract/) · [`ContractTest`](../../backend/src/test/java/ai/agent/api/v1/ContractTest.java) · [`ContractValidator`](../../backend/src/test/java/ai/agent/support/ContractValidator.java) · [`e2e/`](../../e2e/) · [`docker-compose.e2e.yml`](../../docker-compose.e2e.yml) · [`Dockerfile`](../../backend/Dockerfile) · [`docker-compose.yml`](../../docker-compose.yml) · [`ci.yml`](../../.github/workflows/ci.yml)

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
- **Código novo:** [`backend/`](../../backend/) (Java movido) · [`frontend/`](../../frontend/) · [`ModelsController`](../../backend/src/main/java/ai/agent/controller/ModelsController.java) · [`ModelCatalog`](../../backend/src/main/java/ai/agent/llm/ModelCatalog.java) · [`docker-compose.yml`](../../docker-compose.yml)
- **Testes:** [`ModelCatalogTest`](../../backend/src/test/java/ai/agent/llm/ModelCatalogTest.java) · [`ModelsControllerTest`](../../backend/src/test/java/ai/agent/controller/ModelsControllerTest.java) · [`api.test.ts`](../../frontend/services/api.test.ts) · [`mappers.test.ts`](../../frontend/services/mappers.test.ts)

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

### 012 — Node-RED 5 e integração

- **Feature:** [012-node-red-integracao.md](012-node-red-integracao.md) · **Master:** §3 (D-18, D-19), §4 Fase 9, §15.5, §16 (CA-14), §18 (R-13)
- **Change:** [`node-red-integration`](../../openspec/changes/node-red-integration/) · **Specs:** `e2e-node-red` (Node-RED 5) · `delivery` (compose de integração)
- **Fora do repositório:** `~/Desktop/DEV/node-red-local/` (`node-red-data/` + README)

- [x] `/opsx:propose node-red-integration`
- [x] RF-N01 E2E com Node-RED 5.0.9
- [x] RF-N02 compose de integração com a rede `agent-server-net`
- [x] RF-N03 pasta `~/Desktop/DEV/node-red-local/` sem referência ao Agent Server
- [x] RF-N04 instruções de integração no README do Node-RED
- [x] RF-N05 seção de integração no README do monorepo
- [ ] `/opsx:archive` + commit

### 013 — Armazenamento dos assistants e listagem no front ✅

- **Feature:** [013-assistants-no-front.md](013-assistants-no-front.md) · **Master:** §3 (D-20, D-21), §4 Fase 10, §12.3, §16 (CA-15), §18 (R-14)
- **Change:** [`assistants-web-view`](../../openspec/changes/archive/2026-10-27-assistants-web-view/) · **Specs:** [`v1-assistants`](../../openspec/specs/v1-assistants/spec.md) (armazenamento completo) · [`web-frontend`](../../openspec/specs/web-frontend/spec.md) (tela de assistants)
- **Código atual afetado:** [`AssistantRepository`](../../backend/src/main/java/ai/agent/assistants/AssistantRepository.java) (só teste) · [`api.ts`](../../frontend/services/api.ts) · [`mappers.ts`](../../frontend/services/mappers.ts) · [`Sidebar.tsx`](../../frontend/components/Sidebar.tsx) · [`App.tsx`](../../frontend/App.tsx)
- **Código novo:** `frontend/components/AssistantPicker.tsx` · `frontend/components/AssistantEditor.tsx`

- [x] `/opsx:propose assistants-web-view`
- [x] RF-A01 teste de ida e volta de todos os campos pelo `assistants.json`
- [x] RF-A02 restart mantém, `down -v` apaga, `persist=false` não grava
- [x] RF-A03 volume `/app/data` na Railway documentado
- [x] RF-A04 `listAssistants()` com paginação e `getAssistant(id)`
- [x] RF-A05 dropdown de assistants no topo da sidebar, carregando o escolhido no chat; sidebar recolhível
- [x] RF-A06 CRUD (criar, editar, apagar com confirmação)
- [x] RF-A07 chave fora do bundle
- [x] RF-A08 testes (Vitest e Gradle)
- [x] RF-A09 READMEs
- [ ] Railway: criar o volume `/app/data` no serviço do backend, ou usar Postgres (`AGENT_STORE=postgres`, 017), que dispensa o volume
- [x] `/opsx:archive` + commit

---


### 014 — Chat por assistant e menu de threads ✅

- **Feature:** [014-chat-por-assistant.md](014-chat-por-assistant.md) · **Master:** §3 (D-22, D-23), §4 Fase 11, §11, §16 (CA-16), §18 (R-15)
- **Change:** [`assistant-scoped-chat`](../../openspec/changes/archive/2026-10-27-assistant-scoped-chat/) · **Specs:** `sync-api` (thread com assistant, resumo) · `web-frontend` (menu de threads, sidebar do assistant)
- **Pré-requisito:** arquivar a 013 (`assistants-web-view`) ✅

- [x] `/opsx:propose assistant-scoped-chat`
- [x] RF-P01 `POST /chat {assistant_id}`
- [x] RF-P02 configuração do assistant por mensagem
- [x] RF-P03 `/tools/result` pelo assistant do turno
- [x] RF-P04 `GET /threads/summaries`
- [x] RF-P05 menu de threads no cabeçalho do chat
- [x] RF-P06 sidebar do assistant selecionado; sai o "Load into chat"
- [x] RF-P07 `</>` no canto direito do cabeçalho
- [x] RF-P08 testes (MockMvc e Vitest)
- [x] RF-P09 documentação
- [x] `/opsx:archive` (commit pendente)

### 015 — Catálogo de system tools e opt-in por assistant

- **Feature:** [015-system-tools.md](015-system-tools.md) · **Master:** §3 (D-24, D-25), §4 Fase 12, §16 (CA-17), §18 (R-16)
- **Change:** `system-tools-catalog` · **Specs:** `tool-registry` · `agent-engine` · `v1-assistants` · `v1-runs` · `web-frontend`
- **Pré-requisito:** arquivar a 014 (`assistant-scoped-chat`) ✅

- [x] `/opsx:propose system-tools-catalog`
- [x] RF-K01 declaração de system tool no assistant
- [x] RF-K02 modo `all` (padrão)
- [x] RF-K03 modo `declared`
- [x] RF-K04 `calculate`
- [x] RF-K05 `date_calc`
- [x] RF-K06 `convert_timezone`
- [x] RF-K07 front: caixas de seleção no editor e cadeado na sidebar
- [x] RF-K08 testes
- [x] RF-K09 documentação
- [x] `/opsx:archive` (commit pendente)

### 016 — Gerador de tools com o modelo

- **Feature:** [016-gerador-de-tools.md](016-gerador-de-tools.md) · **Master:** §3 (D-26), §4 Fase 13, §11, §16 (CA-18), §18 (R-17)
- **Change:** `tool-generator` · **Specs:** `tool-registry` · `web-frontend`
- **Pré-requisito:** arquivar a 015 (`system-tools-catalog`) ✅

- [x] `/opsx:propose tool-generator`
- [x] RF-G01 rota `POST /tools/generate`
- [x] RF-G02 modelo informado ou global
- [x] RF-G03 validação da entrada
- [x] RF-G04 validação da resposta e nova tentativa
- [x] RF-G05 erros do LLM
- [x] RF-G06 sidebar: **Generate** no modal de nova tool
- [x] RF-G07 editor de assistant: painel **Generate tool**
- [x] RF-G08 testes
- [x] RF-G09 documentação
- [x] `/opsx:archive` (commit pendente)

### 017 — Persistência no PostgreSQL e auditoria

- **Feature:** [017-postgres-persistencia.md](017-postgres-persistencia.md) · **Master:** §3 (D-27, D-28, Q-7), §4 Fase 14, §6, §8.4, §11, §16 (CA-19), §18 (R-18)
- **Change:** `postgres-store` · **Specs:** nova `persistence` · nova `audit-log` · `delivery`
- **Pré-requisito:** arquivar a 016 (`tool-generator`) ✅

- [x] `/opsx:propose postgres-store` (reescrita da `redis-conversation-store` em 2026-10-28)
- [x] RF-B01 `AGENT_STORE` memory/postgres e `DATABASE_URL`
- [x] RF-B02 assistants e tools no banco
- [x] RF-B03 conversas e runs no banco
- [x] RF-B04 importação dos arquivos de `data/`
- [x] RF-B05 retomada depois do restart
- [x] RF-B06 auditoria
- [x] RF-B07 `GET /audit/events`
- [x] RF-B08 banco fora do ar
- [x] RF-B09 compose (perfil `postgres`), Railway e testes
- [x] RF-B10 documentação
- [x] `/opsx:archive` + commit

### 018 — Streaming das respostas ✅

- **Feature:** [018-streaming-respostas.md](018-streaming-respostas.md) · **Master:** §3 (D-29), §4 Fase 15, §11, §16 (CA-20), §18 (R-19)
- **Change:** [`archive/2026-10-29-chat-streaming`](../../openspec/changes/archive/2026-10-29-chat-streaming/) · **Specs:** `sync-api` · `llm-providers` · `web-frontend` · `audit-log`
- **Pré-requisito:** arquivar a 017 (`postgres-store`) ✅

- [x] `/opsx:propose chat-streaming`
- [x] RF-E01 `stream: true` no `/chat` e no `/tools/result`
- [x] RF-E02 eventos `delta`, `message`, `tool_call`, `error`
- [x] RF-E03 system tools no meio do stream
- [x] RF-E04 erros antes e depois do stream
- [x] RF-E05 gravação e desconexão
- [x] RF-E06 `ttft_ms`
- [x] RF-E07 provedores com `StreamingChatModel`
- [x] RF-E08 proxy sem buffer
- [x] RF-E09 front
- [x] RF-E10 testes e documentação
- [x] `/opsx:archive` + commit

## 4b. Ajustes da versão 1 (PRDs 01 a 10)

Saíram da [revisão da versão 1](../prds/08-revision-adjusts-version-01.md). Cada PRD fica em `docs/prds/`.
Atualizado em 2026-12-19, com tudo até o PR #52 na `main`. Os PRDs 12 a 16 estão na [visão geral](#1-visão-geral), como as features 024 a 028.

| PRD | Assunto | Change OpenSpec | Status |
| --- | --- | --- | --- |
| [01](../prds/01-windows-and-proxy-fixes.md) | Build no Windows e erro 502 | `windows-and-proxy-fixes` | ✅ arquivada em 2026-12-08 |
| [02](../prds/02-playground-polish.md) | Ajustes do playground | `playground-polish` | ✅ arquivada em 2026-12-09 |
| — | Tools internas do servidor | `internal-tools` | ✅ arquivada em 2026-12-09 |
| [04](../prds/04-zero-config-secrets.md) | Chaves geradas pelo servidor | `zero-config-secrets` | ✅ arquivada em 2026-12-10 |
| — | Seletor sem modelos só de imagem, aviso de "no tools", log do erro do provedor, ordem por preço | `chat-model-filter` | ✅ arquivada em 2026-12-10 |
| [10](../prds/10-model-ranking.md) | Escolher o modelo pelo melhor custo-benefício | `model-ranking` | ✅ arquivada em 2026-12-22 |
| [09](../prds/09-clearer-env.md) | Nomes de variáveis mais claros e `.env.example` enxuto | `clearer-env` | ✅ arquivada em 2026-12-24 (#85); falta renomear as variáveis na Railway |
| [06](../prds/06-default-ports.md) | Portas padrão | `default-ports` | ✅ arquivada em 2026-12-26 (#88): portas 3947/8947 e compose só em `127.0.0.1` |
| [05](../prds/05-provider-keys-in-ui.md) | Chave do provedor pela tela | `provider-keys-in-ui` | ✅ entregue no #64 e arquivada em 2026-12-22, sem spec |
| [07](../prds/07-assistant-onboarding.md) | Onboarding de assistants | `assistant-onboarding` | ✅ arquivada em 2026-12-22 |
| [03](../prds/03-chat-image-reading.md) | Leitura de imagens no chat | `chat-image-reading` | 📝 só a proposta (sem tarefas) |
| [17](../prds/17-editor-assistants.md) | Assistant de IA nos editores de SQL e de tools, e seletor de propriedades | `editor-assistants` | 💡 ideia registrada |
| [18](../prds/18-openai-responses-api.md) | Tools nos modelos GPT-5.6 e GPT-6 | `openai-responses-api` | 💡 ideia registrada |
| [19](../prds/19-export-and-migration.md) | Exportar e migrar a instalação, com os canais | `export-and-migration` | 💡 ideia registrada |
| [20](../prds/20-postgres-connections.md) | Conexões Postgres mais fáceis de corrigir | `connection-fixes` | 💡 ideia registrada |
| [21](../prds/21-flow-editor-without-channel.md) | Criar tools no editor sem precisar de um canal | `flow-editor-without-channel` | 💡 ideia registrada |
| [22](../prds/22-stop-a-run.md) | Parar uma resposta em andamento, no playground e nos canais | `stop-run` | ✅ arquivada em 2026-12-19 |
| [23](../prds/23-temperature-and-top-p.md) | Temperature e top P: avaliar, slider e limite | `sampling-controls` | 💡 ideia registrada |
| [24](../prds/24-channels-polling.md) | Menos chamadas repetidas na tela Channels | `lighter-polling` | 💡 ideia registrada |
| [25](../prds/25-channel-settings-in-editor.md) | Todas as configurações do canal visíveis no editor | `channel-settings-in-editor` | 💡 ideia registrada |
| [26](../prds/26-model-picker-thinking-and-retired.md) | Seletor de modelos: raciocínio e aviso de modelo fora da lista | `model-picker-status` | 💡 ideia registrada |
| [27](../prds/27-chat-markdown-and-formulas.md) | Markdown e fórmulas LaTeX no chat | `chat-formatting` | 💡 ideia registrada |
| [28](../prds/28-debug-panel.md) | Painel de debug no chat: linha do tempo, pedido ao modelo, cópia do JSON e cURL | `debug-panel` | 💡 ideia registrada |
| [29](../prds/29-mcp-client.md) | Servidores MCP no assistant: conexão, escolha das tools e execução na run | `mcp-client` | ✅ etapa 1 arquivada em 2026-12-29; Notion e OAuth ficam para depois |
| [30](../prds/30-contact-identity.md) | Identidade do contato nas tools e verificação do cliente | `contact-identity` | 💡 ideia registrada |
| [31](../prds/31-mcp-flow-node.md) | Nó MCP no editor de fluxos | `mcp-flow-node` | 💡 ideia registrada |
| [32](../prds/32-admin-keys.md) | Chaves de cliente e de administrador | `admin-keys` | 💡 ideia registrada |
| [33](../prds/33-usage-limits.md) | Limites de uso por contato, canal e chave, e canais fechados por padrão | `usage-limits` | 💡 ideia registrada |
| [34](../prds/34-knowledge-bases.md) | Bases de conhecimento (RAG) e `file_search` da OpenAI | `knowledge-bases` | ✅ arquivada em 2026-12-28, sem a pergunta por um canal |
| [35](../prds/35-ci-security-scans.md) | Verificações de segurança no CI: CodeQL, Trivy e ZAP | `ci-security-scans` | 🚧 em andamento |
| [11](../prds/11-ai-finops.md) | Custos de IA (FinOps for AI): gasto por mensagem, por thread e total | `ai-finops` | ✅ arquivada em 2026-12-10 |

### Feito em 2026-12-10

- [x] `zero-config-secrets` conferida e arquivada; specs da `clearer-env` mantêm os cenários arquivados
- [x] Seletor marca modelos que geram imagem (**image output**) e que não aceitam tools (**no tools**)
- [x] Modelo sem tools: as system tools ficam de fora; tools declaradas dão `tools_not_supported`; recusa do provedor faz o servidor lembrar o modelo e tentar de novo sem tools
- [x] Log mostra o motivo da falha do modelo, sem chaves (`SecretMasker`)
- [x] Seletor ordena só texto primeiro e por preço por token; `chat-model-filter` arquivada
- [x] `model-ranking`: inteligência (Artificial Analysis, via OpenRouter) e popularidade (top semanal) em `GET /v1/models`, com `scores_info`
- [x] `model-ranking`: modelos diretos da OpenAI, Anthropic, Gemini e xAI recebem nota e preço do mesmo modelo na lista pública da OpenRouter (`AGENT_MODEL_SCORES`), inclusive os ids da Anthropic com data (`claude-opus-4-5-20251101` → `claude-opus-4.5`)
- [x] `model-ranking`: "Sort by" (Best value, Quality, Popular, Price), seção **Free (for testing)**, IQ no card e rodapé com o significado do IQ e links para os rankings
- [x] `model-ranking`: abas na ordem Text (padrão: responde só em texto), Image, OCR e All
- [x] `model-ranking`: lista curada de áudio (`GET /models/audio`) nas sugestões de transcrição e voz
- [x] Chave da Anthropic no `.env`: 14 modelos listados, todos com preço
- [x] Testes: backend 772 e front 95 verdes; `openspec validate model-ranking --strict` válido

### Feito até 2026-12-19

- [x] Features 024 a 029 e os PRs até o #52 na `main`
- [x] `temperature` e `top_p` não vão mais para os modelos da OpenAI que os recusam
- [x] Conexão com um projeto Supabase real pelo Session pooler, com uma tool publicada respondendo
- [x] Editor de fluxos: aviso de campo de `msg` que nada preenche e botão **Add :name** para o parâmetro que falta no SQL (falta conferir na tela)

### Ordem para fechar a versão

1. [x] Conferir na tela e arquivar as 7 changes abertas. Arquivadas em 2026-12-22: `playground-runs`, `parallel-tool-calls`, `assistant-onboarding` e `model-ranking`; `run-log` em 2026-12-23; `table-viewer` e `flow-tool-sync` em 2026-12-27, depois da conferência no navegador
2. [x] PRD 22: parar uma resposta em andamento
3. [ ] PRD 21: criar tools no editor sem precisar de um canal
4. [ ] PRD 17, só o seletor de propriedades
5. [ ] PRD 23: avaliação de temperature e top P, slider e limite
6. [ ] PRD 20: conexões Postgres e passo a passo do Supabase
7. [ ] PRD 24, itens 1 e 2: menos chamadas na tela Channels
8. [x] PRDs 05, 06 e 09: chave do provedor pela tela (#64), portas padrão (#88) e nomes das variáveis (#85)

Para a versão seguinte: PRD 18 (tools no GPT-5.6 e GPT-6; antecipar se esses modelos forem usados), o resto do 17 (IA nos editores), 19 (exportar e migrar) e 03 (imagens no chat).

### Sequência combinada em 2026-12-26

Ordem para terminar tudo, com o esforço estimado (dias de trabalho, com revisão e teste na tela). Total das fases 0 a 5: cerca de 22 a 30 dias.

- [x] **Fase 0 — Limpeza (0,5 d)**
  - [x] Arquivar a `default-ports`
  - [x] Remover o worktree e a stack de teste do web chat
  - Railway: renomear as variáveis fica para o fim (só há um cliente); ver "Só o usuário"
  - [x] Decidir a #65 (hero do site com o GIF) e a #86 (PRDs de MCP, identidade de contato, chaves admin e limites de uso)
- [x] **Fase 1 — Fechar o que está pela metade (2 a 3 d), arquivadas em 2026-12-27:** `flow-tool-sync` (5 tarefas) e `table-viewer` (8 tarefas; a 8.2 precisa de um projeto Supabase real); conferir na tela e arquivar as duas
- [ ] **Fase 2 — Segurança como base (6 a 8 d):** `ci-security-scans` (PR #108, com o Trivy bloqueando e os headers do nginx; falta o merge e ligar as configurações do GitHub); melhorias rápidas (aviso de senha padrão, `/playground/api-key` só com login, máscara curta da chave); chaves de API com nome, escopo e revogação (a mais cara, 3 a 4 d, pode ir para depois da fase 3)
- [ ] **Fase 3 — Web chat até a PR (2 a 3 d):** branch `feat/web-chat` (já com a `main`); sites permitidos recusando tudo por padrão; unificar `AGENT_WEB_CHAT_PROXY_HOPS` com `AGENT_TRUSTED_PROXIES`; renovação do token (24 h com uso, até 7 dias); CHANGELOG e `docs/security.md`; arquivar `web-channel` e `web-channel-security`
- [ ] **Fase 4 — Fechar a versão (6 a 8 d):** `chat-image-reading` (PRD 03); PRD 21; PRD 17 (seletor de propriedades); PRD 23; PRD 20; PRD 24, itens 1 e 2
- [ ] **Fase 5 — Backlog de tela (5 a 7 d):** visual de Channels e copiar o resultado; API › Calls (linha do tempo, detalhe de cada chamada, **Copy curl**); os itens pequenos do backlog abaixo; specs pendentes; coleção do Postman
- **Depois:** PRDs 18, 19 e o resto do 17; as PRDs da #86; documentação da API e do site em pt-BR
- **Só o usuário:** no fim, renomear as variáveis na Railway (backend → `AGENT_API_KEYS`; front `AGENT_API_KEY` → `AGENT_PLAYGROUND_KEY`, tarefa 5.3 da `clearer-env`); crédito na OpenAI; projeto Supabase para a 8.2 da `table-viewer`; bot real do Telegram (019 a 022); configurações de segurança do GitHub (fase 2)

### O que falta

- [x] `model-ranking` 5.3: conferir na tela as quatro ordens, a aba Text, a seção de gratuitos e o rodapé
- [x] Commitar a `model-ranking` (código, docs e coleção)
- [x] Colocar crédito na conta da OpenAI: as chamadas falham sem saldo, e a transcrição e a voz usam só modelos da OpenAI. Com saldo, conferido em 2026-12-23: transcrição (`gpt-4o-mini-transcribe`) e voz (`gpt-4o-mini-tts`) com sucesso no Telegram local; a demora vista no teste foi a tool do cliente (item do backlog)
- [x] Abrir a `ai-finops` (PRD 11)
- [x] Aplicar a `ai-finops`: custo gravado na hora da chamada; custo por mensagem, por thread e total; página Costs; `GET /usage/costs`
- [x] Conferir a `ai-finops` na tela, commitar e arquivar
- [x] Modelos novos da Anthropic (Opus 4.7 em diante, Sonnet 5, Haiku 5.5, Fable) recusam `temperature` e `top_p` ("`temperature` is deprecated for this model"): o servidor não manda os dois para eles, `GET /v1/models` traz `supports_sampling: false` e o editor de assistant mostra um aviso; conferido com o Haiku 5.5
- [x] CI: o teste do PDF lento falhava às vezes (`PdfReaderTest`); uma etapa que passa do limite conta como demorada mesmo que termine antes da espera
- [x] Aplicar a `clearer-env` (PRD 09)
- [x] Escrever as tarefas e aplicar `default-ports`
- [ ] Escrever as tarefas e aplicar `chat-image-reading`
- [x] `provider-keys-in-ui`: entregue no #64 (Settings, chaves cifradas, chave da variável de ambiente só de leitura, modelo padrão segue as chaves) e arquivada sem spec
- [x] Enviar as branches e abrir os PRs para a `main` (#16 docs/v1-plan, #17 playground-polish, e o da zero-config-secrets)
- [ ] CA-12 com a Anthropic, agora que há chave (Gemini ainda sem chave), e também com Grok (`XAI_API_KEY`, provedor nativo) e DeepSeek (pela OpenRouter, `openrouter:deepseek/...`; não há provedor nativo)
- [ ] Testes com bot real do Telegram (019 a 022)
- [ ] Notas da Anthropic: alguns modelos (Opus 4.x, Sonnet 4.6) ainda vêm sem IQ, porque a OpenRouter não informa

### Backlog (conferência de 2026-12-22)

**Prioridade (decidido em 2026-12-22):** os dois primeiros itens, a versão em execução e as chamadas da API em Channels, porque sem eles fica difícil testar e depurar na máquina da empresa. Os demais vêm depois.

- [x] **Prioridade 1:** mostrar a versão que está rodando. Hoje nem a tela nem a API dizem qual é: só o log do backend (`Starting AgentServerApplication v...`). Versão e commit no menu do playground (junto de "Signed in as"), em `GET /health` ou numa rota `/version`, e nos labels da imagem Docker; o build pega a versão do `build.gradle`/`package.json` e o commit por `ARG` no Docker, porque o contexto do build não leva o `.git`. Conferir também se front e back estão na mesma versão
- [x] **Prioridade 2:** Channels: ver as chamadas que vieram pela API. Hoje só aparecem os canais (Telegram) e o Playground. As runs do `/v1` (`POST .../runs`) não têm `metadata.source` e não aparecem em lugar nenhum; e um `POST /chat` de um programa cliente é gravado como `source: playground` (`ChatService` → `PlaygroundRuns.start`) e aparece misturado como "Playground input". Proposta: gravar a origem de cada run (playground, api `/chat`, api `/v1`, canal) e qual chave chamou (o hash, como a auditoria já guarda em `api_key_hash`), e uma aba **API** em Channels com a mesma linha e o mesmo `RunLog` do Playground
- [ ] Aviso de instructions salvas mais didático (`NewChatNotice`): primeiro o que fazer (abrir um chat novo para ver o efeito), depois o porquê (a conversa antiga puxa o estilo de antes) e, por último, o caso dos canais
- [ ] Ao criar um assistant com a conversa de outro aberta, um aviso que oferece começar uma conversa com o novo, em vez de deixar o usuário procurar **New thread** no menu
- [ ] Channels, linha do playground expandida: chips das tools e ícones alinhados à esquerda; hoje a coluna da direita (`text-right`, `justify-end`) quebra com nomes longos
- [ ] Botão de copiar o log de cada run (`RunLog`), em texto legível: modelo, chamadas com tokens, argumentos e resultado das tools
- [ ] `RunLog`: "The answer was sent to the contact (step 3)" não faz sentido numa run do playground
- [ ] Tool de exemplo `get_order_status`: a descrição usa `A-1001` e o teste do playground usa `A1002`; alinhar o exemplo e o roteiro
- [ ] Settings: conferir a chave no provedor antes de salvar e mostrar o motivo da recusa (estava na proposta `provider-keys-in-ui`)
- [ ] Spec `provider-keys`: o #64 não escreveu a spec das rotas `/providers` e da tela Settings
- [ ] Specs `sync-api` e `v1-threads-messages` com avisos do `openspec validate --strict` (requisitos com mais de 500 caracteres)
- [ ] Editor de tool: permitir renomear uma tool existente (hoje o campo Name fica desativado em `Sidebar.tsx` e é preciso remover e criar de novo). No assistant, trocar pelo nome antigo; a tool de fluxo continua sendo renomeada no Tool (input) do fluxo, e o nome novo não pode repetir outro do assistant nem de um fluxo
- [ ] Editor de tool: colar a definição inteira (`{"type":"function","function":{...}}` ou `{name, description, parameters}`) e preencher Name, Description e Parameters de uma vez; hoje o campo aceita só o JSON Schema de `parameters`
- [ ] Menu de threads (`ThreadMenu`): mostrar o id curto de cada thread na listagem e um botão de copiar o id inteiro; hoje a busca aceita o id, mas ele só aparece no tooltip do título e no cabeçalho do **Thread History**, sem botão de copiar. O **Thread History** também fica escondido (ícone só no hover da linha): deixar mais fácil de achar, com o copiar no cabeçalho dele
- [ ] Coleção da API (Postman, `docs/collection/generate.py`): `{{thread_id}}` e `{{conversation_id}}` são preenchidos pela resposta de quem cria a thread (`POST /v1/threads`, `POST /v1/threads/runs`, `POST /threads`), o que é bom, mas não há como apontar para outra thread já existente sem editar as variáveis da coleção à mão. Oferecer um jeito (uma requisição "usar esta thread" que lê o id de uma lista ou de um parâmetro, ou instruções na descrição da coleção). E explicar que `conversation_id` (API síncrona) e `thread_id` (`/v1`) são o mesmo id da mesma thread com dois nomes, ou usar uma variável só
- [ ] **Thread History** (painel aberto pelo botão da thread): botão de copiar o id da thread no cabeçalho, ao lado do id. Complementa o item do `ThreadMenu` acima, que trata da listagem
- [x] Channels › **API**: ao abrir uma run, mostrar a sequência de chamadas que o programa fez em volta dela, para entender a integração: mensagens adicionadas (`POST /v1/threads/{id}/messages`), criação da run, consultas de status, `submit_tool_outputs`/`/tools/result` e cancelamento, com hora e chave. Fica dentro da run, junto do log, porque a lista continua sendo de runs executadas; as chamadas soltas, sem run, ficam fora. A auditoria já grava parte disso (`api_key_hash`, `run_id`); ver o que falta registrar
- [ ] Web chat em outros idiomas: os textos do widget (campo da mensagem, **Enviar**, avisos e erros, em `T` no `web-chat.js`) são fixos em português e aparecem assim também num site em inglês. Proposta: `data-lang="en"` no script
- [ ] Bases de conhecimento: exportar e importar uma base pronta (documentos, trechos e vetores) entre instalações, por exemplo da máquina local para produção, sem pagar a indexação de novo. Hoje só copiando as tabelas `knowledge_*` com `pg_dump`, que leva todas as bases. Conferir na importação: mesmo modelo e dimensões, pgvector 0.7 ou mais novo (`halfvec`) e a chave do provedor de embeddings
- [ ] Settings: cadastrar o token do Apify (vídeos do YouTube) pela tela, cifrado no banco como as chaves dos provedores e valendo na hora. Hoje só existe a variável `APIFY_TOKEN`, lida quando o servidor sobe: em produção, adicionar o primeiro vídeo exige mudar a variável e reiniciar. Proposta: reaproveitar o `SecretCipher`, com a variável de ambiente só de leitura na tela
- [ ] Documentação da API e do site em pt-BR, com estrutura para mais línguas. Hoje só os guias têm pt-BR; a referência da API (~7.400 palavras nas descrições do OpenAPI) e o site (~3.000) estão só em inglês. Proposta: o `generate.py` lê as traduções de arquivos por língua (`i18n/pt-BR.json`), por id do endpoint e do campo, e gera um `openapi.<lang>.yaml`; a página ganha um seletor de língua; o CI aponta a tradução cujo texto em inglês mudou (hash da origem). Tradução por modelo e revisão humana. Depois do pt-BR, o espanhol (revisável por quem fala português, e próximo do público de n8n, WhatsApp e ERP); o chinês só com demanda real
- [ ] Channels: melhorar o visual da exibição dos canais e da run aberta (Telegram, Web, API): hierarquia das seções (entrada, resposta, **Calls**, log), espaçamentos e leitura das linhas; um botão de copiar o resultado (a resposta da run) ao lado dela; e o alinhamento dos botões do cabeçalho e das linhas, que hoje ficam desencontrados
- [ ] Channels › **API** › **Calls**: tudo o que o programa chamou pela API na thread, não só o que fica em volta das runs (por exemplo um `GET …/messages` solto, ou uma thread que nunca teve run), numa linha do tempo da thread, junto do **Thread History**. A cascata por run (latência de cada chamada, modelo com o tempo até o primeiro token, tools e a espera da tool do cliente) já entrou na change `api-run-waterfall`
- [ ] Channels › **API** › **Calls**: clicar numa linha da cascata e ver a entrada e a resposta dela, sem gravar o corpo dos pedidos. O `POST …/messages` mostra o texto da mensagem; o `POST …/runs` mostra o assistant, o modelo e a resposta; o grupo de `GET` da run mostra os status lidos; o `submit_tool_outputs` mostra o resultado de cada tool; o `GET …/messages` mostra as mensagens lidas; `LLM` mostra tokens, TTFT e o que o modelo pediu ou respondeu; `TOOL` mostra argumentos e resultado. Tudo vem da thread, da run e dos passos (`/steps`). O único dado novo é o id do objeto criado em cada `POST` (`msg_…`, `run_…`), gravado no `api_call`. Junto, um botão **Copy curl** em cada linha, que monta o pedido com a rota real (ids da thread e da run) e o corpo reconstruído desses dados, com `Authorization: Bearer $API_KEY` no lugar da chave: a chave nunca aparece. Depois, só se algum caso não for explicado assim (um 400, por exemplo), avaliar gravar o corpo com uma variável de depuração (`AGENT_AUDIT_BODIES`), com corte de tamanho, chaves mascaradas e retenção curta
- [ ] Conexões Postgres de fluxo: certificado da CA para **Verify the certificate** (`verify-full`). Hoje o driver procura `$HOME/.postgresql/root.crt`, que não existe no container (`/app`), e a conexão falha; montar um arquivo só daria uma CA para todas as conexões e não serve no Railway. Proposta (conferência de 2026-12-26):
  - **Formulário:** com *Verify the certificate*, um campo **CA certificate** que aceita arrastar o `.crt`/`.pem`, **Choose file** ou colar o texto `-----BEGIN CERTIFICATE-----`; o navegador lê o texto e o manda com a conexão (não há upload de arquivo). Depois de carregado, um resumo (nome, validade, fingerprint SHA-256) com **Replace** e **Remove**, que volta na edição. Erro se não for um PEM ou se estiver vencido, aviso a menos de 30 dias do vencimento; com Supabase, a dica de onde baixar (Database › Settings › SSL Configuration › Download certificate). Sem certificado em `verify-full`, avisar antes de salvar
  - **Backend:** valida o PEM com X.509 do Java ao salvar e no **Test** (rota de rascunho incluída) e devolve o resumo; erros de verificação em palavras simples (CA errada, host diferente do certificado)
  - **Armazenamento:** junto da conexão, persistente: coluna nova em `flow_connections` (migração Flyway) ou campo no `flow-connections.json` no modo sem banco. Em texto, porque uma CA é pública (a senha continua no `SecretCipher`)
  - **Uso:** o PEM é escrito num arquivo de trabalho por conexão, numa pasta temporária do backend, e passado como `sslrootcert` ao driver; refeito quando falta, apagado ao trocar ou remover, com `pools.evict` como na edição. Cada conexão tem a sua CA
- [x] Canal com tool do cliente (bug visto em 2026-12-23 no Telegram local): o Bookstore Assistant tinha `get_order_status` (tool do cliente, do `tools.json`) e o fluxo `consultar_pedido_loja` para a mesma coisa. O modelo escolheu `get_order_status`, a run ficou em `requires_action` sem ninguém para enviar o resultado e só expirou após 600 s (`AGENT_RUN_EXPIRES`); as mensagens seguintes do contato ficaram `queued` atrás dela (o canal responde um contato por vez) e o contato recebeu só o aviso genérico de falha. Proposta (change `channel-client-tools`): (1) aviso no nó **2. Run** quando o assistant tem tools do cliente, que no canal esperam um programa; (2) opção no canal, ligada por padrão, de responder na hora a tool do cliente com um erro ("tool não disponível neste canal") para o modelo seguir com outra tool ou em texto, mantendo a espera para quem usa o **Resultado de tool** da tela ou um programa externo; (3) mais informação ao expandir a linha: que a run está esperando a tool (nome, argumentos, desde quando e quando expira) e, ao expirar, o motivo (hoje uma run `expired` não tem `last_error` e a linha não mostra nada), também nas mensagens `queued` presas atrás dela. **Feito em 2026-12-29:** prazo de `AGENT_CHANNELS_CLIENT_TOOL_WAIT` (30 s) em vez da opção por canal; o aviso no nó **2. Run** e os detalhes da espera na linha ficaram de fora
- [ ] Chat, gravação de áudio: um mini gráfico do nível do microfone ao lado do contador enquanto grava, para mostrar que o áudio está chegando (microfone errado ou mudo aparece na hora, e não só depois da transcrição). Hoje `useRecorder` só conta os segundos; um `AnalyserNode` (Web Audio) no mesmo stream dá o nível, desenhado em barras ou numa onda pequena, sem gravar nada a mais

---

## 5. Specs do OpenSpec

| Capability | Criada/alterada por | Status |
| --- | --- | --- |
| [`sync-api`](../../openspec/specs/sync-api/spec.md) | 001 (criada) · 004 (`/chat` com o modelo) · 005 (modifica) · 018 (streaming) | ✅ existe |
| [`error-handling`](../../openspec/specs/error-handling/spec.md) | 001 (criada) · 007 (formato /v1, feito) | ✅ existe |
| [`llm-health-check`](../../openspec/specs/llm-health-check/spec.md) | 010 (criada) · 002 (`?model=`) · 006 (proteção) | ✅ existe |
| [`llm-providers`](../../openspec/specs/llm-providers/spec.md) | 002 · 018 (streaming) | ✅ existe |
| [`tool-registry`](../../openspec/specs/tool-registry/spec.md) | 003 | ✅ existe |
| [`agent-engine`](../../openspec/specs/agent-engine/spec.md) | 004 | ✅ existe |
| [`api-auth`](../../openspec/specs/api-auth/spec.md) | 006 | ✅ existe |
| [`v1-assistants`](../../openspec/specs/v1-assistants/spec.md) | 007 · 009 (`tool_resources`) · 013 (armazenamento) | ✅ existe |
| [`v1-threads-messages`](../../openspec/specs/v1-threads-messages/spec.md) | 007 · 008 · 009 (campos neutros) | ✅ existe |
| [`v1-runs`](../../openspec/specs/v1-runs/spec.md) | 008 · 009 (campos neutros) | ✅ existe |
| [`api-contract`](../../openspec/specs/api-contract/spec.md) | 009 | ✅ existe |
| [`delivery`](../../openspec/specs/delivery/spec.md) | 009 · 017 (Postgres no compose e no CI) | ✅ existe |
| [`e2e-node-red`](../../openspec/specs/e2e-node-red/spec.md) | 009 | ✅ existe |
| [`web-frontend`](../../openspec/specs/web-frontend/spec.md) | 011 · 013 (tela de assistants) · 018 (streaming) | ✅ existe |
| [`persistence`](../../openspec/specs/persistence/spec.md) | 017 (criada) | ✅ existe |
| [`audit-log`](../../openspec/specs/audit-log/spec.md) | 017 (criada) · 018 (`ttft_ms`) | ✅ existe |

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
- [x] Q-7 PostgreSQL para tudo (D-27) → 017
- [x] Q-8 `agent.api-keys` vazio → sobe e responde 401
- [x] Q-10 síncrono e /v1 → compartilham threads
- [x] D-15 monorepo `backend/` + `frontend/`; front sem histórico do repo Python
- [x] D-16 front via proxy de mesma origem que injeta a chave (sem CORS, chave fora do navegador)
- [x] D-17 `GET /models` no backend para o seletor do front
- [x] Q-11 CI do front com `tsc`, Vitest e build
- [x] Q-12 basic auth opcional no nginx
- [x] Q-13 Tailwind 4 no build do Vite
- [x] Q-14 um `.env` na raiz
- [x] D-18 Node-RED de integração em projeto separado, via rede Docker de nome fixo
- [x] D-19 Node-RED 5 (`5.0.9`, imagem oficial) no E2E e na integração
- [x] D-20 assistants continuam no arquivo JSON, com volume persistente
- [x] D-21 front lista e faz CRUD dos assistants pelo `/v1`, via proxy (revisada: era somente leitura)
- [x] D-22 thread sem assistant (como na OpenAI); `assistant_id` em cada `/chat`
- [x] D-23 `GET /threads/summaries` para o menu de threads
- [x] D-24 system tools opt-in por assistant, `system-mode` `all`/`declared`
- [x] D-25 `calculate`, `date_calc`, `convert_timezone`; nada com acesso externo
- [x] D-26 gerador de tools com o modelo atual (`POST /tools/generate`), sem gravar
- [x] D-27 tudo no PostgreSQL com `AGENT_STORE=postgres`; Redis só com várias réplicas (revisada em 2026-10-28: era Redis)
- [x] D-28 auditoria em `audit_events` (`GET /audit/events`) e retomada de runs depois do restart
- [x] D-29 streaming por SSE no contrato síncrono; /v1 sem streaming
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
- [x] CA-14 flow no Node-RED 5 do projeto separado completa C1–C8 pela rede compartilhada → 012 (orders e retry com OpenAI real, 2026-11-05)
- [x] CA-15 assistant cadastrado pelo `/v1` aparece no front e sobrevive a restart → 013
- [x] CA-16 mensagens com assistants diferentes respondem cada uma com o seu, inclusive na mesma thread, e aparecem agrupadas no menu → 014
- [x] CA-17 `declared`: assistant só com `calculate` faz a conta e não recebe `get_current_datetime` → 015
- [x] CA-18 tool gerada pelo front, adicionada ao assistant, leva a um `tool_call` com os parâmetros dela → 016
- [x] CA-19 `AGENT_STORE=postgres`: assistants, tools, conversa e run em `requires_action` sobrevivem ao backend recriado; auditoria com latência e tokens → 017
- [x] CA-20 resposta longa aparece aos poucos pelo nginx; `ttft_ms` menor que `latency_ms` → 018
