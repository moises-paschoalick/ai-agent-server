# 017 — Persistência no PostgreSQL e auditoria

**Fase:** 14 · **Depende de:** 016 · **Change OpenSpec sugerida:** `postgres-store`
**Fonte:** `docs/prds/agentcore-master-spec.md` §3 (D-27, D-28, Q-7), §4 Fase 14, §6, §8, §11, §16 (CA-19), §18 (R-18)

## Objetivo

Hoje um restart ou redeploy apaga as threads, as mensagens e as runs, porque elas ficam só na memória do backend. Assistants e tools ficam em arquivo e só sobrevivem se existir um volume. Com esta fase, tudo passa a ficar num PostgreSQL:
- assistants e tools;
- threads, mensagens e runs;
- uma trilha de auditoria com cada chamada ao modelo e cada tool, com latência e tokens.

O Postgres vira a fonte da verdade do backend e já fica pronto para o pgvector do RAG, numa fase futura. A memória continua sendo o padrão, para rodar sem dependência nova.

## Por que Postgres e não Redis

- **O gargalo da resposta é o modelo, não o banco.** Ler o histórico leva milissegundos, e a chamada ao LLM leva segundos. Um cache em Redis não muda o tempo percebido; o que muda é o streaming (018) e enviar menos tokens.
- **Um banco só** guarda tudo, com transação, backup gerenciado na Railway, consultas para relatório e a extensão `vector` para embeddings.
- **O Redis fica para depois**, quando houver várias réplicas: lock distribuído por thread, flag de cancelamento, pub/sub do streaming entre réplicas e rate limit. Ele nunca vira fonte da verdade.

## Situação atual

- **Conversas e runs:**
  - `ConversationStore` (threads, metadata e mensagens) e `RunStore` (runs, índice por thread e flags de cancelamento) são mapas em memória;
  - um restart apaga tudo, e os clientes recebem 404 e começam outra thread.
- **Assistants e tools:**
  - `AssistantRepository` e `ToolRepository` gravam `data/assistants.json` e `data/tools.json` com `AtomicJsonFile`;
  - na Railway, isso só persiste com o volume `/app/data`, que ainda não foi criado.
- **Auditoria:** não existe. A única medida de latência é o `metadata.latency_ms` da resposta do `/chat`, que não fica guardado.
- **Concorrência:** o lock por thread (`ThreadLocks`) e o worker de runs são locais da instância.

## Escopo

**Dentro:**
- **Escolha do armazenamento:**
  - `AGENT_STORE` = `memory` (padrão: arquivos e memória, como hoje) ou `postgres`;
  - a conexão vem de `DATABASE_URL`, que aceita o formato da Railway (`postgresql://user:senha@host:porta/db`) e o JDBC (`jdbc:postgresql://...`);
  - qualquer outro valor de `AGENT_STORE` impede a subida.
- **Tudo no Postgres** com `postgres`: assistants, tools, threads, mensagens, runs e auditoria. Os arquivos de `data/` deixam de ser usados.
- **Interfaces:**
  - `ConversationStore`, `RunStore`, `AssistantRepository` e `ToolRepository` viram interfaces;
  - as implementações atuais (memória e arquivo) continuam, e a nova é em Postgres;
  - o comportamento observável é o mesmo, e a mesma bateria de testes roda contra as duas.
- **Migrations:**
  - Flyway versionado em `db/migration`, aplicado na subida;
  - as tabelas estão em [Detalhes](#detalhes).
- **Importação na primeira subida:**
  - com tabelas vazias e os arquivos de `data/` presentes, os assistants e as tools são importados com os mesmos ids, para os `assistant_id` dos flows do Node-RED continuarem valendo;
  - sem arquivo, as tools vêm do seed atual;
  - com dados no banco, a importação não roda.
- **Auditoria:**
  - um evento por chamada ao modelo (`llm_call`): modelo, latência, tokens, resultado e código de erro;
  - um evento por tool executada (`tool_call`): nome, tipo (`system` ou `client`) e duração da system tool;
  - um evento por mudança de status de run (`run_status`);
  - um evento por criação, edição ou remoção de assistant, de tool e de thread (`assistant_*`, `tool_*`, `thread_deleted`);
  - cada evento guarda thread, run, assistant e a chave que chamou, como um hash curto e nunca a chave em si;
  - **o conteúdo das mensagens não entra na auditoria;**
  - os eventos sobrevivem à remoção da thread;
  - retenção em `AGENT_AUDIT_RETENTION` (padrão 90 dias), com limpeza diária.
- **Consulta da auditoria:**
  - `GET /audit/events` no contrato síncrono, com filtros `thread_id`, `run_id`, `assistant_id`, `type`, `since` e `limit` (padrão 50, máximo 500), do mais novo para o mais antigo;
  - com `memory`, os últimos 1.000 eventos ficam em memória, então a rota funciona igual.
- **Retomada depois de um restart:**
  - runs em `queued` ou `in_progress` passam a `failed`, com `last_error` `server_error` "The server restarted while the run was in progress.";
  - `requires_action` continua válida, e `submit_tool_outputs` retoma a run;
  - as runs expiradas seguem a regra atual de `expires_at`.
- **Banco fora do ar:**
  - com `postgres` e banco inacessível, a aplicação não sobe, com mensagem que cita `DATABASE_URL` sem a senha;
  - durante a execução, um erro do banco vira 503 `service_unavailable` com mensagem genérica;
  - `GET /health` continua `UP` (liveness).
- **Pronto para pgvector:**
  - o compose usa a imagem `pgvector/pgvector:pg17`;
  - o README da Railway indica o template de Postgres com pgvector;
  - a subida loga se a extensão `vector` está disponível;
  - criar a extensão e as tabelas de embeddings é da fase de RAG.
- **Compose:**
  - serviço `postgres` no perfil `postgres`, com volume `agentcore-pg` e sem porta publicada;
  - o README mostra como subir com `AGENT_STORE=postgres`.
- **Railway:** README com o serviço Postgres, `DATABASE_URL=${{Postgres.DATABASE_URL}}` no backend e o aviso de que o volume `/app/data` deixa de ser necessário.
- **Testes:**
  - suíte de contrato dos quatro stores nas duas implementações, com Postgres por Testcontainers (pulada sem Docker);
  - restart simulado com dois contextos sobre o mesmo banco;
  - importação dos arquivos;
  - auditoria;
  - o CI roda tudo, porque o runner do GitHub tem Docker.

**Fora:**
- **Várias réplicas do backend:** o lock e o worker continuam locais. Fica para uma fase com Redis (lock distribuído, cancelamento e pub/sub).
- **Cache em Redis** na frente do Postgres.
- **RAG e embeddings:** a extensão `vector`, as tabelas e a busca são de outra fase.
- **Expiração automática de threads:** elas ficam até serem removidas.
- **Migrar as conversas em memória** na troca para `postgres`: elas se perdem no restart, como hoje.
- **Cortar ou resumir o histórico enviado ao modelo.**
- **Tela de auditoria no front:** a rota fica disponível, e a tela pode vir depois.

## Requisitos

| ID | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-B01 | Escolha do store | `AGENT_STORE=memory` (padrão) mantém o comportamento atual; `postgres` usa `DATABASE_URL` (formato da Railway ou JDBC); outro valor impede a subida com mensagem que cita `AGENT_STORE` |
| RF-B02 | Assistants e tools no banco | Com `postgres`, criar, editar e remover assistants e tools pelo `/v1` e pelo `/tools` funciona igual e sobrevive ao restart, sem volume no backend |
| RF-B03 | Conversas e runs no banco | Threads, metadata, mensagens (inclusive tool calls, resultados e `assistant_id`), resumo, histórico e runs voltam iguais depois de reiniciar |
| RF-B04 | Importação | Primeira subida com tabelas vazias importa `assistants.json` e `tools.json` com os mesmos ids; sem arquivo, as tools vêm do seed; com dados no banco, nada é importado |
| RF-B05 | Retomada | Depois do restart, runs `queued`/`in_progress` viram `failed` (`server_error`); `requires_action` aceita `submit_tool_outputs` e completa |
| RF-B06 | Auditoria | Eventos `llm_call`, `tool_call`, `run_status`, `assistant_*`, `tool_*` e `thread_deleted`, com latência, tokens e hash da chave, sem conteúdo de mensagem; sobrevivem à remoção da thread; retenção por `AGENT_AUDIT_RETENTION` |
| RF-B07 | Consulta da auditoria | `GET /audit/events` com filtros e `limit` (máximo 500), do mais novo para o mais antigo; com `memory`, os últimos 1.000 eventos |
| RF-B08 | Banco fora do ar | Com `postgres`, a subida falha com mensagem que cita `DATABASE_URL` sem a senha; em execução, 503 `service_unavailable` genérico; `GET /health` continua `UP` |
| RF-B09 | Compose, Railway e testes | Perfil `postgres` no compose (imagem com pgvector); README local e Railway; suíte de contrato nas duas implementações com Testcontainers; CI com Docker |
| RF-B10 | Documentação | README (`AGENT_STORE`, `DATABASE_URL`, `AGENT_AUDIT_RETENTION`, auditoria, limite de uma réplica), `.env.example`, master spec (§6, §8, §11, Q-7) |

## Detalhes

**Tabelas** (migration `V1__init.sql`):

| Tabela | Colunas principais | Observação |
| --- | --- | --- |
| `assistants` | `id` PK, `seq`, `created_at`, `updated_at`, `body` json | o objeto do `/v1` inteiro em `body` |
| `tools` | `name` PK, `seq`, `created_at`, `updated_at`, `body` json | a `ToolDefinition` |
| `threads` | `id` PK, `created_at`, `updated_at`, `metadata` jsonb | `updated_at` ordena o resumo |
| `messages` | `seq` bigserial PK, `id` único, `thread_id` FK (cascade), `role`, `run_id`, `assistant_id`, `created_at`, `body` json | índice `(thread_id, seq)`; a ordem é a do `seq` |
| `runs` | `id` PK, `seq`, `thread_id` FK (cascade), `status`, `created_at`, `updated_at`, `body` json | índices `(thread_id, seq)` e `(status)` |
| `audit_events` | `id` bigserial PK, `at` timestamptz, `type`, `thread_id`, `run_id`, `assistant_id`, `api_key_hash`, `model`, `latency_ms`, `prompt_tokens`, `completion_tokens`, `total_tokens`, `tool_name`, `outcome`, `error_code`, `detail` jsonb | sem FK, para sobreviver à remoção; índices `(at)`, `(thread_id, at)` e `(run_id)` |

- **Por que `json` com colunas de busca:** o formato dos objetos (assistant, run, mensagem) muda com o contrato da OpenAI. As colunas cobrem só o que é filtrado ou ordenado, e o resto fica em `body`. O `body` é `json`, e não `jsonb`, porque o `jsonb` reordena as chaves e o JSON Schema das tools precisa voltar na ordem enviada. Os records de domínio são gravados direto; campos novos entram como opcionais, e um teste com JSON fixo protege o formato.
- **Acesso:** Spring JDBC (`JdbcClient`), HikariCP e o driver do Postgres, sem JPA. O JSON é feito pelo `JsonMapper` (Jackson 3) do projeto.
- **Memória sem banco:** com `memory`, o DataSource e o Flyway não sobem. As auto-configurações ficam desligadas, e a configuração do store cria os dois só com `postgres`.
- **Transações:**
  - as escritas compostas (mensagem com tool calls e fechamento de pendentes, run com mudança de status e evento de auditoria) rodam numa transação;
  - o `ThreadLocks` local continua serializando a thread, como hoje.
- **Auditoria fora do caminho crítico:**
  - o evento é gravado depois da resposta do modelo, numa fila com um worker virtual;
  - se a gravação falhar, a resposta ao cliente não falha: o erro vai para o log em WARN.
- **Hash da chave:** os primeiros 12 caracteres do SHA-256 da chave Bearer. Isso basta para separar clientes sem permitir recuperar a chave.

**Exemplo de evento:**

```json
{"id": 1832, "at": "2026-11-03T14:02:11Z", "type": "llm_call",
 "thread_id": "thread_abc", "run_id": null, "assistant_id": "asst_123",
 "api_key_hash": "9f2c41d07a1b", "model": "openai:gpt-5.4-mini",
 "latency_ms": 2140, "prompt_tokens": 812, "completion_tokens": 64, "total_tokens": 876,
 "tool_name": null, "outcome": "tool_call", "error_code": null}
```

**Exemplo de uso para achar o gargalo:**

```
GET /audit/events?thread_id=thread_abc&type=llm_call
→ quanto cada chamada ao modelo levou e quantos tokens de entrada levou junto
```

## Critérios de aceite globais cobertos

- **CA-19:** com `AGENT_STORE=postgres` e o backend recriado (`docker compose up -d --force-recreate backend`, sem volume `/app/data`):
  - os assistants, as tools e uma conversa feita no front continuam;
  - uma run do Node-RED em `requires_action` completa com `submit_tool_outputs`;
  - `GET /audit/events` mostra a latência e os tokens de cada chamada ao modelo da conversa.

## Arquivos afetados

- **backend:**
  - interfaces `ConversationStore`, `RunStore`, `AssistantRepository` e `ToolRepository`, com as implementações atuais renomeadas (`InMemory...`, `File...`);
  - novo pacote `persistence/`:
    - `PostgresConversationStore`, `PostgresRunStore`, `PostgresAssistantRepository` e `PostgresToolRepository`;
    - `StoreConfiguration` (escolha, DataSource, Flyway, `DATABASE_URL`);
    - `FileImporter`;
    - recuperação de runs;
  - novo pacote `audit/`:
    - `AuditEvent`, `AuditLog` (interface), `InMemoryAuditLog` e `PostgresAuditLog`;
    - `AuditController` (`GET /audit/events`);
    - `AuditRetentionJob`;
  - chamadas de auditoria em `AgentRunner`, `RunService`, `RunWorker`, `AssistantService`, `ToolService` e `ThreadController`;
  - `ApiErrorAdvice` (503 do banco);
  - `src/main/resources/db/migration/V1__init.sql`;
  - `build.gradle` (`spring-boot-starter-jdbc`, `flyway-core`, `flyway-database-postgresql`, driver `postgresql`, Testcontainers);
  - `application.properties`;
  - testes de contrato.
- **infra e docs:** `docker-compose.yml` (perfil `postgres`), `.env.example`, README e o workflow do CI do backend.
- **specs:** nova `persistence` (armazenamento, importação, retomada, banco fora do ar), nova `audit-log`, e `delivery` (Postgres opcional no compose e testes com banco no CI).

## Riscos

- **R-18:**
  - **risco:** o banco guarda conversas, prompts e a trilha de auditoria; com credencial vazada ou porta exposta, tudo vaza;
  - **mitigação:**
    - porta não publicada no compose;
    - rede privada da Railway;
    - `DATABASE_URL` nunca logada com senha;
    - a auditoria não guarda o conteúdo das mensagens nem a chave.
- **Formato gravado:**
  - **risco:** mudar `StoredMessage`, `Run` ou `Assistant` pode quebrar a leitura dos dados antigos;
  - **mitigação:** records de domínio gravados com campos novos opcionais, migrations versionadas e um teste de leitura de um JSON fixo.
- **Auditoria cresce sem limite:**
  - **risco:** a tabela de eventos ocupa disco sem parar;
  - **mitigação:** retenção de 90 dias por padrão, limpeza diária e índice em `at`.
- **pgvector ausente na Railway:**
  - **risco:** o template padrão de Postgres pode vir sem a extensão;
  - **mitigação:** esta fase não cria a extensão, só loga se ela existe, e o README indica o template com pgvector.
