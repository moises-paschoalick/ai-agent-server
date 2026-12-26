# delivery Specification

## Purpose

Como o servidor é empacotado, iniciado e verificado fora da máquina do desenvolvedor: imagem de container compatível com a Railway, porta definida pela plataforma, compose para uso local e CI rodando os testes a cada mudança.

## Requirements

### Requirement: Imagem de container
O repositório SHALL ter um `Dockerfile` que compila a aplicação e gera uma imagem com Java 21 que:
- inicia o servidor sem depender de `.env`, recebendo a configuração por variáveis de ambiente;
- roda com um usuário que não é root;
- guarda os dados (`AGENT_DATA_DIR`) num diretório que pode ser montado como volume;
- declara um healthcheck em `GET /health`.

O build da imagem não copia `.env`, `data/` nem `build/`.

#### Scenario: Container sobe e responde
- **WHEN** a imagem roda com `AGENT_API_KEYS` e a chave de um provedor nas variáveis de ambiente
- **THEN** `GET /health` responde 200 com `{"status":"UP"}` e as rotas protegidas exigem a chave

#### Scenario: Segredos fora da imagem
- **WHEN** a imagem é construída numa pasta que tem `.env` e `data/`
- **THEN** nenhum desses arquivos está dentro da imagem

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

### Requirement: CI com os testes
Todo push e pull request SHALL rodar no GitHub Actions, sem chaves de provedor e sem acesso a LLM:
- os testes do backend (`./gradlew test` em `backend/`), incluindo os do armazenamento em PostgreSQL, que sobem um banco temporário;
- a verificação do frontend: instalação limpa, checagem de tipos, testes e build.

A verificação falha se qualquer um desses passos falhar.

#### Scenario: Pull request
- **WHEN** um pull request é aberto contra `main`
- **THEN** o workflow roda os testes do backend e a verificação do frontend, e os resultados aparecem na pull request

### Requirement: Backend em subdiretório
O backend SHALL ficar em `backend/` e ser construído, testado e executado a partir dele. Rodando de `backend/`, ele lê o `.env` da raiz do repositório e também um `.env` local. As variáveis de ambiente continuam tendo precedência sobre os dois arquivos.

#### Scenario: Rodar da pasta do backend
- **WHEN** o desenvolvedor roda `./gradlew bootRun` em `backend/` com as chaves no `.env` da raiz
- **THEN** o servidor sobe com essas chaves

### Requirement: Imagens a partir de um checkout no Windows
Os scripts de shell e os templates de configuração do repositório SHALL ter finais de linha LF em um checkout novo, qualquer que seja o sistema ou a configuração do Git. A imagem do front e a imagem única SHALL iniciar mesmo quando os scripts e templates de inicialização copiados para elas estão com CRLF no disco ou sem permissão de execução.

#### Scenario: Checkout novo com conversão para CRLF
- **WHEN** o repositório é clonado com `core.autocrlf=true`
- **THEN** os arquivos `.sh` e `.template` ficam com LF no disco

#### Scenario: Imagem do front com arquivos em CRLF
- **WHEN** a imagem do front é construída com o script e o template de inicialização em CRLF e o container inicia
- **THEN** o container fica saudável, a página abre e `/api` chega ao backend

#### Scenario: Senha do front com arquivos em CRLF
- **WHEN** essa mesma imagem inicia com `FRONTEND_USER` e `FRONTEND_PASSWORD`
- **THEN** o acesso sem credenciais recebe 401, e o acesso com elas abre a página

#### Scenario: Imagem única com arquivos em CRLF
- **WHEN** a imagem única é construída com o script e o template de inicialização em CRLF e o container inicia
- **THEN** `GET /health` responde 200 e a página do playground abre

### Requirement: Compose de integração
O repositório SHALL ter um compose de integração que, junto com o `docker-compose.yml`, sobe backend e frontend ligados a uma rede Docker de nome fixo (`agent-server-net` por padrão, trocável por `AGENT_NETWORK`). Nessa rede, o backend responde como `backend:8080`. Outros projetos, como um Node-RED separado, entram na rede como externa e chamam a API pelo nome do serviço. O compose principal continua funcionando sozinho, sem a rede fixa.

#### Scenario: Container de outro projeto na rede
- **WHEN** o Agent Server sobe com o compose de integração e um container de outro projeto entra na rede `agent-server-net`
- **THEN** esse container recebe 200 em `GET http://backend:8080/health` e, com a chave, consegue chamar `http://backend:8080/v1/...`

#### Scenario: Compose principal inalterado
- **WHEN** o usuário roda só `docker compose up --build`
- **THEN** backend e frontend sobem como antes, sem depender da rede de integração

### Requirement: Compose sem chaves do servidor
O compose SHALL funcionar só com a chave de um provedor no `.env`. O backend gera a chave do playground num volume que o front monta só para leitura, sem acesso ao volume de dados do backend. No compose, o playground SHALL usar sempre a chave gerada, mesmo que `AGENT_PLAYGROUND_KEY` esteja no `.env` ou no shell.

#### Scenario: Backend recriado sem chaves no `.env`
- **WHEN** o `.env` só tem a chave de um provedor e o usuário roda `docker compose up -d --force-recreate backend`
- **THEN** o front continua autenticado, sem ser reiniciado

#### Scenario: `.env` antigo
- **WHEN** o `.env` tem `AGENT_API_KEYS`, `AGENT_API_KEY` e `AGENT_SECRETS_KEY`
- **THEN** o compose funciona, o playground usa a chave gerada, as `AGENT_API_KEYS` continuam aceitas e os canais já cadastrados continuam legíveis

#### Scenario: Chave definida no shell
- **WHEN** `AGENT_PLAYGROUND_KEY` está exportada no shell
- **THEN** o front ignora o valor, usa a chave gerada, e o playground funciona

### Requirement: Modelo de .env enxuto
O `.env.example` SHALL trazer primeiro as chaves dos provedores e, depois, só as variáveis usadas para colocar o servidor em produção: chaves dos programas clientes, senha do playground, armazenamento, chave dos segredos e modelo padrão. As demais variáveis ficam só no guia de configuração, para o qual o arquivo aponta.

#### Scenario: Início rápido
- **WHEN** alguém copia o `.env.example` para `.env` e preenche só a chave de um provedor
- **THEN** `docker compose up --build` sobe o playground funcionando

#### Scenario: Variável avançada
- **WHEN** alguém procura `AGENT_LLM_DISCOVERY_TTL`
- **THEN** a encontra no guia de configuração, e não no `.env.example`
