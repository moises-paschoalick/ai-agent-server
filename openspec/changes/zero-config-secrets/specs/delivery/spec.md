# Spec Delta

## MODIFIED Requirements

### Requirement: Compose local
O repositório SHALL ter um `docker-compose.yml` na raiz que:
- sobe backend e frontend, com o front em `http://localhost:3000` repassando `/api` ao backend pela rede interna;
- lê as variáveis do `.env` da raiz;
- guarda os dados do backend num volume, que sobrevive ao reinício;
- tem um serviço `postgres` opcional (perfil `postgres`, imagem com pgvector, volume próprio, sem porta publicada) para `AGENT_STORE=postgres`.

#### Scenario: Reinício preserva assistants
- **WHEN** um assistant é criado, o container reinicia e o cliente lista os assistants
- **THEN** o assistant continua na lista

#### Scenario: Front e back juntos
- **WHEN** o usuário roda `docker compose up --build` com só a chave de um provedor no `.env`
- **THEN** `http://localhost:3000` abre o front, e uma mensagem enviada por ele recebe a resposta do backend

#### Scenario: Compose com Postgres
- **WHEN** o usuário roda `docker compose --profile postgres up --build` com `AGENT_STORE=postgres` e `DATABASE_URL=postgresql://agent:agent@postgres:5432/agent` no `.env`
- **THEN** uma conversa feita no front continua depois de `docker compose up -d --force-recreate backend`

## ADDED Requirements

### Requirement: Compose sem chaves do servidor
O compose SHALL funcionar só com a chave de um provedor no `.env`. A chave do playground é gerada e compartilhada entre o backend e o front, que não tem acesso ao volume de dados do backend. Quando as chaves estão definidas, os dois containers SHALL usar os mesmos valores.

#### Scenario: Backend recriado sem chaves no `.env`
- **WHEN** o `.env` só tem a chave de um provedor e o usuário roda `docker compose up -d --force-recreate backend`
- **THEN** o front continua autenticado, sem ser reiniciado

#### Scenario: `.env` antigo
- **WHEN** o `.env` tem `AGENT_API_KEYS`, `AGENT_API_KEY` e `AGENT_SECRETS_KEY`
- **THEN** o compose funciona com esses valores, e os canais já cadastrados continuam legíveis

#### Scenario: Chave definida no shell
- **WHEN** `AGENT_API_KEY` está exportada no shell com um valor diferente do `.env`
- **THEN** o backend e o front usam o mesmo valor, e o playground funciona
