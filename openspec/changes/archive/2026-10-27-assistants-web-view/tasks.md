# Tasks

## 1. Armazenamento completo (backend)

- [x] 1.1 Em `AssistantRepositoryTest`, adicionar o caso de ida e volta com todos os campos: descrição, tool com `parameters` aninhados (`enum`, `required`), `metadata` com 16 chaves, `temperature`, `top_p` e `response_format` objeto. Grava, reabre no mesmo `@TempDir` e compara com `isEqualTo`. Verificar com `cd backend && ./gradlew test --tests '*AssistantRepositoryTest'`
- [x] 1.2 Adicionar o caso de ordem: três assistants, reabrir e conferir que `findAll()` mantém a ordem de criação. Verificar com o mesmo comando
- [x] 1.3 Se 1.1 ou 1.2 falharem, corrigir `AssistantRepository`/`AtomicJsonFile` até passarem; se passarem de primeira, registrar aqui que nenhuma mudança de produção foi necessária. Verificar com `./gradlew test` completo verde
  - Resultado: os dois casos passaram de primeira, então nenhuma mudança de produção foi necessária; `./gradlew test` verde (273 testes).

## 2. Cliente da API e mapeadores (front)

- [x] 2.1 Adicionar `AssistantSummary` e `AssistantDetail` em `frontend/types.ts`, conforme o design (decisão 4). Verificar com `npm run typecheck`
- [x] 2.2 Adicionar `toAssistantSummary` e `toAssistantDetail` em `frontend/services/mappers.ts`: `created_at` em segundos vira ms; `toolCount`; para tools `function`, nome, descrição e `parameters`; `raw`. Cobrir em `mappers.test.ts` um assistant completo, um sem nome e uma tool sem `description`. Verificar com `npm test`
- [x] 2.3 Adicionar `apiService.listAssistants()` (`/v1/assistants?limit=100&order=desc`, segue `after=<last_id>` enquanto `has_more`, para se `last_id` vier vazio ou repetido) e `apiService.getAssistant(id)` (com `encodeURIComponent`). Cobrir em `api.test.ts`: duas páginas concatenadas na ordem, a URL da segunda com `after`, o laço protegido contra `last_id` repetido e um 404 virando `ApiError` com `error.message`. Verificar com `npm test`

## 3. Tela de assistants (front)

- [x] 3.1 Criar `frontend/components/AssistantsView.tsx`, um painel à direita no estilo do `HistoryView`:
  - **lista:** nome ou "(sem nome)", id, modelo, nº de tools e data; recarregar; estados de carregando, vazio e erro;
  - **detalhe:** carrega por `getAssistant(id)`; voltar; copiar id; instructions completas; tools com `parameters`; metadata; `temperature`, `top_p` e `response_format`; JSON completo em `JsonEditor` `readOnly`;
  - erros (inclusive 404) mostrados dentro do painel.

  Verificar com `npm run typecheck`
- [x] 3.2 Ligar a tela: prop `onOpenAssistants` e botão "Assistants" no cabeçalho da `Sidebar`; estado `showAssistants` no `App`, renderizando o `AssistantsView`. Verificar com `npm run typecheck` e `npm run build`
- [x] 3.3 Verificar à mão com `docker compose up --build`:
  - criar dois assistants por `curl` em `/v1/assistants` e conferir na tela a lista (mais novo primeiro);
  - abrir o detalhe e conferir os campos; copiar o id;
  - apagar um pela API e abrir o detalhe dele, conferindo o 404 no painel;
  - conferir que o chat continua funcionando.
- [x] 3.4 Atualizar `frontend/README.md` com a tela de assistants (lê `/v1` pelo proxy, somente leitura). Verificar lendo o arquivo

## 4. Persistência em operação e documentação

- [x] 4.1 Verificar à mão: com `docker compose up`, criar um assistant, rodar `docker compose restart backend` e conferir que ele continua na tela. Depois `docker compose down -v` e `up`, e conferir que a lista vem vazia
- [x] 4.2 README do monorepo: na Railway, o volume `/app/data` passa de "Optional" a obrigatório quando `AGENT_ASSISTANTS_PERSIST=true`, com o aviso de que sem ele o redeploy apaga tools e assistants. Citar a tela de assistants do playground e o aviso de que ela mostra as `instructions` (basic auth antes de expor). Verificar lendo as seções "Railway" e do playground
- [x] 4.3 Conferir que a chave continua fora do bundle: `npm run build` e procurar o valor de `AGENT_API_KEY` em `frontend/dist/` sem encontrar, como faz o CI

## 5. Integração

- [x] 5.1 Rodar `cd backend && ./gradlew test`, `cd frontend && npm run typecheck && npm test && npm run build` e o E2E (`docker compose -f docker-compose.e2e.yml up --build --exit-code-from e2e-runner`), todos verdes
- [x] 5.2 Atualizar `docs/features/check-list.md` (itens RF-A01 a RF-A09 e CA-15) conforme o que foi verificado

## 6. Revisão da tela: dropdown e CRUD (pedido depois da 3.3)

- [x] 6.1 Cliente: `createAssistant(body)` (`POST /v1/assistants`), `updateAssistant(id, body)` (`POST /v1/assistants/{id}`) e `deleteAssistant(id)` (`DELETE`). Mapeadores `toAssistantForm` (assistant → campos do editor, tools e metadata como JSON formatado) e `fromAssistantForm` (editor → corpo do `/v1`; valida tools como array e metadata como objeto; `temperature`/`top_p` vazios viram `null`). Testes no Vitest para as três chamadas, a ida e volta do formulário e os erros de JSON. Verificar com `npm test`
- [x] 6.2 `components/AssistantEditor.tsx`: modal de criar/editar com nome, descrição, modelo (`GET /models` + atual), instructions, `temperature`, `top_p`, tools e metadata (`JsonEditor`); na edição, id com copiar e JSON completo recolhível; erros do backend dentro do modal sem perder o que foi digitado. Verificar com `npm run typecheck`
- [x] 6.3 `components/AssistantPicker.tsx` no topo da `Sidebar`, no lugar do campo "Assistant Name": `<select>` com todos (nome ou "(sem nome)" · modelo), botões criar/editar/apagar (editar e apagar desabilitados sem seleção), `confirm` com nome e id antes de apagar, recarga depois de cada ação, erro no próprio componente, 404 na edição recarrega a lista. Remover `AssistantsView`, o botão 🤖 e o estado `showAssistants`. Verificar com `npm run typecheck` e `npm run build`
- [x] 6.4 Atualizar `frontend/README.md`, o README do monorepo e `docs/features/013-assistants-no-front.md`/master spec (D-21, RF-A05/RF-A06) para o dropdown e o CRUD. Verificar lendo os arquivos
- [x] 6.5 Verificar à mão no front reconstruído (`docker compose up -d --build frontend`): criar, selecionar, editar instructions, copiar id, apagar com confirmação e cancelar, JSON inválido bloqueado, 400 do backend no modal, e o chat funcionando. Rodar de novo `npm run typecheck && npm test && npm run build` e a checagem da chave no bundle

## 7. Segunda revisão: carregar no chat e sidebar recolhível (pedido depois da 6.5)

- [x] 7.1 Mapeador `toChatTools(assistant)` (tools `function` → corpo de `/tools`) com teste no Vitest; `handleApplyAssistant` no `App`: `PUT /model`, `PUT /system-prompt`, upsert das tools sem apagar as outras nem alterar as de sistema, atualiza `config` e recarrega as tools. Verificar com `npm test`
- [x] 7.2 `AssistantPicker`: carregar ao escolher, ao salvar e pelo link "Load into chat"; recarregar a página não carrega. Verificar com `npm run typecheck`
- [x] 7.3 Sidebar recolhível: botão no cabeçalho da sidebar, botão de abrir no cabeçalho do chat, animação de largura, `inert` e estado em `localStorage`. Verificar com `npm run build` e a checagem da chave no bundle
- [x] 7.4 Atualizar spec (`web-frontend`), design (decisões 6 e 7), feature 013, D-21 e READMEs. Verificar com `openspec validate assistants-web-view --strict`
- [x] 7.5 Verificar à mão no front reconstruído: escolher "Teste" mostra as instructions e o modelo dele na sidebar e o chat responde com elas; "Load into chat" com um assistant só; salvar no editor recarrega; tools do assistant aparecem na lista de tools; recolher, recarregar e reabrir a sidebar

## Workflow follow-up

- Criar o volume `/app/data` no serviço do backend na Railway.
- `/opsx:archive assistants-web-view` depois da revisão e commit no branch da feature.
