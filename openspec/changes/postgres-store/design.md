# Design

## Context

- **Conversas e runs:**
  - `ConversationStore` (classe `@Component`) guarda `Conversation` (created_at, metadata e a lista de `StoredMessage`) num `ConcurrentHashMap`;
  - depois da 014, ele também monta o resumo das threads e acha o assistant do turno que pediu a tool;
  - `RunStore` guarda `Run`, o índice por thread e as `AtomicBoolean` de cancelamento.
- **Assistants e tools:** `AssistantRepository` e `ToolRepository` gravam `data/assistants.json` e `data/tools.json` com `AtomicJsonFile`. O `ToolRepository` usa um seed de `tools.json` do classpath quando o arquivo não existe.
- **Concorrência e expiração:**
  - o `ThreadLocks` (lock local por thread) serializa `/chat`, `/tools/result` e o worker de runs;
  - o `RunExpirationJob` expira as runs paradas.
- **Stack:** Jackson 3 (`tools.jackson`), Spring Boot 4.1 e MVC; não há DataSource hoje.
- **Pontos de auditoria:**
  - as chamadas ao modelo saem do `AgentRunner`, pelo `LlmGateway`;
  - os CRUDs passam por `AssistantService`, `ToolService` e `ThreadController`;
  - as transições de run passam pelo `RunService` e pelo `RunWorker`.

## Goals / Non-Goals

**Goals:**
- O comportamento é o mesmo com `memory` e `postgres`, provado pela mesma bateria de testes.
- Os chamadores (`ChatService`, `RunService`, `RunWorker` e os controllers) não mudam: só trocam a classe concreta pela interface.
- A auditoria não aumenta a latência da resposta.

**Non-Goals:**
- Várias réplicas: o lock, o worker e o cancelamento continuam locais.
- Cache na frente do banco.
- Criar a extensão `vector` ou tabelas de embeddings.

## Decisions

1. **Interfaces com o nome atual.**
   - `ConversationStore`, `RunStore`, `AssistantRepository` e `ToolRepository` viram interfaces com os mesmos métodos públicos.
   - As classes atuais viram `InMemoryConversationStore`, `InMemoryRunStore`, `FileAssistantRepository` e `FileToolRepository`, sem mudança de comportamento.
   - As novas ficam em `persistence/`: `PostgresConversationStore`, `PostgresRunStore`, `PostgresAssistantRepository` e `PostgresToolRepository`.
   - A lógica derivada do histórico (pendentes, rodadas, assistant do turno, resumo) vai para um helper estático compartilhado, para as duas implementações calcularem igual.

2. **Seleção sem DataSource no modo memória.**
   - `spring.autoconfigure.exclude` desliga as auto-configurações de DataSource, JDBC e Flyway.
   - Um `StoreConfiguration` lê `agent.store.type`, valida o valor e registra os beans do modo escolhido. Com `postgres`, ele cria o `HikariDataSource`, roda o Flyway e expõe um `JdbcClient`.
   - Assim, `memory` sobe exatamente como hoje, sem driver e sem conexão.
   - **Alternativa rejeitada:** `@ConditionalOnProperty` com a auto-configuração ligada. O Boot tentaria criar um DataSource sem URL no modo memória e falharia.

3. **`DATABASE_URL`.**
   - O formato `postgresql://user:senha@host:porta/db?params` vira `jdbc:postgresql://host:porta/db?params`, com usuário e senha separados no Hikari.
   - O formato `jdbc:` passa direto.
   - A senha nunca vai para log nem para mensagem de erro: as mensagens usam a URL mascarada (`postgresql://user:***@host:porta/db`).

4. **Esquema (`db/migration/V1__init.sql`).**
   - **Tabelas:**
     - `assistants`, `tools`, `threads`, `messages`, `runs` e `audit_events`, como na tabela da feature doc;
     - cada objeto fica inteiro em `body`, e só o que é filtrado ou ordenado tem coluna própria;
     - `body` é `json`, não `jsonb`: o `jsonb` reordena as chaves, e o JSON Schema das tools precisa voltar na ordem em que foi enviado. Nada consulta dentro do `body`. `metadata` e `detail` continuam `jsonb`;
     - `assistants` e `tools` têm `seq` para manter a ordem de criação, que um replace não muda;
     - `messages.seq bigserial` dá a ordem;
     - `messages` e `runs` têm FK `ON DELETE CASCADE` para `threads`;
     - `audit_events` não tem FK.
   - **Formato do `body`:** os records de domínio (`Assistant`, `ToolDefinition`, `StoredMessage`, `Run`) são gravados direto com o `JsonMapper` do projeto, no mesmo formato do `assistants.json` de hoje. O Jackson 3 ignora campos desconhecidos por padrão, e campos ausentes voltam nulos, então campos novos não pedem migração de dados. Um teste lê um JSON fixo de cada tipo para pegar mudanças incompatíveis.
     - **Alternativa rejeitada:** records de persistência paralelos (`AssistantRow`, `RunRow`...). Duplicariam todos os campos sem proteger mais do que o teste de JSON fixo.
   - **Acesso:** `JdbcClient` com SQL escrito à mão, sem JPA. O modelo é de documentos e listas ordenadas, e o mapeamento objeto-relacional não ajuda.

5. **Operações.**

   | Operação | SQL |
   | --- | --- |
   | `create` thread | `INSERT INTO threads` |
   | `append` | `INSERT INTO messages` + `UPDATE threads SET updated_at` na mesma transação |
   | `messages` e derivados | `SELECT body FROM messages WHERE thread_id = ? ORDER BY seq`; o helper compartilhado calcula pendentes, rodadas e assistant do turno |
   | `closePendingToolCalls` / `appendToolResult` | transação; o chamador já segura o `ThreadLocks` |
   | `summaries` | duas leituras (`threads` e todas as mensagens em ordem), resumidas pelo mesmo helper da memória, para a regra de título, contagem e assistant ser idêntica; sem N+1 |
   | `delete` thread | `DELETE FROM threads` (o cascade remove mensagens e runs) |
   | runs | `INSERT ... ON CONFLICT (id) DO UPDATE` com `status`, `updated_at` e `body` |
   | assistants e tools | CRUD por id ou nome; listagem ordenada como hoje |

   O cancelamento continua numa `ConcurrentHashMap<String, AtomicBoolean>` local, que basta com uma instância.

6. **Importação (`FileImporter`).**
   - É um `ApplicationRunner`, só com `postgres`, que roda depois do Flyway.
   - Para cada tabela vazia (`assistants`, `tools`), lê o arquivo de `agent.data-dir`, se existir, e insere com os mesmos ids.
   - Sem `tools.json`, insere o seed do classpath.
   - Loga quantos itens importou e de onde.

7. **Recuperação na subida.** Um `ApplicationRunner`, só com `postgres`, faz `SELECT ... FROM runs WHERE status IN ('queued','in_progress')` e grava cada run como `failed` com `server_error`. `requires_action` fica como está.

8. **Auditoria.**
   - **Interface e implementações:**
     - interface `AuditLog` com `record(AuditEvent)` e `query(AuditQuery)`;
     - `InMemoryAuditLog`: buffer circular de 1.000 eventos;
     - `PostgresAuditLog`: grava em `audit_events`.
   - **Gravação assíncrona:**
     - `record` põe o evento numa fila limitada (10.000 eventos);
     - um worker virtual grava em lote (até 100 eventos ou 200 ms);
     - fila cheia ou erro do banco: o evento é descartado com WARN, e a chamada do cliente nunca falha por isso.
   - **Pontos de registro:**
     - `AgentRunner`: um `llm_call` por chamada, medindo a latência ao redor do `LlmGateway`, e um `tool_call` por tool (`system`, com a duração; `client`; ou `unknown`);
     - **decoradores** dos quatro stores (`AuditingRunStore`, `AuditingAssistantRepository`, `AuditingToolRepository`, `AuditingConversationStore`), montados pelo `StoreConfiguration` nos dois modos: `run_status` quando uma run é gravada nova ou com outro status, `assistant_*`/`tool_*` no save e no delete, `thread_deleted` na remoção;
     - assim o `/v1`, o contrato síncrono e a recuperação na subida ficam cobertos sem chamadas espalhadas pelos services. A importação inicial grava direto nos repositórios Postgres e não gera eventos.
   - **Quem chamou:**
     - o `ApiKeyAuthFilter` guarda num `ThreadLocal` (`AuditContext`) o hash da chave autenticada durante o pedido: os 12 primeiros caracteres hex do SHA-256 da chave Bearer;
     - o `RunWorker` captura o hash ao enfileirar a run e o restaura na thread do worker;
     - o texto das mensagens nunca é passado ao `AuditLog`.
   - **Retenção:** um `@Scheduled` diário faz `DELETE FROM audit_events WHERE at < now() - retention`. Em memória, o buffer circular já limita.
   - **Consulta:** um `AuditController` responde `GET /audit/events`, com os filtros validados e `limit` de 1 a 500.

9. **Erros do banco.**
   - **Na subida:** o Hikari tem `initializationFailTimeout` de 10 s. Uma falha vira `IllegalStateException` com a URL mascarada.
   - **Em execução:** `DataAccessException` vira 503 `service_unavailable`, "Storage is unavailable. Try again later.", no `ApiErrorAdvice`. O detalhe vai para o log em WARN.
   - O `GET /health` não consulta o banco.

10. **pgvector.**
    - O compose usa `pgvector/pgvector:pg17`.
    - Na subida, uma consulta a `pg_available_extensions` loga se `vector` está disponível.
    - Nenhuma migration cria a extensão nesta fase.

11. **Testes.**
    - **Suítes de contrato:** classes abstratas `ConversationStoreContract`, `RunStoreContract`, `AssistantRepositoryContract`, `ToolRepositoryContract` e `AuditLogContract`, com os casos atuais e os novos. Elas são estendidas pelas versões em memória ou arquivo e em Postgres.
    - **Testcontainers:** Postgres com `pgvector/pgvector:pg17` e `@Testcontainers(disabledWithoutDocker = true)`. Um container é compartilhado pela suíte, e cada teste roda sobre tabelas truncadas.
    - **Integração:**
      - restart simulado: dois contextos Spring sobre o mesmo banco, com conversa do `/chat` e run em `requires_action`;
      - importação a partir de arquivos;
      - banco fora na subida, sem vazar a senha;
      - 503 em execução;
      - auditoria sem conteúdo de mensagem.
    - O CI do GitHub tem Docker, então os testes rodam lá.

## Risks / Trade-offs

- **[Latência do banco em cada leitura do histórico]** → é rede privada, com índice `(thread_id, seq)`. O motor lê o histórico uma vez por passo: milissegundos contra segundos do modelo.
- **[`jsonb` dificulta relatórios sobre campos internos]** → as colunas cobrem os filtros atuais. Um campo novo vira coluna numa migration quando um relatório precisar.
- **[Auditoria assíncrona perde eventos se o processo cair]** → aceitável para métricas. Os eventos de CRUD também ficam visíveis no próprio dado.
- **[R-18: banco com conversas e prompts]** → rede privada, senha fora dos logs e auditoria sem conteúdo.
- **[Testcontainers deixa o build local mais pesado]** → os testes são pulados sem Docker; o CI tem Docker.
- **[Formato gravado muda com o tempo]** → records de persistência, migrations versionadas e um teste de leitura de JSON fixo.

## Migration Plan

1. Deploy com o padrão `memory`: nada muda.
2. Para usar Postgres:
   - **local:** `docker compose --profile postgres up -d`, com `AGENT_STORE=postgres` e `DATABASE_URL=postgresql://agentcore:agentcore@postgres:5432/agentcore` no `.env`;
   - **Railway:** adicionar o Postgres (template com pgvector) e `DATABASE_URL=${{Postgres.DATABASE_URL}}` e `AGENT_STORE=postgres` no backend.
3. A primeira subida importa `assistants.json` e `tools.json`, se existirem, com os mesmos ids. Os flows do Node-RED continuam com o mesmo `assistant_id`.
4. As conversas em memória no momento da troca se perdem, como em qualquer restart hoje.
5. **Rollback:** voltar a `AGENT_STORE=memory`. Os arquivos de `data/` continuam como estavam antes da troca, e o que foi criado no banco fica lá.
