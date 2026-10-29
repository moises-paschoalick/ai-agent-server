# Design

## Context

Ver proposal.md (Why) e `docs/features/011-frontend.md`, que tem a tabela do que não bate entre o front e o backend.

**Repositório hoje:**
- Na raiz estão o projeto Gradle (`build.gradle`, `settings.gradle`, `gradlew*`, `gradle/`, `src/`), o `Dockerfile` e o `.dockerignore` do backend, os composes, `.github/`, `e2e/`, `docs/`, `openspec/`, `README.md`, `.env.example` e dois docs antigos do backend (`FLOW.md`, `FLOW-TOOLS.md`).
- O `.gitignore` ignora `.env` e `data/*.json` só na raiz.

**Backend:**
- `spring.config.import=optional:file:.env[.properties]` e `agent.data-dir=${AGENT_DATA_DIR:./data}` são relativos ao diretório de trabalho.
- `AgentLlmProperties.Provider` não tem lista de modelos.
- `ProviderRegistry` sabe quais provedores estão ativos.
- O `ModelController` atende `/model`.

**Front** (`front-web` do projeto Python, HEAD):
- React 19, Vite 6 e TypeScript 5.8, com `lucide-react`.
- `services/api.ts` com `BASE_URL` fixo.
- O mapeamento das respostas fica espalhado no `App.tsx`.
- Tailwind e React vêm de CDN e importmap; a fonte Inter vem do Google Fonts.
- `vite.config.ts` expõe `GEMINI_API_KEY`.
- O working tree só difere do HEAD por CRLF.

## Goals / Non-Goals

**Goals:**
- `git log --follow` continua funcionando nos arquivos do backend.
- A mesma imagem do backend serve ao compose, ao E2E e à Railway; o front tem a sua própria.
- A chave do backend nunca chega ao navegador; o front funciona offline depois do build.

**Non-Goals:**
- Workspaces npm ou ferramentas de monorepo (Nx, Turborepo): são só duas pastas com build próprio.
- Testes de componente ou E2E de navegador do front.
- Mudar o visual do front.

## Decisions

### D1. Mover o backend com `git mv`

Vão para `backend/`:
- `src/`, `build.gradle`, `settings.gradle`, `gradlew`, `gradlew.bat`, `gradle/`;
- `Dockerfile`, `.dockerignore`;
- `FLOW.md` e `FLOW-TOOLS.md`.

Continuam na raiz: `.gitattributes`, `.gitignore` (com as regras do Gradle e do Node, que valem em qualquer pasta), `.env.example`, os composes, `.github/`, `e2e/`, `docs/`, `openspec/` e `README.md`.

O `.gitignore` passa a ignorar também `backend/data/*.json`, `frontend/node_modules/` e `frontend/dist/`, porque hoje só existem `/dist/` e nada de `node_modules`. No `.gitattributes`, `/gradlew text eol=lf` vira `/backend/gradlew text eol=lf`.

O `data/` local da raiz é ignorado pelo git e é usado pelo app que roda na IDE. Ele não é tocado; o README explica que, rodando de `backend/`, o padrão vira `backend/data/` (ou `AGENT_DATA_DIR`).

O move é um commit só, sem mudar conteúdo, para o git detectar os renames. As correções de caminho vêm em commits seguintes.

- **Alternativa:** manter o Java na raiz. Foi descartada pela decisão D-15.

### D2. `.env` da raiz lido pelo backend

`spring.config.import=optional:file:../.env[.properties],optional:file:.env[.properties]`.

Rodando de `backend/`, lê o `.env` da raiz e, se existir, um `.env` local, que prevalece por vir depois na lista. Variáveis de ambiente continuam acima dos dois. No container não há `.env`, porque o `.dockerignore` os exclui.

- **Risco:** rodando da raiz (por exemplo, numa configuração antiga da IDE), `../.env` aponta para fora do repositório. Ver Risks.

### D3. `GET /models`

- **Configuração:** `AgentLlmProperties.Provider` ganha `List<String> models` (vazio por padrão). O `application.properties` declara `agent.llm.providers.<id>.models=${AGENT_<ID>_MODELS:}` para os cinco provedores (`AGENT_OPENAI_MODELS`, `AGENT_ANTHROPIC_MODELS`, `AGENT_GEMINI_MODELS`, `AGENT_OPENROUTER_MODELS`, `AGENT_XAI_MODELS`), como listas separadas por vírgula.
- **Serviço:** um `ModelCatalog` monta um `LinkedHashSet`, nesta ordem:
  1. `agent.llm.default`;
  2. nomes dos aliases, em ordem alfabética para ser estável;
  3. `<id>:<modelo>` de cada provedor ativo, em ordem de id.
- **Controller:** novo `ModelsController` com `GET /models`. O `/model` continua no `ModelController`.

Testes: unitário do `ModelCatalog` (ordem, duplicatas, provedor inativo) e MockMvc da rota (401 sem chave).

- **Alternativa:** consultar a API de cada provedor para listar modelos. Seria lento, dependeria de rede e cada provedor tem uma API diferente.

### D4. Front copiado do HEAD

`git -C <repo python> archive HEAD front-web | tar -x --strip-components=1 -C frontend`. Assim entram só arquivos versionados, com LF, sem `node_modules`. O commit cita o repositório e o hash de origem.

Limpeza:
- remover `metadata.json` e o README do AI Studio (novo `frontend/README.md`);
- tirar o `define` de `GEMINI_API_KEY` do `vite.config.ts`;
- tirar o importmap, o script do Tailwind CDN e o link do Google Fonts do `index.html`;
- `package.json` com `name: "agentcore-frontend"` e scripts `dev`, `build`, `preview`, `typecheck` (`tsc --noEmit`) e `test` (`vitest run`).

### D5. Tailwind 4 e fonte no build

- **Tailwind:** `tailwindcss` e `@tailwindcss/vite`, com `@import "tailwindcss";` no `index.css`. O Tailwind 4 varre os arquivos do projeto sozinho, e as classes arbitrárias usadas (`bg-[#0b0b0b]` etc.) funcionam.
- **Fonte:** `@fontsource-variable/inter` importada no `index.tsx`, com fallback `sans-serif`.

O build passa a conter todo o CSS e a fonte, e o front roda sem internet. A conferência é visual, comparando com o front atual (mesmas cores e espaçamentos).

- **Alternativa:** Tailwind 3 com PostCSS. Exigiria mais configuração para o mesmo resultado.

### D6. Cliente da API e mapeadores

- **`services/api.ts`:**
  - um `request(path, init)` com base `/api`, JSON e `Content-Type` só quando há corpo;
  - em erro, lança `ApiError(status, message)` com `error.message` do corpo, ou `HTTP <status>` quando o corpo não for JSON;
  - `sendToolResult(conversationId, toolName, toolOutput, toolCallId?)`.
- **`services/mappers.ts`** (funções puras):
  - `toThreads(ids: string[])` → `{conversation_id, name, createdAt}` (nome = id; `createdAt` = 0, já que o backend não informa);
  - `toTools(views)` → `is_system = kind === "system"`;
  - `modelOptions(models, current)` → a lista com o atual incluído quando ele faltar.
- **`App.tsx`:**
  - usa os mapeadores;
  - mostra `err.message` no toast;
  - carrega prompt, modelos, tools e threads em `try` independentes, para que uma falha não derrube as outras.
- **`MessageItem` e `ChatContainer`:** passam o `toolCallId` da mensagem para `onToolSubmit`.

**Vitest:** `api.test.ts` (fetch mockado: caminho `/api/...`, corpo, `ApiError` com mensagem do backend e sem corpo) e `mappers.test.ts`. Ambiente `node`, sem jsdom, porque não há teste de componente.

### D7. Proxy em dev (Vite)

O `vite.config.ts` usa `loadEnv(mode, <raiz do repo>, '')` só dentro da config, para ler `BACKEND_URL` (padrão `http://localhost:8080`) e `AGENT_API_KEY` do `.env` da raiz ou do ambiente.

`server.proxy['/api']` tem `target: BACKEND_URL`, `changeOrigin`, `rewrite` que tira `/api` e `headers: { Authorization: 'Bearer ' + key }`.

O `envDir` não muda e não há variáveis `VITE_*`. Só variáveis `VITE_*` chegam ao cliente, então a chave fica no processo do Vite. A porta de dev continua 3000.

### D8. Imagem do front: build + nginx

**`frontend/Dockerfile`:**
1. **Estágio de build:** `node:22-alpine`, `npm ci`, `npm run build`. O typecheck e os testes rodam no CI, não na imagem.
2. **Estágio final:** `nginx:1.27-alpine`, com o `dist/` em `/usr/share/nginx/html` e `nginx.conf.template` em `/etc/nginx/templates/default.conf.template`. O entrypoint oficial aplica `envsubst` com as variáveis definidas.
3. `ENV PORT=80 BACKEND_URL=http://backend:8080`.

**Template:**
- `listen ${PORT}`;
- `location /` com `try_files $uri /index.html`;
- `location /api/` com `proxy_pass ${BACKEND_URL}/` e `proxy_set_header Authorization "Bearer ${AGENT_API_KEY}"`. Isso substitui qualquer `Authorization` vindo do navegador, inclusive o do basic auth;
- `include /etc/nginx/auth.conf;` no `server`.

**Basic auth:** o script `/docker-entrypoint.d/15-basic-auth.sh` grava `/etc/nginx/auth.conf`:
- com `FRONTEND_USER` e `FRONTEND_PASSWORD` definidos, grava `auth_basic "AgentCore"; auth_basic_user_file /etc/nginx/htpasswd;` e cria o `htpasswd` com o esquema `{PLAIN}`, que o nginx suporta;
- sem elas, grava um arquivo vazio.

O `{PLAIN}` não piora a segurança: a senha já está em texto na variável de ambiente do container. O script roda antes do envsubst, que é o 20.

**Healthcheck:** `wget -qO- http://127.0.0.1:${PORT}/healthz` e não `localhost`, porque no Alpine `localhost` resolve para IPv6 (lição da 009). O `/healthz` responde `ok` com `auth_basic off`: sem isso, com o basic auth ligado, o healthcheck recebia 401 e o container nunca ficava saudável (achado no teste manual). Ele não expõe nada do backend.

- **Alternativa:** um servidor Node (Express) para servir e fazer o proxy. Seria mais uma dependência e mais código, para o que o nginx já faz.

### D9. Compose

O `docker-compose.yml` da raiz tem dois serviços:
- **`backend`:** `build: ./backend`, `env_file: .env` (opcional), porta `${AGENTCORE_PORT:-8080}:8080` e volume `agentcore-data:/app/data`. O nome do volume é mantido, para reaproveitar dados existentes.
- **`frontend`:** `build: ./frontend`, porta `${FRONTEND_PORT:-3000}:80`, `BACKEND_URL=http://backend:8080`, `AGENT_API_KEY`, `FRONTEND_USER` e `FRONTEND_PASSWORD` vindos do `.env` por interpolação, e `depends_on: backend: service_healthy`.

O `.env.example` ganha `AGENT_API_KEY` (uma das chaves de `AGENT_API_KEYS`, usada só pelo proxy do front), `FRONTEND_USER`, `FRONTEND_PASSWORD`, `BACKEND_URL` (dev) e os `AGENT_<ID>_MODELS`.

No `docker-compose.e2e.yml`, `agentcore.build` passa a ser `./backend`. Nada mais muda: os volumes de `e2e/` são relativos à raiz.

### D10. CI com dois jobs

**`backend`:**
- `defaults.run.working-directory: backend`;
- `setup-java` 21, `setup-gradle` e `./gradlew test`;
- relatórios de `backend/build/reports/tests/test/` como artifact quando falha.

**`frontend`:**
- `defaults.run.working-directory: frontend`;
- `setup-node` 22 com `cache: npm` e `cache-dependency-path: frontend/package-lock.json`;
- `npm ci`, `npm run typecheck`, `npm test` e `npm run build`;
- um passo final verifica que o `dist/` não contém o valor de um `AGENT_API_KEY` de teste definido no job (RF-W04).

O badge do README continua apontando para `ci.yml`.

### D11. Documentação e links

**README da raiz:**
- visão do monorepo (árvore);
- quick start com `docker compose up --build`;
- "Backend" com o conteúdo atual e os comandos prefixados com `cd backend`;
- "Frontend" (dev com `npm run dev`, variáveis, proxy, basic auth);
- Railway com dois serviços (root dir `backend` e `frontend`; `BACKEND_URL` com o domínio privado do backend; R-11).

**Outros:**
- `frontend/README.md` curto.
- Links no checklist e nas features: `../../src/` → `../../backend/src/`, conferidos pelo script de links usado nas changes anteriores.
- O master spec só cita caminhos em texto, e as referências a `src/` passam a `backend/src/` onde forem links.

## Risks / Trade-offs

- [IDE ou scripts locais apontando para a raiz quebram depois do move] → O README explica a mudança (importar `backend/` como projeto Gradle). A release notes da PR avisa.
- [Rodando o backend da raiz, `../.env` lê um arquivo fora do repositório] → O import é `optional`. O caso só ocorre com uma configuração antiga, e o README orienta rodar de `backend/`.
- [O proxy injeta a chave: quem acessa o front usa a API (R-11)] → Basic auth opcional, e o README manda ligá-lo em deploy público. No compose local fica desligado.
- [nginx resolve `BACKEND_URL` só na subida; se o backend trocar de IP (Railway), o proxy fica velho] → Na Railway o domínio privado é estável. Se der problema, usar `resolver` com variável no `proxy_pass`. Fica registrado no README.
- [Tailwind 4 gerar CSS diferente do CDN (v3) em alguma classe] → Conferência visual na verificação. As classes usadas são utilitárias comuns.
- [Lockfile do repo Python com `"peer"` divergente] → `npm install` das dependências novas regenera o lock; o CI usa `npm ci`.

## Migration Plan

1. Merge da PR.
2. Cada desenvolvedor aponta a IDE para `backend/` e, se quiser os dados atuais, move `data/` para `backend/data/` ou define `AGENT_DATA_DIR`.
3. **Railway:** o serviço atual do backend passa a ter root directory `backend`. Cria-se o serviço do front com root `frontend`, `BACKEND_URL` (domínio privado do backend), `AGENT_API_KEY` e, se público, `FRONTEND_USER` e `FRONTEND_PASSWORD`.

**Rollback:** reverter a PR. O move é um commit isolado.

## Open Questions

Nenhuma; Q-11 a Q-14 foram respondidas no propose.
