# 013 — Armazenamento dos assistants e listagem no front

**Fase:** 10 · **Depende de:** 007, 011 · **Change OpenSpec sugerida:** `assistants-web-view`
**Fonte:** `docs/prds/agentcore-master-spec.md` §3 (D-20, D-21), §4 Fase 10, §12.3, §16 (CA-15), §18 (R-14)

## Objetivo

Garantir que cada assistant cadastrado pelo `/v1` fique guardado com todas as suas informações e sobreviva a restart e redeploy. O front passa a listar os assistants num dropdown no topo da sidebar, a criar, editar e apagar cada um (CRUD pelo `/v1`) e a carregar o escolhido no chat.

Hoje quem cadastra um assistant (Node-RED, `curl`, script de setup) não tem como ver no front o que existe no backend: id, modelo, instructions e tools. Para saber o `assistant_id` de um flow é preciso chamar a API na mão.

## Escopo

**Dentro:**
- armazenamento no arquivo `data/assistants.json` atual (`AssistantRepository` + `AtomicJsonFile`), sem banco (D-20);
- teste de ida e volta: todos os campos do assistant voltam iguais depois de recriar o repositório a partir do arquivo;
- volume persistente documentado no compose e na Railway (`/app/data`);
- no front, um dropdown de assistants no topo da sidebar, com criar, editar e apagar, usando as rotas do `/v1` pelo proxy `/api` (D-21);
- testes do cliente da API e do mapeador no Vitest.

**Fora:**
- PostgreSQL ou outro banco (Q-7 continua em aberto);
- persistência de threads e runs;
- o chat chamar o `/v1` com `assistant_id`: ele continua no contrato síncrono (Q-1); carregar um assistant só copia modelo, instructions e tools para o estado global desse contrato;
- endpoint novo no backend ou campo novo na resposta `/v1` (o contrato OpenAI não muda).

## Situação atual

- **Backend:** `Assistant` guarda `id`, `created_at`, `name`, `description`, `model`, `instructions`, `tools` (com o JSON Schema completo), `metadata`, `temperature`, `top_p` e `response_format`. O `AssistantRepository` mantém tudo em memória, na ordem de criação, e grava o arquivo inteiro a cada `save` e `delete` (escrita atômica). Com `AGENT_ASSISTANTS_PERSIST=false` nada é lido nem gravado (D-4).
- **Arquivo ilegível:** o backend sobe vazio, loga ERROR e guarda o arquivo antigo como backup na próxima escrita.
- **Compose:** o volume `agentcore-data` já monta `/app/data`. Na Railway o volume é opcional e não está criado; sem ele, cada deploy apaga os assistants.
- **API:** `GET /v1/assistants` já devolve a lista paginada (`limit` até 100, `after`, `has_more`). O proxy do front repassa qualquer `/api/*` ao backend com a chave, então `/api/v1/assistants` já funciona sem mudar o nginx nem o Vite.
- **Front:** não lê o `/v1`. A sidebar mostra uma configuração local de "assistant" (nome, modelo, system prompt e tools do contrato síncrono) que não tem relação com os assistants do `/v1`.

## Requisitos

| ID | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-A01 | Armazenamento completo | Um assistant com todos os campos preenchidos (incluindo tool com `parameters` aninhados, `metadata` com 16 chaves, `temperature`, `top_p` e `response_format` objeto) volta igual de `GET /v1/assistants/{id}` depois de recriar o `AssistantRepository` a partir do arquivo |
| RF-A02 | Sobrevive a restart | Com `persist=true`, `docker compose restart backend` mantém a lista; `docker compose down -v` apaga. Com `persist=false` o arquivo não é criado |
| RF-A03 | Volume na Railway | README: criar o volume em `/app/data` no serviço do backend é passo obrigatório quando `AGENT_ASSISTANTS_PERSIST=true`; sem volume, explicar que o redeploy apaga os assistants |
| RF-A04 | Cliente da API | `apiService.listAssistants()` busca todas as páginas de `/api/v1/assistants` (`limit=100`, `order=desc`, segue `after` até `has_more=false`); `apiService.getAssistant(id)` lê um. Erro `/v1` (`error.message`) vira `ApiError` como nas outras chamadas |
| RF-A05 | Dropdown de assistants | No topo da sidebar, no lugar do campo local "Assistant Name": todos os assistants (nome ou "(sem nome)" · modelo), mais novo primeiro; recarregar; estado vazio e erro visíveis; escolher (ou "Load into chat") carrega modelo, instructions e tools no chat por `PUT /model`, `PUT /system-prompt` e upsert em `/tools`, sem apagar outras tools nem mexer nas de sistema; recarregar a página não carrega. A sidebar pode ser recolhida |
| RF-A06 | CRUD | Criar (+) e editar (✎) num modal com nome, descrição, modelo, instructions, `temperature`, `top_p`, tools (JSON no formato OpenAI) e metadata; id copiável e JSON salvo na edição; JSON inválido bloqueado antes de enviar; erros do backend no modal. Apagar (🗑) com confirmação |
| RF-A07 | Chave fora do navegador | As chamadas novas passam só pelo proxy `/api`; nenhuma variável `VITE_*` nova; a checagem de chave no bundle do CI continua verde (D-16) |
| RF-A08 | Testes | Vitest cobre a paginação do `listAssistants` (duas páginas, `has_more`) e o mapeamento snake_case → tipo do front; `./gradlew test` cobre o RF-A01 |
| RF-A09 | Documentação | README do monorepo e `frontend/README.md` descrevem a tela de assistants e o volume |

## Detalhes

**Fluxo da tela:**

```
 navegador                 proxy (Vite / nginx)               backend
 Assistants ──GET /api/v1/assistants?limit=100&order=desc──►  /v1/assistants  ──► AssistantRepository
            ◄── {data, has_more, last_id} ──────────────────                        (memória + data/assistants.json)
   has_more? ──GET ...&after=<last_id>──►  ...
 clique      ──GET /api/v1/assistants/{id}──►  /v1/assistants/{id}
```

O proxy injeta `Authorization: Bearer <AGENT_API_KEY>`. O header `OpenAI-Beta` não é necessário: o backend o aceita e ignora (D-3).

**Tipos no front (`types.ts`):**

```ts
export interface AssistantSummary { id: string; name: string | null; model: string; toolCount: number; createdAt: number; }
export interface AssistantDetail extends AssistantSummary {
  description: string | null; instructions: string | null;
  tools: { name: string; description?: string; parameters?: unknown }[];
  metadata: Record<string, string>; temperature: number | null; topP: number | null;
  responseFormat: unknown; raw: unknown;
}
```

O mapeamento fica em `services/mappers.ts`, junto com os existentes. `created_at` vem em segundos e vira milissegundos.

**Componentes:** `components/AssistantPicker.tsx` (dropdown e ações, no topo da `Sidebar`) e `components/AssistantEditor.tsx` (modal de criar/editar, reaproveitando `Modal` e `JsonEditor`). A primeira versão, um painel somente leitura à direita, foi trocada depois da revisão da tela (2026-10-27). Na segunda revisão, escolher um assistant passou a carregá-lo no chat (`handleApplyAssistant` no `App`) e a sidebar ficou recolhível.

**Armazenamento:** o formato do arquivo não muda. O teste do RF-A01 usa um diretório temporário: cria, grava, instancia um repositório novo no mesmo diretório e compara pela `AssistantView`.

## Critérios de aceite globais cobertos

- **CA-15:** um assistant cadastrado por `POST /v1/assistants` (Node-RED ou `curl`) aparece no front com todas as informações e continua lá depois de `docker compose restart backend`.

## Arquivos afetados

- **alterados:** `frontend/services/api.ts`, `frontend/services/mappers.ts`, `frontend/types.ts`, `frontend/components/Sidebar.tsx`, `frontend/components/ChatContainer.tsx`, `frontend/App.tsx`, `frontend/services/api.test.ts`, `frontend/services/mappers.test.ts`, `README.md`, `frontend/README.md`.
- **novos:** `frontend/components/AssistantPicker.tsx`, `frontend/components/AssistantEditor.tsx`; teste de ida e volta em `backend/src/test/java/com/agentcore/assistants/`.
- **specs:** `web-frontend` (tela de assistants) e `v1-assistants` (armazenamento completo e persistente).

## Riscos

- **R-14:** as `instructions` podem ter prompts reais, e o front passa a exibi-las. Quem acessa o front lê todos os prompts → mesma mitigação do R-11: basic auth obrigatório antes de expor o front; para dados reais, `AGENT_ASSISTANTS_PERSIST=false` (D-4) continua valendo e a tela mostra só o que está em memória. Com o CRUD, quem acessa o front também altera e apaga assistants usados por flows, e carregar um assistant troca o prompt e o modelo do chat para todos.
- **Arquivo único:** muitos assistants ou escrita concorrente de várias instâncias do backend corrompem ou perdem dados. Hoje há uma instância só; se escalar, a Q-7 (PostgreSQL) volta à mesa.
