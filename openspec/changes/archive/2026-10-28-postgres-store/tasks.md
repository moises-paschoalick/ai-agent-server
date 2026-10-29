# Tasks

## 0. Pré-requisito

- [x] 0.1 Arquivar `tool-generator` (016). Verificar com `openspec list --json` (016 fora das changes ativas)

## 1. Interfaces e configuração

- [x] 1.1 `ConversationStore`, `RunStore`, `AssistantRepository` e `ToolRepository` viram interfaces; as classes atuais viram `InMemoryConversationStore`, `InMemoryRunStore`, `FileAssistantRepository` e `FileToolRepository`; a lógica derivada do histórico vai para um helper estático compartilhado. Verificar com `./gradlew test` (todos os testes atuais verdes, sem mudança de expectativa)
- [x] 1.2 Dependências no `build.gradle`: JDBC, Flyway (`flyway-core`, `flyway-database-postgresql`), driver `postgresql`, Testcontainers. Auto-configurações de DataSource, JDBC e Flyway excluídas. `agent.store.type`/`database-url` e `agent.audit.retention` no `application.properties` (`AGENT_STORE`, `DATABASE_URL`, `AGENT_AUDIT_RETENTION`). `StoreConfiguration`: validação do tipo, conversão da `DATABASE_URL`, Hikari, Flyway e URL mascarada. Testes: tipo inválido, `postgres` sem URL, conversão da URL, banco inacessível sem vazar a senha. Verificar com `./gradlew test`

## 2. Postgres

- [x] 2.1 `V1__init.sql` (seis tabelas e índices), records de persistência, `PostgresAssistantRepository` e `PostgresToolRepository`, com as suítes `AssistantRepositoryContract` e `ToolRepositoryContract` nas duas implementações (Testcontainers `pgvector/pgvector:pg17`). Verificar com `./gradlew test`
- [x] 2.2 `PostgresConversationStore` (transações, ordem por `seq`, resumo numa consulta, cascade na remoção) com a suíte `ConversationStoreContract` e um teste de leitura de JSON fixo. Verificar com `./gradlew test`
- [x] 2.3 `PostgresRunStore` (upsert, índice por thread, flags locais) com a suíte `RunStoreContract`; recuperação na subida (`queued`/`in_progress` → `failed`, `requires_action` intacta); `FileImporter` (tabelas vazias, mesmos ids, seed sem arquivo, nada com dados); log da extensão `vector`; `DataAccessException` → 503 `service_unavailable`. Teste de integração com dois contextos sobre o mesmo banco: conversa com ciclo de tool e run `requires_action` completada depois do "restart". Verificar com `./gradlew test`

## 3. Auditoria

- [x] 3.1 `AuditEvent`, `AuditLog`, `InMemoryAuditLog` (1.000 eventos) e `PostgresAuditLog` (fila limitada e gravação em lote), com a suíte `AuditLogContract`; hash da chave no filtro de autenticação; eventos no `AgentRunner` (`llm_call`, `tool_call`), `RunService`/`RunWorker` (`run_status`), `AssistantService`, `ToolService` e `ThreadController`. Testes: eventos de uma conversa com system tool, nenhum evento com o texto da mensagem nem a chave, eventos depois de remover a thread, falha do log não falha a chamada. Verificar com `./gradlew test`
- [x] 3.2 `GET /audit/events` (filtros, `since`, `limit` de 1 a 500, ordem) e a limpeza diária por `AGENT_AUDIT_RETENTION`. MockMvc da rota e teste da retenção com relógio controlado. Verificar com `./gradlew test`

## 4. Infra e documentação

- [x] 4.1 `docker-compose.yml`: serviço `postgres` (`pgvector/pgvector:pg17`, volume `agentcore-pg`, sem porta publicada, healthcheck `pg_isready`) no perfil `postgres`; `.env.example` com `AGENT_STORE`, `DATABASE_URL` e `AGENT_AUDIT_RETENTION`; workflow de CI confirmado com Docker. Verificar com `docker compose --profile postgres config` e o CI
- [x] 4.2 README (variáveis, uso local, Railway com `${{Postgres.DATABASE_URL}}` e template com pgvector, volume `/app/data` desnecessário com `postgres`, auditoria e `GET /audit/events`, limite de uma réplica, R-18), master spec (§6, §8.4, §11, Q-7) e check-list (RF-B01 a RF-B10). Verificar lendo os arquivos e com `openspec validate postgres-store --strict`
- [x] 4.3 Verificar ponta a ponta no stack local com `--profile postgres` e `AGENT_STORE=postgres` (CA-19):
  - assistants, tools e uma conversa do front sobrevivem a `docker compose up -d --force-recreate backend`;
  - uma run do Node-RED em `requires_action` completa depois disso;
  - `GET /audit/events` mostra latência e tokens;
  - `docker compose stop postgres` faz as rotas de thread responderem 503, com `GET /health` 200.

  Rodar `./gradlew test`

## Workflow follow-up

- `/opsx:archive postgres-store` e commit no branch da feature.
