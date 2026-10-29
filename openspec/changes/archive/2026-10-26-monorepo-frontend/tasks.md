# Tasks

## 1. Backend em `backend/`

- [x] 1.1 Mover com `git mv` para `backend/`: `src/`, `build.gradle`, `settings.gradle`, `gradlew`, `gradlew.bat`, `gradle/`, `Dockerfile`, `.dockerignore`, `FLOW.md`, `FLOW-TOOLS.md` (commit isolado, sem mudar conteúdo); verificar com `git status` mostrando só renames e `cd backend && ./gradlew test` offline e sem `.env` passando
- [x] 1.2 Ajustar `.gitattributes` (`/backend/gradlew`), `.gitignore` (`backend/data/*.json`, `frontend/node_modules/`, `frontend/dist/`) e `spring.config.import` com `../.env` antes de `.env` (design D2); verificar com um teste da ordem dos imports (sem escrever `.env` real no diretório pai), com `bootRun` a partir de `backend/` subindo só com a chave do `.env` da raiz e com `git check-ignore` nos caminhos novos
- [x] 1.3 Atualizar o `docker-compose.e2e.yml` (`build: ./backend`), o CI (job do backend com `working-directory: backend`) e os comandos do README que rodam o backend; verificar com o E2E completo (`up --build --exit-code-from e2e-runner` saindo com 0) e o `actionlint` sem avisos

## 2. `GET /models`

- [x] 2.1 Adicionar `models` ao `AgentLlmProperties.Provider` e `agent.llm.providers.<id>.models=${AGENT_<ID>_MODELS:}` aos cinco provedores; criar o `ModelCatalog` (design D3); verificar com teste unitário: ordem padrão → aliases → modelos de provedores ativos, sem duplicatas, provedor inativo de fora
- [x] 2.2 Criar o `ModelsController` com `GET /models`; verificar com MockMvc o cenário da spec `sync-api` (lista exata) e 401 sem chave

## 3. Frontend em `frontend/`

- [x] 3.1 Copiar o HEAD do `front-web` com `git archive` para `frontend/` (design D4), registrando o hash de origem; verificar que só entraram arquivos versionados, com LF, sem `node_modules`
- [x] 3.2 Limpar os restos do AI Studio e instalar Tailwind 4 e a fonte no build (design D4, D5); verificar com `npm run build` sem avisos, o `dist/` sem referências a `cdn.tailwindcss.com`, `esm.sh` ou `fonts.googleapis.com`, e conferência visual com o front atual
- [x] 3.3 Reescrever o cliente da API e criar os mapeadores; ajustar `App.tsx`, `ChatContainer` e `MessageItem` (base `/api`, threads como ids, `kind`, `tool_call_id`, erro do backend, cargas independentes; design D6); verificar com Vitest (`api.test.ts` e `mappers.test.ts`) e `npm run typecheck`
- [x] 3.4 Configurar o proxy do Vite com a chave do `.env` da raiz (design D7); verificar com `npm run dev` contra o backend local: ciclo `/chat` → `tool_call` → `/tools/result` → resposta, threads, tools (sistema só leitura), seletor de modelos e prompt, e a chave ausente das requisições do navegador

## 4. Imagem, compose e CI do front

- [x] 4.1 Criar `frontend/Dockerfile`, `nginx.conf.template` e o script de basic auth (design D8); verificar que a imagem sobe saudável, que `/api/health` chega ao backend, que com `FRONTEND_USER`/`FRONTEND_PASSWORD` sem credenciais a resposta é 401 e nada chega ao backend, e que a chave não aparece em nenhum arquivo servido
- [x] 4.2 Reescrever o `docker-compose.yml` da raiz com `backend` e `frontend` e atualizar o `.env.example` (design D9); verificar com `docker compose up --build` (front em 3000, backend em 8080, ou outras portas se 8080 estiver ocupada pelo app do usuário): mensagem enviada pelo front recebe a resposta do backend e o assistant sobrevive ao reinício
- [ ] 4.3 Adicionar o job `frontend` ao CI com typecheck, Vitest, build e a checagem da chave no `dist/` (design D10); verificar com `actionlint` e confirmar a execução verde no push da branch

## 5. Documentação

- [x] 5.1 Reescrever o README da raiz para o monorepo e criar `frontend/README.md` (design D11); verificar seguindo o quick start do zero e com o script de links sem quebras
- [x] 5.2 Atualizar os links `../../src/` → `../../backend/src/` no checklist e nas features, a feature 011 (status), o checklist (RF-W, Q-11 a Q-14, CA-11, CA-13) e o master spec (Q-11 a Q-14 respondidas); verificar com o script de links

## 6. Verificação integrada

- [x] 6.1 Rodar `cd backend && ./gradlew clean test` offline e sem `.env`, `npm ci && npm run typecheck && npm test && npm run build` no front, o E2E completo e `openspec validate monorepo-frontend --strict`; todos devem passar
- [x] 6.2 Smoke real com a OpenAI: `docker compose up --build`, abrir o front, conversar, completar um ciclo de tool do cliente (`get_order_status`) e trocar o modelo; confirmar que a chave não aparece nas requisições do navegador (CA-11, CA-13)

## Workflow follow-up

- Arquivar com `/opsx:archive`, criando `openspec/specs/web-frontend` e atualizando `sync-api` e `delivery`.
- Railway: mudar o root directory do serviço atual para `backend/` e criar o serviço do front.
