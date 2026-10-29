# Proposal

## Why

O chat do front usa um estado global de modelo, prompt e tools. Na 013, escolher um assistant copia os valores dele para esse estado, o que troca o chat de todo mundo e mistura tools de assistants diferentes. Também não há como achar as threads de um assistant: `GET /threads` devolve só ids, e as threads do Node-RED aparecem misturadas. Ver `docs/features/014-chat-por-assistant.md` e o master spec (D-22, D-23, Fase 11).

Decisões:
- **D-22:** como na OpenAI, a thread não pertence a nenhum assistant; ela só guarda a conversa. Cada `POST /chat` pode trazer `assistant_id`, e aquela mensagem usa a configuração do assistant, como uma run. O `/tools/result` segue com o assistant do turno que pediu a tool. Sem `assistant_id`, vale o estado global. (Revisada em 2026-10-27: a primeira versão prendia o assistant à thread pela metadata.)
- **D-23:** `GET /threads` não muda; o resumo para o menu vem de `GET /threads/summaries`.

## What Changes

- **Backend:**
  - `POST /chat` aceita `assistant_id` opcional: aquela mensagem usa modelo, instructions, tools, `temperature` e `top_p` do assistant. Assistant desconhecido → 404 sem gravar nada.
  - `POST /tools/result` continua com o assistant do turno que pediu a tool; se ele foi apagado → 404.
  - Rota nova `GET /threads/summaries` com, por thread: id, criação, último assistant que respondeu, título (primeira mensagem do usuário), quantidade de mensagens e última atividade.
- **Front:**
  - Cada mensagem vai com o `assistant_id` selecionado. "Nova thread" só limpa o chat; a thread é criada na primeira mensagem.
  - Menu de threads no cabeçalho do chat: busca, nova thread, grupos pelo último assistant que respondeu, histórico e apagar.
  - A lista de threads sai da sidebar.
  - A seleção de assistant sobe para o `App`. Com um assistant selecionado, modelo, system instructions e tools da sidebar são os dele e salvam nele; a opção "Sem assistant" usa o estado global.
  - **BREAKING (front):** sai o "Load into chat" da 013, que copiava o assistant para o estado global.
  - O botão `</>` vai para o canto direito do cabeçalho do chat.
- **Docs:** README do monorepo, `frontend/README.md` e master spec §11.

Fora: persistir threads (change 016), paginação do resumo.

## Capabilities

### New Capabilities

Nenhuma.

### Modified Capabilities

- `sync-api`: mensagem com assistant, resultado de tool pelo assistant do turno, resumo das threads; prompt e modelo globais passam a valer só para mensagens sem assistant.
- `web-frontend`: menu de threads no cabeçalho do chat, sidebar ligada ao assistant selecionado, debug no cabeçalho; remove o carregamento do assistant no estado global (da change `assistants-web-view`).

## Impact

- **Pré-requisito:** arquivar `assistants-web-view` antes desta change, porque ela remove um requisito que aquela adiciona.
- **Código backend:** `ChatPromptRequest`, `ChatController`, `ThreadController`, `ChatService`, `ConversationStore`, `RunWorker` (tools do assistant em comum), DTO novo do resumo, testes MockMvc.
- **Código front:** `App.tsx`, `Sidebar.tsx`, `ChatContainer.tsx`, `AssistantPicker.tsx`, novo `ThreadMenu.tsx`, `services/api.ts`, `services/mappers.ts`, `types.ts`, testes Vitest.
- **APIs:** `POST /chat` ganha `assistant_id` opcional e `GET /threads/summaries` é nova; `POST /threads` e `GET /threads` não mudam. O `/v1` não muda; as respostas do `/chat` aparecem nas mensagens do `/v1` com o `assistant_id` de quem respondeu.
- **Segurança (R-15):** editar um assistant no front muda as respostas dos flows que usam o mesmo assistant.
