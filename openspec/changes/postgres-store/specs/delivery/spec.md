# Spec Delta

## MODIFIED Requirements

### Requirement: Compose local
O repositório SHALL ter um `docker-compose.yml` na raiz que:
- sobe o backend, construído de `backend/`, e o frontend, construído de `frontend/`, com o front em `http://localhost:3000` e repassando `/api` ao backend pela rede interna;
- lê as variáveis do `.env` da raiz, inclusive a chave que o front injeta;
- mantém os dados do backend num volume, para que tools e assistants sobrevivam ao reinício do container;
- tem um serviço `postgres` opcional, no perfil `postgres`, com imagem que traz a extensão pgvector, dados num volume próprio e sem porta publicada, para uso com `AGENT_STORE=postgres`.

#### Scenario: Reinício preserva assistants
- **WHEN** um assistant é criado, o container reinicia e o cliente lista os assistants
- **THEN** o assistant continua na lista

#### Scenario: Front e back juntos
- **WHEN** o usuário roda `docker compose up --build` com `AGENT_API_KEYS` e a chave de um provedor no `.env`
- **THEN** `http://localhost:3000` abre o front, e uma mensagem enviada por ele recebe a resposta do backend

#### Scenario: Compose com Postgres
- **WHEN** o usuário roda `docker compose --profile postgres up --build` com `AGENT_STORE=postgres` e `DATABASE_URL=postgresql://agentcore:agentcore@postgres:5432/agentcore` no `.env`
- **THEN** uma conversa feita no front continua depois de `docker compose up -d --force-recreate backend`

### Requirement: CI com os testes
Todo push e pull request SHALL rodar no GitHub Actions, sem chaves de provedor e sem acesso a LLM:
- os testes do backend (`./gradlew test` em `backend/`), incluindo os do armazenamento em PostgreSQL, que sobem um banco temporário;
- a verificação do frontend: instalação limpa, checagem de tipos, testes e build.

A verificação falha se qualquer um desses passos falhar.

#### Scenario: Pull request
- **WHEN** um pull request é aberto contra `main`
- **THEN** o workflow roda os testes do backend e a verificação do frontend, e os resultados aparecem na pull request
