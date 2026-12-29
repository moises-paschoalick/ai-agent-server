# 011 — Frontend e monorepo

**Fase:** 8 · **Depende de:** 005, 006, 009 · **Change OpenSpec sugerida:** `monorepo-frontend`
**Fonte:** `docs/prds/master-spec.md` §3 (D-15, D-16, D-17), §4 Fase 8, §11, §16 (CA-11, CA-13), §18 (R-11, R-12, Q-11 a Q-14)
**Status:** concluída (change `archive/2026-10-26-monorepo-frontend`) · Q-11: CI com `tsc`, Vitest e build · Q-12: basic auth opcional no nginx · Q-13: Tailwind 4 no build · Q-14: um `.env` na raiz · origem do front: `8928a54`

## Objetivo

Transformar o repositório num monorepo com `backend/` (o Agent Server em Java) e `frontend/` (o playground web, hoje no projeto Python `ai-langchain-openrouter-agent`, pasta `front-web`). O front deve funcionar contra este backend pelo contrato síncrono (Q-1). A chave da API nunca vai para o navegador.

## Escopo

**Dentro:**
- mover o Java para `backend/`;
- trazer o front para `frontend/`, só a versão atual dos arquivos e sem o histórico do repo Python;
- ajustar o cliente da API às respostas deste backend;
- proxy que injeta a chave, no Vite em dev e no nginx no container;
- novo `GET /models` no backend;
- compose com os dois serviços;
- CI do front;
- README do monorepo e deploy dos dois serviços na Railway.

**Fora:**
- front para o `/v1` (assistants e runs);
- login de usuários e multi-tenant;
- redesenho da interface.

## Situação atual do front (`front-web`)

React 19 + Vite + TypeScript, com `lucide-react`. As telas são: sidebar (modelo, system instructions, tools, threads), chat com simulação de tool call e visão de histórico.

O cliente da API (`services/api.ts`) já usa o contrato síncrono (`/threads`, `/chat`, `/tools/result`, `/tools`, `/system-prompt`, `/model`), mas não funciona contra este backend pelos seguintes motivos:

| # | Ponto | Front hoje | Backend |
| --- | --- | --- | --- |
| 1 | Base URL | `http://localhost:5000` fixo | 8080 ou `PORT`; deve ser relativa (`/api`) |
| 2 | Autenticação | não envia chave | toda rota exige `Authorization: Bearer` (D-12) |
| 3 | CORS | front em `:3000` chama outra origem | sem CORS; o proxy resolve com mesma origem |
| 4 | `GET /threads` | espera `[{id, created_at, name}]` (quebra em `t.id.substring`) | devolve `["thread_...", ...]` |
| 5 | `GET /models` | chamado na carga; se falha, nem carrega as tools | não existe |
| 6 | Tool de sistema | lê `is_system` | devolve `kind: "system"` |
| 7 | `/tools/result` | não envia `tool_call_id` | aceita sem ele (usa o mais antigo), mas o certo é enviar |
| 8 | Restos do AI Studio | `GEMINI_API_KEY` no `vite.config`, README do AI Studio, `metadata.json`, Tailwind por CDN e importmap do esm.sh | — |

Já batem: `POST /threads`, `/chat` e `/tools/result` (`type` `message`/`tool_call`), histórico (`role`, `content`), `DELETE /threads/{id}`, `/system-prompt`, `/model` e o CRUD de `/tools` (`name`, `description`, `parameters`, `strict`).

O working tree do repo Python só difere do HEAD por CRLF e por linhas `"peer"` no `package-lock.json`; o que entra no monorepo é o HEAD.

## Requisitos

| ID | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-W01 | Monorepo | Java em `backend/` (Gradle, `src/`, `Dockerfile`), movido com `git mv` para manter o histórico; na raiz ficam `docs/`, `openspec/`, `e2e/`, composes, CI e README; `cd backend && ./gradlew test` passa; links de docs e checklist resolvem |
| RF-W02 | Front no repositório | `frontend/` com o HEAD do `front-web`, origem citada no commit e no README; sem chave nem resto do AI Studio |
| RF-W03 | Cliente adaptado | Base relativa `/api`; `GET /threads` como lista de ids; `kind === "system"` como tool de sistema; `tool_call_id` enviado no `/tools/result`; a mensagem de erro do backend (`error.message`) aparece no toast |
| RF-W04 | Chave fora do navegador | O front chama `/api/...`; o proxy (Vite em dev, nginx no container) repassa ao backend e injeta `Authorization: Bearer <AGENT_PLAYGROUND_KEY>`; a chave não aparece no bundle (`grep` no `dist/`) nem em variáveis `VITE_*` |
| RF-W05 | `GET /models` | 200 com a lista de modelos para o seletor: o padrão, os aliases e os modelos declarados por provedor ativo (`agent.llm.providers.<id>.models`), sem duplicatas; protegido por chave como as demais rotas |
| RF-W06 | Compose e CI | `docker compose up --build` na raiz sobe backend e frontend (front em `http://localhost:3947`); E2E continua passando com o backend em `backend/`; CI roda os testes do backend e o build do front |
| RF-W07 | Documentação | README do monorepo (estrutura, como rodar cada parte, compose, Railway com dois serviços); `frontend/README.md` próprio |

## Detalhes

**Estrutura alvo:**

```
/
├── backend/      Gradle, src/, Dockerfile, .dockerignore
├── frontend/     Vite/React, Dockerfile (build + nginx), nginx.conf
├── e2e/          Node-RED, mock LLM, smoke de provedores
├── docs/  openspec/
├── docker-compose.yml       backend + frontend
├── docker-compose.e2e.yml   build de backend/
├── .github/workflows/ci.yml backend + frontend
├── .env.example  README.md
```

**Proxy:**
- **Em dev:** `vite.config.ts` lê `BACKEND_URL` (padrão `http://localhost:8947`) e `AGENT_PLAYGROUND_KEY` do ambiente do servidor de dev, nunca de `VITE_*`. Ele faz proxy de `/api/*` para `BACKEND_URL/*`, com o header de autorização.
- **No container:** o nginx usa um template com `envsubst` (`BACKEND_URL`, `AGENT_PLAYGROUND_KEY`), serve o `dist/` e repassa `/api/` ao backend. O mesmo vale para a Railway, com o endereço interno do backend.

**`GET /models`:** responde uma lista de strings, no formato que o front já usa:

```json
["openai:gpt-5.4-mini", "fast", "openai:gpt-5.4", "anthropic:claude-sonnet-4-5"]
```

O primeiro item é o padrão (`agent.llm.default`). Depois vêm os aliases e, por fim, os modelos de cada provedor ativo, declarados em configuração. O seletor continua aceitando o valor atual de `GET /model`, mesmo que ele não esteja na lista.

**Railway:** são dois serviços do mesmo repositório.
- **Backend:** root `backend/` (Dockerfile atual).
- **Frontend:** root `frontend/`, com `BACKEND_URL` apontando para o endereço privado do backend e `AGENT_PLAYGROUND_KEY` como variável do serviço.

## Critérios de aceite globais cobertos

- **CA-11:** ciclo síncrono pelo front-web (`/chat` → `tool_call` → `/tools/result` → `message`).
- **CA-13:** `docker compose up --build` sobe front e back e o ciclo funciona sem a chave no navegador.

## Arquivos afetados

- **movidos:** `src/`, `build.gradle`, `settings.gradle`, `gradlew*`, `gradle/`, `Dockerfile`, `.dockerignore` → `backend/`.
- **novos:**
  - `frontend/*`, `frontend/nginx.conf` (template) e `frontend/Dockerfile`;
  - `controller/ModelsController` (ou `GET /models` no `ModelController`) e testes.
- **alterados:**
  - `docker-compose.yml`, `docker-compose.e2e.yml`, `.github/workflows/ci.yml`;
  - `.gitignore`, `.env.example`;
  - `README.md`, `docs/features/check-list.md` (links para `backend/src/...`).

## Questões abertas

Respondidas no `/opsx:propose monorepo-frontend` (26/10/2026):

- [x] **Q-11:** o CI do front roda `tsc --noEmit`, Vitest (cliente da API e mapeadores) e build, e confere que a chave não está no `dist/`.
- [x] **Q-12:** basic auth opcional no nginx (`FRONTEND_USER`/`FRONTEND_PASSWORD`); o README manda ligar antes de expor o front.
- [x] **Q-13:** Tailwind 4 instalado no build do Vite (`@tailwindcss/vite`); fonte Inter pelo `@fontsource-variable/inter`; o front roda sem internet.
- [x] **Q-14:** um `.env` na raiz; o backend importa `../.env` e depois `.env`; os testes do backend zeram as chaves reais para não depender dele.

## Riscos

- **R-11:** o proxy injeta a chave, então qualquer pessoa com acesso ao front usa a API → não expor o front publicamente sem proteção (Q-12); documentar.
- **R-12:** mover para `backend/` quebra caminhos (CI, Docker, E2E, links de docs e do checklist, comandos do README) → `git mv`, checagem de links e E2E completo na verificação da change.
