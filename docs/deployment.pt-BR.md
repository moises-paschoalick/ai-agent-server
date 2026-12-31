<p align="right"><a href="deployment.md">ENG</a> | <strong>PT</strong></p>

# Deploy

[← Voltar ao README](../README.pt-BR.md)

## TL;DR

- **Mais barato:** a imagem única, um container com um volume em `/data`.
- **Para manter as conversas:** acrescente o PostgreSQL (`AGENT_STORE=postgres` e `DATABASE_URL`).
- **Para as bases de conhecimento:** o banco precisa do pgvector, que o PostgreSQL padrão da Railway não tem.
- **Sempre:** defina `FRONTEND_USER` e `FRONTEND_PASSWORD` e rode uma instância.

---

Três formas de rodar o Agent Server, da mais barata à mais flexível. Todas rodam **uma instância** (veja [Escala](#escala)).

| Configuração | Containers | Dados | Quando usar |
| --- | --- | --- | --- |
| [Imagem única](#imagem-única) | 1 | volume `/data` | menor custo: um VPS pequeno, um serviço na Railway, um servidor em casa |
| [Imagem única + PostgreSQL](#com-postgresql) | 1 + o banco | PostgreSQL (junto ou em um servidor seu) | as conversas precisam sobreviver a restarts, ou você já tem um PostgreSQL |
| [Imagens separadas](guide/running.pt-BR.md#docker) (`docker-compose.yml`) | 2 (+ o banco) | qualquer um dos dois | frontend e backend em hosts ou domínios diferentes |

---

## Imagem única

O `Dockerfile` da raiz do repositório junta o backend e o playground em uma imagem. Dentro do container:

- o **nginx** escuta em `PORT` (padrão `8080`) e é a única porta aberta;
- o **backend** escuta em `127.0.0.1:BACKEND_PORT` (padrão `8081`) e não pode ser acessado de fora do container;
- se um dos dois processos parar, o container para, e o Docker ou a plataforma reinicia os dois.

```bash
docker build -t agent-server .
docker run -d --name agent-server -p 127.0.0.1:3947:8080 \
  -e OPENAI_API_KEY=sk-... \
  -e FRONTEND_USER=admin -e FRONTEND_PASSWORD=$(openssl rand -hex 12) \
  -v agent-server-data:/data \
  --restart unless-stopped \
  agent-server
```

O playground fica em `http://localhost:3947`, e a API, no mesmo endereço. Dentro do container, o nginx continua na `8080`; `127.0.0.1:3947` deixa a porta só nesta máquina, para um proxy reverso com https (Caddy, nginx, Traefik) na frente. Para publicar direto, use `-p 3947:8080`, com uma `FRONTEND_PASSWORD` forte.

### Rotas

| Caminho | Vai para | Autenticação |
| --- | --- | --- |
| `/` (páginas) | playground | página de login, quando `FRONTEND_USER` e `FRONTEND_PASSWORD` estão definidas |
| `/api/*` | backend, chamado pelo playground | sessão do login; o nginx acrescenta a chave do playground |
| `/v1/*` | backend (API compatível com a OpenAI) | o `Authorization: Bearer <chave>` do cliente |
| qualquer pedido com `Authorization: Bearer ...` (`/chat`, `/tools`, `/audit/events`...) | backend, sem alteração | a chave do cliente |
| `/health` | backend | aberta |
| `/version` | backend: versão e data do build | a chave do cliente |
| `/healthz` | só o nginx | aberta |

Assim, os clientes usam as mesmas URLs de um backend separado: `https://<host>/v1` para um SDK da OpenAI e `https://<host>/chat` para a API síncrona.

Para conferir qual versão está no ar, abra o menu do playground (versão e data do build no rodapé) ou chame `GET /version` com uma chave. Veja [Qual versão está rodando](guide/running.pt-BR.md#qual-versão-está-rodando).

### Variáveis

Todas as variáveis do backend que estão no [guia de configuração](guide/configuration.pt-BR.md#configurações-gerais) funcionam. As específicas desta imagem:

| Variável | Padrão | Uso |
| --- | --- | --- |
| `PORT` | `8080` | porta pública (nginx); plataformas como a Railway a definem |
| `BACKEND_PORT` | `8081` | porta interna do backend; mude só se ela coincidir com `PORT` |
| `AGENT_API_KEYS` | (vazio) | chaves dos **clientes externos** (SDK, n8n, Node-RED), separadas por vírgula; texto aleatório de pelo menos 24 caracteres (`openssl rand -hex 24`). O playground não precisa de uma |
| chave do playground | gerada na memória a cada subida | chave que o proxy do playground usa; é acrescentada às chaves aceitas e marcada como a do playground (`AGENT_PLAYGROUND_KEY`) automaticamente, nunca é gravada em `/data` e nunca sai do container. O `AGENT_API_KEY` de instalações antigas é ignorado com aviso |
| `FRONTEND_USER` / `FRONTEND_PASSWORD` | (vazio) | página de login do playground. **Defina as duas antes de expor o container**: quem abre o playground pode ler, alterar e apagar todos os assistants |
| `AGENT_DATA_DIR` | `/data` | onde `assistants.json`, `tools.json`, `channels.json` e a `secrets.key` gerada são salvos. Faça backup da pasta inteira: a chave vai junto dos tokens cifrados dos bots |
| `AGENT_SECRETS_KEY` | gerada em `/data/secrets.key` com o primeiro segredo | chave dos tokens dos canais e dos outros [segredos guardados](guide/configuration.pt-BR.md#chaves). Defina-a (com o conteúdo de `secrets.key`) quando `/data` não persiste, ou para mantê-la fora dos backups |
| `JAVA_OPTS` | `-XX:MaxRAMPercentage=60` | opções da JVM; o resto da memória fica para o nginx e o sistema operacional |

A imagem roda com um usuário que não é root (uid `10001`) e não leva nenhum `.env`: as configurações vêm só de variáveis de ambiente.

### O que fica em `/data`

Com o padrão `AGENT_STORE=memory`:

- **fica** em `/data`: assistants (`assistants.json`), tools (`tools.json`), fluxos e as conexões deles (`flows.json`, `flow-connections.json`), servidores MCP (`mcp-servers.json`), chaves de provedor salvas no playground (`provider-keys.json`) e canais (`channels.json`), com os tokens e segredos cifrados com `AGENT_SECRETS_KEY` ou, sem ela, com a chave gerada em `secrets.key`;
- **se perde a cada restart ou novo deploy**: threads, mensagens, runs e auditoria (os últimos 1.000 eventos ficam na memória). Os clientes recebem 404 em uma thread antiga e começam uma nova.

Se as conversas precisam sobreviver a restarts, use o [PostgreSQL](#com-postgresql).

Backup: copie o volume com o container rodando, por exemplo `docker run --rm -v agent-server-data:/data -v "$PWD":/backup alpine tar czf /backup/agent-server-data.tgz -C /data .`.

### O compose do repositório em outra máquina

O `docker-compose.yml` do repositório publica o playground (`3947`) e a API (`8947`) só em `127.0.0.1`. Aberto de outra máquina, pelo IP, ele não responde. Para acessar, ponha um proxy reverso na mesma máquina, ou defina `AGENT_BIND=0.0.0.0` no `.env` depois de trocar `FRONTEND_PASSWORD` (o padrão `admin` ficaria aberto para toda a rede).

---

## Com PostgreSQL

Com `AGENT_STORE=postgres` e `DATABASE_URL`, **tudo** vai para o PostgreSQL: assistants, tools, threads, mensagens, runs e auditoria. Um restart ou novo deploy mantém todas as conversas. As tabelas são criadas pelo Flyway na subida. Veja em [Armazenamento](guide/configuration.pt-BR.md#armazenamento) o que acontece com as runs que estavam em andamento durante um restart.

`DATABASE_URL` aceita `postgresql://user:password@host:port/db` ou `jdbc:postgresql://...`. Os parâmetros da URL são repassados ao driver JDBC, por exemplo `?sslmode=require` em bancos gerenciados. A senha nunca vai para o log.

**De `/data` para o PostgreSQL:** na primeira subida com um banco vazio, `assistants.json`, `tools.json`, os fluxos, as conexões deles e as chaves de provedor salvas no playground de `AGENT_DATA_DIR` são importados com os mesmos ids, então o `assistant_id` dos clientes existentes continua valendo. Mantenha o volume `/data` montado nessa primeira subida. Os segredos e as chaves de provedor vêm ainda cifrados: mantenha a mesma chave dos segredos (`secrets.key` em `/data`, ou `AGENT_SECRETS_KEY`). Depois disso, `/data` não é mais usado.

### PostgreSQL ao lado do container

Um `docker-compose.yml` no servidor, por exemplo:

```yaml
services:
  agent-server:
    image: agent-server        # gerada com: docker build -t agent-server .
    restart: unless-stopped
    ports: ["127.0.0.1:3947:8080"]   # proxy reverso na frente; "3947:8080" publica direto
    environment:
      AGENT_STORE: postgres
      DATABASE_URL: postgresql://agent:${POSTGRES_PASSWORD}@postgres:5432/agent
      OPENAI_API_KEY: ${OPENAI_API_KEY}
      AGENT_API_KEYS: ${AGENT_API_KEYS}
      FRONTEND_USER: ${FRONTEND_USER}
      FRONTEND_PASSWORD: ${FRONTEND_PASSWORD}
    volumes: [agent-server-data:/data]
    depends_on:
      postgres: {condition: service_healthy}

  postgres:
    image: pgvector/pgvector:pg17
    restart: unless-stopped
    environment:
      POSTGRES_USER: agent
      POSTGRES_PASSWORD: ${POSTGRES_PASSWORD}
      POSTGRES_DB: agent
    volumes: [agent-server-pg:/var/lib/postgresql/data]
    healthcheck:
      test: ["CMD-SHELL", "pg_isready -U agent -d agent"]
      interval: 5s
      retries: 10

volumes:
  agent-server-data:
  agent-server-pg:
```

O banco não tem porta publicada: só o container na mesma rede o acessa.

### Seu próprio servidor PostgreSQL

O mais simples é um banco só dele: o Agent Server usa o schema `public` desse banco e não mexe em nenhum outro banco do servidor. Para dividir um banco com outros sistemas, dê a ele um schema: veja [Um banco compartilhado](#um-banco-compartilhado-um-schema-para-o-agent-server). Como superusuário no seu servidor:

```sql
CREATE USER agent WITH PASSWORD '<senha forte>';
CREATE DATABASE agent OWNER agent;
```

Depois, inicie o container com:

```bash
-e AGENT_STORE=postgres \
-e DATABASE_URL='postgresql://agent:<senha>@db.example.com:5432/agent?sslmode=require'
```

- **Versão:** testado com o PostgreSQL 17. As tabelas usam SQL comum e `json`, então qualquer versão com suporte deve funcionar.
- **pgvector:** só as [bases de conhecimento](guide/knowledge-bases.pt-BR.md) precisam dele. O servidor cria a extensão `vector` quando pode; senão, um administrador executa `CREATE EXTENSION vector;` e reinicia o servidor.
- **Rede:** o container precisa alcançar a porta do servidor. Mantenha o banco privado, porque ele guarda conversas e prompts.
- **Permissões:** ser dono do banco basta, já que o Flyway cria e altera as tabelas na subida.
- **Banco fora do ar:** o servidor não sobe; se ele já estiver rodando, as rotas que precisam do banco respondem 503, e `GET /health` continua no ar.

### Um banco compartilhado: um schema para o Agent Server

Para manter um banco só, como o da empresa, o Agent Server ganha um schema próprio. Ele não cria o schema: o DBA cria, uma vez, e depois não é preciso superusuário nem extensão.

```sql
CREATE ROLE agent_user LOGIN PASSWORD '<senha forte>';
CREATE SCHEMA agent AUTHORIZATION agent_user;
```

Depois, aponte o `DATABASE_URL` para o schema com `currentSchema`:

```bash
-e AGENT_STORE=postgres \
-e DATABASE_URL='postgresql://agent_user:<senha>@db.example.com:5432/empresa?currentSchema=agent&sslmode=require' \
-e AGENT_SECRETS_KEY='<32 bytes em base64: openssl rand -base64 32>'
```

- **Todas as tabelas vão para `agent`**, inclusive o histórico do Flyway (`agent.flyway_schema_history`). Os outros schemas não são lidos nem alterados, então as tabelas da empresa podem ter os mesmos nomes das do Agent Server (`messages`, `tools`, `runs`...).
- **Sem `currentSchema`** o servidor não sobe: o Flyway encontra as tabelas da empresa no `public` e para com `Found non-empty schema(s) "public" but no schema history table`, antes de criar qualquer coisa.
- **Um schema que não existe** também impede a subida, com `permission denied for database`: o Flyway tenta criá-lo e o usuário não pode.
- **O `agent_user` não precisa de permissão no `public`** nem em outro schema.
- **`AGENT_SECRETS_KEY`:** os dados ficam no banco, mas a chave que cifra os tokens dos canais, os segredos das conexões dos fluxos, as credenciais MCP e as chaves de provedor salvas no playground é um arquivo do container (`secrets.key`). Defina-a, para que um container novo continue lendo esses dados. Quando o playground roda como outro serviço, ele também precisa de uma chave própria em `AGENT_API_KEYS` e em `AGENT_PLAYGROUND_KEY` ([Dois serviços](#dois-serviços-só-a-api-ou-com-o-playground)).

Testado com o PostgreSQL 16: uma tabela da empresa `public.messages` ficou intacta enquanto as 15 tabelas do Agent Server foram criadas em `agent`.

---

## Railway

As portas locais (`3947` e `8947`) não valem aqui: a Railway define `PORT`, e as imagens escutam nela.

**Imagem única:** um serviço a partir deste repositório, com diretório raiz `/`. O [`railway.json`](../railway.json) da raiz diz à Railway para usar o `Dockerfile` da raiz (em vez de adivinhar a build), conferir `/health` e reiniciar em caso de falha.

- Variáveis: a chave do provedor, `FRONTEND_USER` e `FRONTEND_PASSWORD`, e `AGENT_API_KEYS` para os programas que chamam a API; os canais do Telegram não precisam de mais nada, porque a chave dos tokens é gerada em `/data/secrets.key`.
- Acrescente um **volume** montado em `/data`. A Railway monta os volumes como root, então defina também `RAILWAY_RUN_UID=0`: o container começa como root, entrega `/data` ao usuário dele e roda o backend e o nginx com esse usuário.
- Caminho do health check: `/health`.

**Com PostgreSQL:** acrescente um serviço PostgreSQL e defina `AGENT_STORE=postgres` e `DATABASE_URL=${{Postgres.DATABASE_URL}}` no serviço do Agent Server; nesse caso, o volume é opcional (só para a primeira importação de `/data`). Sem volume, defina `AGENT_SECRETS_KEY` (32 bytes aleatórios em base64, sempre a mesma): uma chave gerada no container se perde a cada deploy, e todos os tokens dos canais, segredos de conexões, credenciais MCP e chaves de provedor salvas teriam de ser digitados de novo.

Mantenha uma réplica (veja abaixo).

### PostgreSQL com pgvector na Railway

O PostgreSQL padrão da Railway não tem o `pgvector`. Todo o resto funciona nele, mas **Knowledge** fica indisponível. Para usar as [bases de conhecimento](guide/knowledge-bases.pt-BR.md), rode o banco com a imagem do pgvector:

1. Acrescente um serviço a partir da imagem Docker `pgvector/pgvector:pg18`, com o nome `pgvector`, por exemplo, e sem domínio público.
2. Monte um volume em `/var/lib/postgresql` (o caminho da versão 18; até a 17, é `/var/lib/postgresql/data`).
3. Defina nele `POSTGRES_USER`, `POSTGRES_PASSWORD` (longa e aleatória) e `POSTGRES_DB`.
4. No serviço do Agent Server, defina `DATABASE_URL=postgresql://<usuário>:<senha>@pgvector.railway.internal:5432/<banco>`.

O servidor cria a extensão ao subir, e a tela **Knowledge** diz se falta algo. Para sair de um banco existente, faça um backup e copie os dados com `pg_dump` e `psql` antes de trocar o `DATABASE_URL`. Estes passos ainda não foram testados na Railway: os testes do projeto usam a versão 17 da imagem.

### Dois serviços: só a API, ou com o playground

A imagem do backend (`backend/Dockerfile`, root directory `backend`) aceita só as `AGENT_API_KEYS`: nela, `AGENT_PLAYGROUND_KEY_GENERATE` é `false`, então ela nunca cria uma chave que ninguém pediu.

**Só a API** (programas, sem playground):

- Backend: a chave do provedor, `AGENT_API_KEYS` com uma chave por programa e o armazenamento (`AGENT_STORE=postgres` e `DATABASE_URL`, ou um volume em `/app/data`).
- Sem `FRONTEND_USER` nem `FRONTEND_PASSWORD`: não há tela de login para proteger.

**API com o playground em outro serviço** (`frontend/Dockerfile`, root directory `frontend`). A Railway monta um volume em um serviço só, então o front não consegue ler um arquivo de chave do backend: ele recebe a chave por variável.

1. Crie uma chave só para o playground (`openssl rand -hex 24`). Não reaproveite a chave de um programa: os dois se misturariam na auditoria, e revogar um derrubaria o outro.
2. Backend: acrescente a chave a `AGENT_API_KEYS` (`AGENT_API_KEYS=<chave do programa>,<chave do playground>`) e defina `AGENT_PLAYGROUND_KEY=<chave do playground>`. No backend, essa variável só marca qual chave da lista é a do playground, para as runs dele aparecerem em Channels › **Playground** e o **Settings** mostrar a chave; ela não acrescenta nenhuma chave aceita.
3. Front: `AGENT_PLAYGROUND_KEY=<chave do playground>` e `BACKEND_URL` com o endereço privado do backend (`http://<serviço do backend>.railway.internal:8080`).
4. Nos dois: os mesmos `FRONTEND_USER` e `FRONTEND_PASSWORD`, porque o backend confere o login.

**Migrar um deploy antigo:** no backend, acrescente o valor do antigo `AGENT_API_KEY` a `AGENT_API_KEYS`, defina-o como `AGENT_PLAYGROUND_KEY` e remova `AGENT_API_KEY`; no front, renomeie `AGENT_API_KEY` para `AGENT_PLAYGROUND_KEY`. Até lá, o playground recebe 401, e os dois logs avisam do nome antigo. Os programas que chamam a API não são afetados.

### Template (MVP)

Um template da Railway com dois serviços dá uma instalação funcionando em um clique: **Agent Server** (este repositório, raiz `/`) e **Postgres** (o PostgreSQL da Railway, sem [pgvector](#postgresql-com-pgvector-na-railway): as bases de conhecimento ficam indisponíveis). As conversas sobrevivem aos redeploys, e o volume guarda a chave dos tokens de bot cifrados.

| Variável | Valor no template | Nota |
| --- | --- | --- |
| `OPENAI_API_KEY` | pedida no deploy | ou a chave de outro provedor (`OPENROUTER_API_KEY`, `ANTHROPIC_API_KEY`...) com `AGENT_LLM_DEFAULT` |
| `AGENT_LLM_DEFAULT` | `openai:gpt-5.4-mini` | modelo padrão, `provedor:modelo` |
| `FRONTEND_USER` | `admin` | usuário da página de login do playground |
| `FRONTEND_PASSWORD` | `${{secret(24)}}` | gerada; aparece nas variáveis do serviço |
| `AGENT_API_KEYS` | `${{secret(48)}}` | chave dos programas que chamam a API (SDK, n8n, Node-RED) |
| `AGENT_STORE` | `postgres` | |
| `DATABASE_URL` | `${{Postgres.DATABASE_URL}}` | o serviço do banco precisa se chamar `Postgres` |
| `RAILWAY_RUN_UID` | `0` | o volume é montado como root; o container o entrega ao usuário dele |

- Volume do serviço Agent Server: montado em `/data`. Ele guarda o `secrets.key` (a chave dos tokens de bot), então `AGENT_SECRETS_KEY` não é necessária.
- Domínio público só no serviço Agent Server, na porta `8080` (o `PORT` que a Railway injeta).
- `${{secret(n)}}` é a função de template da Railway para valores aleatórios: confira no editor de templates antes de publicar.
- Ligue os backups do PostgreSQL: o banco é a única parte que um `git push` não recria.

---

## Escala

### Hoje: uma instância

Rode **exatamente uma instância**, com qualquer armazenamento. A trava por thread, o executor das runs e os sinais de cancelamento ficam na memória do processo. Duas instâncias atrás de um balanceador executariam a mesma thread duas vezes, e um cancelamento enviado a uma não chegaria a uma run da outra.

### Vertical: o jeito de crescer agora

Dê mais CPU e memória à instância:

- **Memória:** a JVM usa `MaxRAMPercentage` da memória do container (60% na imagem única, 75% no `backend/Dockerfile`). A maior parte do tempo é de espera pelo modelo, então 512 MB a 1 GB bastam para começar.
- **Concorrência:** os pedidos rodam em virtual threads, então muitas conversas simultâneas não exigem mais threads nem CPU. Os limites reais são a cota do provedor (o 429 aparece como `rate_limit_exceeded`) e a latência dele.
- **Sinais de que chegou a hora:** a latência em `/audit/events` cresce enquanto a do provedor continua igual, ou a memória está perto do limite.

### Separar frontend e backend

Para pôr o playground em outro host ou domínio, ou para reiniciar o backend sem o playground, use as duas imagens do [`docker-compose.yml`](../docker-compose.yml) (`backend/Dockerfile` e `frontend/Dockerfile`). Os dados são os mesmos, então a troca só exige o mesmo volume `/data` ou a mesma `DATABASE_URL`, mais uma chave só para o playground nos dois serviços ([Dois serviços](#dois-serviços-só-a-api-ou-com-o-playground)).

### Horizontal: ainda sem suporte

Várias instâncias exigem o PostgreSQL e três mudanças no backend, que estão no roadmap:

1. a trava por thread no banco (trava de linha ou advisory lock) em vez de na memória;
2. a fila de runs no banco (`SELECT ... FOR UPDATE SKIP LOCKED`), para qualquer instância pegar uma run na fila;
3. os sinais de cancelamento e a expiração das runs lidos do banco.

Até lá, mais réplicas dão resultados errados, não mais capacidade.
