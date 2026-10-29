# Proposal

## Why

Hoje threads, mensagens e runs ficam só na memória do backend, então um restart ou redeploy apaga todas as conversas, inclusive as dos flows do Node-RED. Assistants e tools ficam em arquivo e só sobrevivem com um volume, que ainda não existe na Railway. Também não há registro de quanto cada chamada ao modelo levou, nem de quem fez o quê.

O PostgreSQL resolve as duas coisas num banco só e fica pronto para o pgvector do RAG. Ver `docs/features/017-postgres-persistencia.md` e o master spec (D-27, D-28, Q-7, Fase 14).

Esta change substitui a proposta anterior em Redis (`redis-conversation-store`). O gargalo de latência é o modelo, não o armazenamento. O Redis volta só quando houver várias réplicas.

## What Changes

- **Escolha do store:** `AGENT_STORE` = `memory` (padrão: arquivos e memória, como hoje) ou `postgres`, com `DATABASE_URL` no formato da Railway ou JDBC.
- **Tudo no banco com `postgres`:** assistants, tools, threads, mensagens, runs e auditoria. Os arquivos de `data/` só servem para a importação inicial.
- **Importação na primeira subida:** com as tabelas vazias, assistants e tools são importados com os mesmos ids. Sem arquivo, as tools vêm do seed.
- **Depois de um restart:**
  - runs `queued`/`in_progress` passam a `failed` (`server_error`);
  - `requires_action` continua e aceita `submit_tool_outputs`.
- **Auditoria:**
  - eventos de chamada ao modelo (latência, tokens), de tools, de status de run e de mudança de assistants, tools e threads;
  - sem conteúdo de mensagem e com hash da chave;
  - consulta em `GET /audit/events`;
  - retenção configurável (padrão 90 dias).
- **Banco fora do ar:**
  - a subida falha sem mostrar a senha;
  - durante a execução, 503 genérico;
  - `/health` continua respondendo.
- **Compose:** serviço `postgres` opcional (perfil `postgres`, imagem com pgvector, volume, sem porta publicada).
- **Documentação e testes:** README local e Railway; testes de contrato com Postgres temporário no CI.

**Fora:**
- várias réplicas e Redis;
- cache na frente do banco;
- RAG e embeddings (só a imagem fica pronta);
- expiração automática de threads;
- tela de auditoria no front;
- migração das conversas em memória.

## Capabilities

### New Capabilities

- `persistence`: onde ficam assistants, tools, threads, mensagens e runs; a importação inicial; o comportamento depois de um restart; e o banco indisponível.
- `audit-log`: quais eventos são registrados, o que cada um guarda e o que nunca guarda, a consulta e a retenção.

### Modified Capabilities

- `delivery`: compose com Postgres opcional; o CI roda os testes com banco.

## Impact

- **Código backend:**
  - interfaces para os stores de conversas e runs e para os repositórios de assistants e tools, com as implementações atuais mantidas e as novas em Postgres;
  - migrations;
  - importação;
  - recuperação de runs;
  - auditoria nos pontos do motor, das runs e dos CRUDs;
  - erro 503 do banco;
  - dependências novas: JDBC, Flyway, driver do Postgres e Testcontainers.
- **Infra:** `docker-compose.yml`, `.env.example` e o workflow de CI, que precisa de Docker (o runner do GitHub tem).
- **APIs:** a rota nova `GET /audit/events`. As rotas existentes não mudam de contrato.
- **Segurança (R-18):** conversas, prompts e auditoria passam a ficar fora do processo. Pedem rede privada, credencial fora dos logs e auditoria sem conteúdo.
