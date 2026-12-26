## MODIFIED Requirements

### Requirement: Porta definida pela plataforma
O servidor SHALL escutar na porta da variável `PORT` quando ela existir. Sem `PORT`, o servidor rodando direto na máquina (jar ou `bootRun`) SHALL escutar na 8947. As imagens de container SHALL escutar na 8080 por dentro quando a plataforma não define `PORT`, para que os endereços entre containers (`backend:8080`) não mudem.

#### Scenario: Railway
- **WHEN** a aplicação inicia com `PORT=5123`
- **THEN** ela responde em 5123

#### Scenario: Sem PORT
- **WHEN** a aplicação inicia direto na máquina, sem `PORT`
- **THEN** ela responde em 8947 e não em 8080

#### Scenario: Imagem do backend sem PORT
- **WHEN** a imagem do backend inicia sem `PORT`
- **THEN** ela responde em 8080 dentro do container

### Requirement: Compose local
O repositório SHALL ter um `docker-compose.yml` na raiz que:
- sobe backend e frontend, com o front em `http://localhost:3947` repassando `/api` ao backend pela rede interna;
- lê as variáveis do `.env` da raiz;
- guarda os dados do backend num volume, que sobrevive ao reinício;
- tem um serviço `postgres` opcional (perfil `postgres`, imagem com pgvector, volume próprio, sem porta publicada) para `AGENT_STORE=postgres`.

#### Scenario: Reinício preserva assistants
- **WHEN** um assistant é criado, o container reinicia e o cliente lista os assistants
- **THEN** o assistant continua na lista

#### Scenario: Front e back juntos
- **WHEN** o usuário roda `docker compose up --build` com só a chave de um provedor no `.env`
- **THEN** `http://localhost:3947` abre o front, e uma mensagem enviada por ele recebe a resposta do backend

#### Scenario: Compose com Postgres
- **WHEN** o usuário roda `docker compose --profile postgres up --build` com `AGENT_STORE=postgres` e `DATABASE_URL=postgresql://agent:agent@postgres:5432/agent` no `.env`
- **THEN** uma conversa feita no front continua depois de `docker compose up -d --force-recreate backend`

## ADDED Requirements

### Requirement: Portas publicadas pelo compose
O `docker-compose.yml` SHALL publicar o front em 3947 e a API em 8947, trocáveis por `FRONTEND_PORT` e `AGENT_PORT`, e só em `127.0.0.1` por padrão. Quando `AGENT_BIND` está definida, ele SHALL publicar na interface que ela indica (por exemplo, `0.0.0.0` para expor na rede).

#### Scenario: Só a própria máquina por padrão
- **WHEN** o compose sobe sem `AGENT_BIND`
- **THEN** `docker compose port frontend 80` e `docker compose port backend 8080` mostram `127.0.0.1`, e outra máquina da rede não consegue abrir as portas

#### Scenario: Exposto de propósito
- **WHEN** o compose sobe com `AGENT_BIND=0.0.0.0`
- **THEN** as portas são publicadas em todas as interfaces, como antes desta mudança

#### Scenario: Portas próprias
- **WHEN** o compose sobe com `FRONTEND_PORT=3000` e `AGENT_PORT=8080`
- **THEN** o front responde em `localhost:3000` e a API em `localhost:8080`
