# Proposal

## Why

O backend está completo (features 001 a 010), mas o único cliente visual do contrato síncrono, o playground web, mora noutro repositório: na pasta `front-web` do projeto Python `ai-langchain-openrouter-agent`. Ele aponta para `localhost:5000`, não envia a API key, quebra com o formato de `GET /threads` deste backend e depende de um `GET /models` que não existe aqui. Por isso o CA-11 (ciclo síncrono pelo front) nunca foi fechado.

Juntar backend e frontend num monorepo deixa os dois versionados, testados e publicados juntos. Ver `docs/features/011-frontend.md` e o master spec (D-15 a D-17, Fase 8).

Decisões desta change:
- **Estrutura:** `backend/` + `frontend/`; o front entra sem o histórico do repo Python.
- **Acesso ao backend:** proxy de mesma origem que injeta a chave, sem CORS.
- **Modelos:** novo `GET /models`.
- **Q-11:** CI do front com `tsc`, build e Vitest.
- **Q-12:** basic auth opcional no nginx.
- **Q-13:** Tailwind no build do Vite.
- **Q-14:** um `.env` na raiz.

## What Changes

- **BREAKING (layout do repositório):** o projeto Java vai para `backend/`, com `git mv` para manter o histórico: `src/`, Gradle, wrapper, `Dockerfile` e `.dockerignore`. Comandos passam a rodar de `backend/` (`cd backend && ./gradlew test`). Compose, CI, E2E, README e links de docs são atualizados.
- **`frontend/`:** a versão atual (HEAD) do `front-web`, sem o histórico e com a origem citada. Saem os restos do AI Studio: `GEMINI_API_KEY` no `vite.config`, README do AI Studio, `metadata.json`, importmap do esm.sh e Tailwind por CDN, que passa a ser instalado no build.
- **Cliente da API do front adaptado ao backend:**
  - base relativa `/api`;
  - `GET /threads` como lista de ids;
  - tool de sistema por `kind`;
  - `tool_call_id` enviado no `/tools/result`;
  - a mensagem de erro do backend exibida.
- **Chave fora do navegador:**
  - em dev, o proxy do Vite injeta `Authorization: Bearer` a partir de `AGENT_API_KEY` do ambiente do servidor de dev;
  - no container, um nginx serve o build e faz o mesmo proxy para `BACKEND_URL`;
  - basic auth opcional (`FRONTEND_USER`/`FRONTEND_PASSWORD`).
- **Backend:** `GET /models` lista o modelo padrão, os aliases e os modelos declarados por provedor ativo (`agent.llm.providers.<id>.models`). O backend também lê o `.env` da raiz quando roda de `backend/`.
- **Compose:** `docker-compose.yml` sobe backend e frontend, com o front em `http://localhost:3000`. `docker-compose.e2e.yml` passa a usar `backend/`.
- **CI:** dois jobs, os testes do backend e o front (`npm ci`, `tsc --noEmit`, Vitest e build).
- **README do monorepo:** estrutura, como rodar cada parte, compose e Railway com dois serviços. O front ganha o seu próprio `frontend/README.md`.

Fora desta change: o front para o `/v1`, login de usuários, redesenho da interface e testes de componentes ou E2E do front.

## Capabilities

### New Capabilities

- `web-frontend`: o playground web — conversa pelo contrato síncrono com ciclo de tool do cliente, gestão de threads, tools, prompt e modelo — e como ele é servido (proxy de mesma origem com a chave fora do navegador, basic auth opcional, imagem própria).

### Modified Capabilities

- `sync-api`: novo `GET /models` para o seletor de modelo.
- `delivery`:
  - o compose local sobe backend e frontend;
  - o CI também verifica o frontend;
  - o backend vive em `backend/` e lê o `.env` da raiz.

## Impact

- **Repositório:** todos os caminhos do backend mudam (`src/...` → `backend/src/...`). IDE, scripts locais e a Railway precisam apontar para `backend/`. O `data/` local (ignorado pelo git) passa a ser `backend/data/` quando o backend roda de `backend/`, a menos que `AGENT_DATA_DIR` diga outro caminho.
- **Backend:**
  - `ModelController` (ou um controller novo) com `GET /models`;
  - `AgentLlmProperties.Provider` ganha `models`;
  - `spring.config.import` inclui `../.env`.
- **Frontend:**
  - dependências npm: `tailwindcss` e `@tailwindcss/vite`, `vitest` (dev);
  - imagem `nginx`.
- **Docs:** README, `.env.example`, feature 011, checklist e master spec; links do checklist para `backend/src/...`.
- **Deploy:** a Railway passa a ter dois serviços (root `backend/` e root `frontend/`).
