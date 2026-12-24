# Design

## Context

Motivação: veja `proposal.md`, em "Why".

Hoje:
- **Backend:** `application.properties` tem `server.port=${PORT:8080}`. A imagem do backend não define `PORT`, então a 8080 por dentro vem desse padrão. A imagem única já define `PORT=8080` (nginx) e `BACKEND_PORT=8081`.
- **Compose:** publica `${AGENT_PORT:-8080}:8080` e `${FRONTEND_PORT:-3000}:80`, sem informar a interface. Por isso, o Docker publica em todas as interfaces.
- **Vite:** o dev server usa a porta 3000, no host padrão `localhost`. O backend padrão do proxy é `http://localhost:8080`, e `proxy/playgroundKey.ts` usa o mesmo padrão para decidir se o backend é local e se lê o `playground.key`.
- **Endereços entre containers** usam `backend:8080` (front, compose de integração, Node-RED) e `agent-server:8080` (compose de e2e).
- **Documentação:** cerca de 40 arquivos citam `localhost:3000` ou `localhost:8080`. A coleção (OpenAPI e Postman) é gerada por `docs/collection/generate.py`, e o servidor "Local" da página da API vem de `site/build.py`.

## Goals / Non-Goals

**Goals:**
- Portas locais 3947 (playground) e 8947 (API) em todas as formas de rodar na máquina.
- A porta de dentro dos containers continua 8080, sem mudança na Railway.
- Compose acessível só pela própria máquina, a menos que o usuário peça outra coisa.

**Non-Goals:**
- Mudar a interface em que o backend escuta quando roda direto na máquina (jar ou `bootRun`). Ele continua em todas as interfaces, como hoje, protegido pela chave da API. O playground em modo dev já fica só em `localhost`.
- Mudar o comportamento do Node-RED, do Postgres ou dos composes de integração e e2e.

## Decisions

### 1. Padrão 8947 no `application.properties` e 8080 fixo na imagem
`server.port=${PORT:8947}`. O `backend/Dockerfile` ganha `ENV PORT=8080`, e o `HEALTHCHECK` continua lendo `PORT`. Na Railway, a plataforma injeta `PORT`, que vale mais que o `ENV` da imagem.

- **Alternativa descartada:** manter 8080 no `application.properties` e mudar só o compose. Assim, quem roda `bootRun` ou o jar continuaria disputando a 8080, que é justamente a queixa da proposta.
- **Alternativa descartada:** usar 8947 também dentro do container. Isso mudaria `backend:8080` no front, no compose de integração, no Node-RED e na Railway, sem nenhum ganho, porque essa porta não fica exposta na máquina.

### 2. `AGENT_BIND` única para as duas portas do compose
```yaml
- "${AGENT_BIND:-127.0.0.1}:${AGENT_PORT:-8947}:8080"
- "${AGENT_BIND:-127.0.0.1}:${FRONTEND_PORT:-3947}:80"
```
Uma variável só, porque quem expõe o playground quase sempre expõe a API junto, e vice-versa.

- **Alternativa descartada:** uma variável por serviço. Isso dobraria as opções sem um caso real que precise delas.
- **Alternativa descartada:** manter `0.0.0.0` e só avisar na documentação. O padrão continuaria inseguro, que é o achado S2.

Com `127.0.0.1`, o Docker só aceita conexões da própria máquina. O endereço de origem visto pelo nginx continua sendo o do gateway do Docker, então `TrustedProxies` e o limite de tentativas de login não mudam.

### 3. Porta do vite e endereço local padrão
- `server.port: 3947`. O host continua o padrão do vite, `localhost`.
- `BACKEND_URL` passa a ter `http://localhost:8947` como padrão, tanto em `vite.config.ts` quanto em `proxy/playgroundKey.ts`. Os testes do proxy trocam as URLs de exemplo locais para 8947. As URLs de rede (`192.168.0.10:8080`, `backend:8080`) continuam iguais, porque testam só o host.

### 4. `docker run` na documentação
Exemplos locais:
- **imagem única:** `-p 127.0.0.1:3947:8080`. A porta da imagem única é a do playground, que também repassa `/api`.
- **imagem do backend:** `-p 127.0.0.1:8947:8080`.

Em `docs/deployment.md`, o exemplo de servidor explica que o `127.0.0.1` pressupõe um proxy reverso (https) na frente. Para publicar direto, basta tirar o `127.0.0.1:`.

### 5. Troca da documentação, item por item
A troca é feita arquivo por arquivo, com estas regras:
- `localhost:3000` passa a ser `localhost:3947`.
- `localhost:8080` e `127.0.0.1:8080`, quando falam da máquina, passam a ser `8947`.
- `backend:8080`, `agent-server:8080` e as portas dentro de containers ficam como estão.
- Os exemplos de spec de `tool-flows` (`127.0.0.1:8080` num redirecionamento e `api-loja:3000`) não mudam, porque são endereços ilustrativos de SSRF.
- A coleção é regenerada pelo `generate.py`, e não editada à mão.
- `site/build.py` passa a usar `localhost:8947`, e `site/docs/index.html` é regenerado.

A conferência final é um `git grep` por `localhost:(3000|8080)`, que deve sobrar só no CHANGELOG (histórico) e nas changes arquivadas.

### 6. Segurança na documentação
- Em `docs/security.md`, a seção "Complemento: portas diferentes das padrão" passa a dizer que as portas já mudaram, sem apresentar isso como proteção.
- O item de P1 sobre publicar só em `127.0.0.1` vira o padrão do compose.
- Os guias explicam `AGENT_BIND=0.0.0.0` sempre junto do aviso de trocar `FRONTEND_PASSWORD`.

## Risks / Trade-offs

- **[Clientes locais quebram (n8n, scripts, Postman apontando para `localhost:8080`)]** → Entrada breaking no CHANGELOG, com as duas saídas: trocar para 8947, ou definir `AGENT_PORT=8080` no `.env`.
- **[Quem usa o compose numa VPS, acessando pelo IP, perde o acesso]** → Entrada breaking no CHANGELOG e um parágrafo em `docs/deployment.md` sobre `AGENT_BIND=0.0.0.0` (preferindo um proxy reverso com https).
- **[Conflito com a PR #65 em `site/`]** → As mudanças no site se limitam às linhas de porta. Se a #65 entrar antes, basta refazer a troca nela.
- **[Docker em Windows ou macOS com `127.0.0.1`]** → O Docker Desktop respeita o bind em loopback, e `localhost` no navegador continua funcionando.
- **[Uma porta 3947 ou 8947 em uso na máquina de alguém]** → `FRONTEND_PORT` e `AGENT_PORT` continuam valendo. No vite, `npm run dev -- --port N`.

## Migration Plan

1. Deploy normal: nada muda na Railway, porque `PORT` é injetada e a imagem fixa 8080 por dentro.
2. Quem usa o compose local: depois do `git pull` e do `docker compose up --build`, abre `localhost:3947`. Para manter as portas antigas, defina `FRONTEND_PORT=3000` e `AGENT_PORT=8080` no `.env`.
3. Rollback: reverter a PR. Nenhum dado nem volume depende da porta.
