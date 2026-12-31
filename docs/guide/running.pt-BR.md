<p align="right"><a href="running.md">ENG</a> | <strong>PT</strong></p>

# Execução e deploy

[← Voltar ao README](../../README.pt-BR.md)

## TL;DR

- **Mais rápido:** `docker compose up -d` e abra `http://localhost:3947` (admin / admin). A API fica na porta `8947`.
- **Sem Docker:** `./gradlew bootRun` em `backend/` e `npm run dev` em `frontend/`.
- **Antes de abrir para a rede:** troque `FRONTEND_PASSWORD`. Quem abre o playground controla tudo.
- **Só uma instância**, com qualquer armazenamento.

## Execução

```bash
cd backend && ./gradlew bootRun     # API em http://localhost:8947 (ou PORT)
cd frontend && npm install && npm run dev   # playground em http://localhost:3947
```

O frontend só chama `/api` na própria origem. O servidor de desenvolvimento dele repassa `/api/*` para `BACKEND_URL` (padrão `http://localhost:8947`) e acrescenta ali `Authorization: Bearer <chave do playground>`, então a chave nunca chega ao navegador e o backend não precisa de CORS. A chave é `AGENT_PLAYGROUND_KEY` (uma das `AGENT_API_KEYS` do backend) ou, sem ela, a que o backend gerou em `backend/data/playground.key`, lida a cada requisição: os dois podem iniciar em qualquer ordem, e nada precisa ser definido. Veja [`frontend/README.md`](../../frontend/README.md) (em inglês).

No topo do painel lateral, a lista **Assistant** mostra todos os assistants do `/v1`, do mais novo ao mais antigo, com botões para criar (+), editar (✎) e apagar (🗑, pede confirmação). Criar abre um onboarding curto: o nome, o que o assistant vai fazer e o modelo (temperature, top_p, metadata e chamadas paralelas ficam em **More settings**). **Generate** pede a esse modelo as instruções e as tools (`POST /assistants/generate`): ele reaproveita fluxos publicados e tools de sistema quando servem e propõe tools novas quando não. A revisão mostra as instruções só para leitura e as tools com a origem, cada uma pode ser tirada, e nada é salvo antes de **Create**; **Start blank** cria só com o nome. Editar abre um editor com nome, descrição, modelo, temperature, top_p, chamadas paralelas, tools (lista JSON no formato da OpenAI, como em uma exportação) e metadata, além do id, que pode ser copiado, e do JSON como foi salvo. As instruções se editam só em **System Instructions**, no painel lateral: o **Edit instructions** do editor abre esse campo, e salvá-las com uma conversa aberta sugere uma conversa nova, porque o modelo também segue as respostas que já estão na thread. Ele usa as mesmas rotas `/v1` de qualquer cliente. Com um assistant escolhido, o modelo, as instruções de sistema e as tools do painel são os dele e são salvos nele; "No assistant" mostra as configurações globais. Toda mensagem vai com o `assistant_id` escolhido. O menu de threads, no cabeçalho do chat, lista todas as threads (`GET /threads/summaries`) agrupadas pelo último assistant que respondeu, inclusive as do Node-RED, com busca; abrir uma thread escolhe aquele assistant, e escolher um assistant abre a thread mais recente dele. As threads usadas por um contato do Telegram mostram o nome do contato, e recarregar a página abre de novo a última thread. O modo de depuração (`</>`) fica à direita no cabeçalho do chat. Quem abre o frontend pode ler, alterar e apagar todos os assistants, então proteja-o antes de expô-lo (veja [Railway](#railway)).

O seletor de modelo lista os modelos de chat de cada provedor ativo (`GET /v1/models`); os modelos que só geram imagem ficam de fora. As abas vêm na ordem **Text** (o padrão e a recomendada: modelos que respondem só em texto, aceitem ou não imagem), **Image** (leem imagem), **OCR** (bons para texto em imagens e documentos) e **All** (inclui os que também geram imagem). Em cada provedor vêm primeiro os favoritos, depois os modelos que respondem só texto e por último os que também geram imagem. **Sort by** ordena cada grupo por **Best value** (o padrão: inteligência por dólar, com os preços de entrada e saída na proporção de 3 para 1), **Quality** (o Intelligence Index da Artificial Analysis, mostrado como "IQ" no card), **Popular** (o top semanal da OpenRouter) ou **Price** (entrada + saída por 1M tokens, mostrado no card); os modelos sem essa informação ficam no fim, e a escolha fica guardada no navegador. Os gratuitos ficam à parte, numa seção fechada **Free (for testing)**: costumam ter limite baixo e qualidade menor, e alguns provedores podem usar as conversas. As notas e a popularidade vêm ao vivo da lista de modelos da OpenRouter, com crédito no rodapé do seletor; os modelos servidos direto pela OpenAI, Anthropic, Gemini ou xAI recebem as do mesmo modelo na OpenRouter (veja `AGENT_MODEL_SCORES`). Cada resposta mostra os tokens e o custo (US$, pelo preço público do modelo na hora da chamada, ou "no price" quando o modelo não tem preço), e o cabeçalho do chat mostra o custo e os tokens da thread aberta (`~` quando parte dela ficou sem preço). **Costs**, no cabeçalho do chat, mostra quanto as chamadas aos modelos custaram: o total, entrada e saída, a média por 1M tokens e as tabelas por modelo, por thread (o clique abre a thread) e por assistant, em Today, 7 days ou 30 days (`GET /usage/costs`). Com `AGENT_STORE=memory` os totais cobrem só os últimos 1.000 eventos da auditoria. Os campos de transcrição e de voz sugerem uma lista curada (`GET /models/audio`), com os recomendados primeiro. Um modelo que também gera imagem tem a etiqueta **image output**, e ao escolhê-lo aparece o aviso "This model also generates images, but only its text reply is used here.": a API usa só a resposta em texto. Um modelo que não aceita tools tem a etiqueta **no tools**: as tools do sistema ficam fora das execuções dele, e um assistant (ou a configuração global) com tools próprias recebe o erro `tools_not_supported`, que o seletor avisa antes.

### Docker

**Imagem única** (um container, menor custo de hospedagem): o `Dockerfile` da raiz põe o backend e o playground atrás de um nginx, em uma só porta, com os dados em `/data` ou no PostgreSQL. Veja [`docs/deployment.pt-BR.md`](../deployment.pt-BR.md), que também explica como usar o seu próprio servidor PostgreSQL e como escalar.

```bash
docker build -t agent-server .
docker run -p 127.0.0.1:3947:8080 -e OPENAI_API_KEY=... -e FRONTEND_USER=admin -e FRONTEND_PASSWORD=... -v agent-server-data:/data agent-server
```

**Imagens separadas**, com o Compose:

```bash
docker compose up -d             # lê o .env, se houver; frontend em :3947 (login admin / admin), backend em :8947
```

Cada `up` reconstrói as imagens do backend e do frontend (`pull_policy: build`), então depois de um `git pull` os containers nunca rodam o código antigo; sem mudança, o build vem do cache em segundos.

A imagem do backend (`backend/Dockerfile`) gera o jar e o executa em um JRE do Java 25 com um usuário que não é root, com healthcheck em `/health`. Ela lê as configurações só de variáveis de ambiente; `.env`, `data/` e `build/` nunca entram na imagem. Tools e assistants ficam no volume `agent-server-data` (`/app/data`), então sobrevivem a restarts; `docker compose down -v` os apaga. O backend gera a chave do playground no volume `agent-server-playground-key` (`AGENT_PLAYGROUND_KEY_GENERATE` é `true` no compose; a imagem do backend sozinha a deixa desligada), que o frontend monta só para leitura: o frontend nunca vê os dados do backend nem a chave dos tokens do Telegram. Com `--profile postgres`, sobe também um serviço `postgres` (imagem do pgvector, volume `agent-server-pg`, sem porta publicada); defina `AGENT_STORE=postgres` e `DATABASE_URL` para usá-lo (veja [Armazenamento](configuration.pt-BR.md#armazenamento)). `AGENT_PORT` e `FRONTEND_PORT` mudam as portas no host. As duas são publicadas só em `127.0.0.1`; `AGENT_BIND=0.0.0.0` abre na rede (troque antes `FRONTEND_PASSWORD`).

A imagem do frontend (`frontend/Dockerfile`) gera o playground e o serve com o nginx, que repassa `/api/` para `BACKEND_URL` (só esquema, host e porta, sem caminho nem barra no fim) com a `AGENT_PLAYGROUND_KEY` (uma das `AGENT_API_KEYS` do backend) ou, sem ela, com a chave de `AGENT_PLAYGROUND_KEY_FILE` (padrão `/run/playground-key/playground.key`, um volume compartilhado com o backend). Sem nenhuma das duas, o container avisa no log e `/api` recebe o 401 do backend. Com `FRONTEND_USER` e `FRONTEND_PASSWORD` definidas, todas as páginas e `/api` pedem entrar pela página de login (`/login.html`); quem confere é o backend, que precisa das mesmas duas variáveis.

Sem o Compose:

```bash
docker build -t agent-server backend
docker run -p 127.0.0.1:8947:8080 -e OPENAI_API_KEY=... -e AGENT_API_KEYS=... -v agent-server-data:/app/data agent-server
```

### Qual versão está rodando

- **Playground:** o menu do canto superior esquerdo mostra a versão e quando o frontend foi construído, no seu fuso (`Agent Server v0.1.0`, `built 2026-12-22 15:40`). Quando o backend está em outra versão, o menu mostra a dele também, em destaque: um dos dois não foi reconstruído.
- **API:** `GET /version` responde a versão e a data do build do backend (ISO 8601, UTC). Pede a chave da API, ao contrário do `/health`:

  ```bash
  curl -H "Authorization: Bearer <chave>" http://localhost:8947/version
  # {"version":"0.1.0","built_at":"2026-12-22T18:40:00Z"}
  ```

- **Log:** o backend escreve a versão ao iniciar: `docker compose logs backend | grep "Starting AgentServer"`.

A data do build é a do relógio da máquina que construiu a imagem. O commit não aparece: os builds do Docker não recebem a pasta `.git`.

### Integração com o Node-RED

Um Node-RED seu (ou qualquer outro container) pode chamar o servidor pelo nome, por uma rede Docker de nome fixo. O [`docker-compose.integration.yml`](../../docker-compose.integration.yml) acrescenta essa rede ao backend e ao frontend; o compose principal, sozinho, nunca a usa. A rede é externa: crie-a uma vez, e um `down` de qualquer um dos lados nunca a remove, então cada lado sobe e para por conta própria.

```bash
docker network create agent-server-net || true      # uma vez; AGENT_NETWORK muda o nome
docker compose -f docker-compose.yml -f docker-compose.integration.yml up --build
```

No lado do Node-RED, entre na mesma rede e aponte os flows para o nome do serviço do backend. Flows escritos para a Assistants API da OpenAI mudam só estes valores (veja [Como migrar um cliente da OpenAI](assistants-api.pt-BR.md#como-migrar-um-cliente-da-openai)):

```bash
docker run -d --name node-red-local --network agent-server-net -p 1880:1880 \
  -v "$PWD/node-red-data:/data" \
  -e ASSISTANTS_BASE_URL=http://backend:8080/v1 \
  -e ASSISTANTS_API_KEY=<uma das AGENT_API_KEYS> \
  -e ASSISTANT_ID=asst_... \
  nodered/node-red:5.0.10-24
```

- **URL base:** `http://backend:8080/v1` dentro da rede. Ali, `localhost` é o próprio container do Node-RED; a partir do host, continua sendo `http://localhost:8947/v1`.
- **Chave:** uma das `AGENT_API_KEYS`, enviada como `Authorization: Bearer <chave>`.
- **Porta 3947 ocupada** (por outra ferramenta local, por exemplo): `FRONTEND_PORT=3948 docker compose -f docker-compose.yml -f docker-compose.integration.yml up --build`.
- **`network agent-server-net declared as external, but could not be found`:** rode o `docker network create` acima.

Os flows de [`e2e/node-red/`](../../e2e/node-red/) e [`examples/node-red/`](../../examples/node-red/) funcionam assim; a suíte E2E roda em uma rede própria, com um LLM simulado (veja [`e2e/README.md`](../../e2e/README.md)).

### Railway

**Um serviço** (imagem única): diretório raiz `/`, um volume em `/data` e `RAILWAY_RUN_UID=0` (a Railway monta os volumes como root), ou PostgreSQL no lugar do volume. Veja [`docs/deployment.pt-BR.md`](../deployment.pt-BR.md#railway).

Ou **dois serviços** a partir deste repositório:

1. **Backend**: diretório raiz `backend`. A Railway usa o `backend/Dockerfile` e define `PORT`, que o servidor usa. Defina as variáveis do [`.env.example`](../../.env.example): no mínimo a chave do provedor padrão e, em `AGENT_API_KEYS`, uma chave só para o playground (`openssl rand -hex 24`), definida também como `AGENT_PLAYGROUND_KEY`: os dois serviços não têm disco em comum para uma chave gerada (veja [Dois serviços](../deployment.pt-BR.md#dois-serviços-só-a-api-ou-com-o-playground)). Para os dados sobreviverem a novos deploys, acrescente um serviço PostgreSQL (para as [bases de conhecimento](knowledge-bases.pt-BR.md), um [com pgvector](../deployment.pt-BR.md#postgresql-com-pgvector-na-railway): o padrão não tem) e defina `AGENT_STORE=postgres` e `DATABASE_URL=${{Postgres.DATABASE_URL}}` no backend: tudo vai para lá, inclusive as conversas, e não é preciso volume. Sem volume, defina também `AGENT_SECRETS_KEY` (32 bytes aleatórios em base64) se usar canais do Telegram, ou os tokens deles precisarão ser digitados de novo a cada deploy. Sem PostgreSQL (`AGENT_STORE=memory`), acrescente um volume em `/app/data`, ou cada novo deploy apaga tools e assistants; nesse modo, as conversas se perdem a cada restart de qualquer forma. Opcional: o caminho de health check `/health`.
2. **Frontend**: diretório raiz `frontend`. Defina `BACKEND_URL` com o endereço privado do backend (por exemplo, `http://<backend-service>.railway.internal:<port>`), `AGENT_PLAYGROUND_KEY` com a chave do playground do backend e, antes de dar a ele um domínio público, `FRONTEND_USER` e `FRONTEND_PASSWORD`: quem consegue abrir o frontend pode usar a API pelo proxy dele e ler, alterar ou apagar todos os assistants.

Rode **uma única instância**, com qualquer armazenamento: a trava por thread, o executor das runs e os sinais de cancelamento são locais ao processo (veja [Escala](../deployment.pt-BR.md#escala)). Com `memory`, um restart também apaga threads e runs (os clientes recebem 404 e começam uma thread nova). Mantenha o banco privado: ele guarda conversas e prompts; a auditoria não guarda texto nem chaves.
