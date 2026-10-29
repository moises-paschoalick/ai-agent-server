# 014 — Chat por assistant e menu de threads

**Fase:** 11 · **Depende de:** 013 · **Change OpenSpec:** `assistant-scoped-chat`
**Fonte:** `docs/prds/agentcore-master-spec.md` §3 (D-22, D-23), §4 Fase 11, §11, §16 (CA-16), §18 (R-15)

## Objetivo

O chat do front passa a responder com o assistant escolhido, sem mexer no estado global de ninguém. O modelo é o da OpenAI: a thread só guarda a conversa e não pertence a nenhum assistant, e quem escolhe o assistant é cada mensagem, como uma run do `/v1`. No front, um menu no topo do chat lista todas as threads, agrupadas pelo último assistant que respondeu e com busca. Assim fica fácil achar a thread de qualquer assistant, inclusive as criadas pelo Node-RED.

> **Revisão (2026-10-27):** a primeira versão prendia o assistant à thread (`metadata.assistant_id` gravado no `POST /threads`). Ela foi trocada pelo modelo da OpenAI: `assistant_id` em cada `POST /chat`.

## Situação anterior

- **Chat síncrono:** `POST /chat` usava um estado global (`PUT /system-prompt`, `PUT /model` e o registro `/tools`). Mudar um deles mudava o chat de todos.
- **013 (revisão 2):** escolher um assistant copiava o modelo, as instructions e as tools dele para esse estado global ("Load into chat").
- **Threads:** `GET /threads` devolve só ids, e o front listava esses ids na sidebar.
- **Backend:** o sync e o `/v1` já usam o mesmo `ConversationStore`. Cada mensagem tem `assistant_id` quando veio de uma run. O `RunWorker` já monta a configuração da execução a partir das tools do assistant.

## Escopo

**Dentro:**
- **Mensagem com assistant:** `POST /chat` aceita `assistant_id` opcional.
  - Aquela mensagem usa modelo, instructions, tools, `temperature` e `top_p` do assistant, lidos a cada chamada.
  - A resposta gravada leva o `assistant_id`.
  - Sem `assistant_id`, usa o estado global.
  - Um id desconhecido dá 404 sem gravar nada.
- **Tool pelo assistant do turno:** `POST /tools/result` continua com o assistant do turno que pediu a tool, como uma run, que mantém o seu assistant até receber os `tool_outputs`. Se ele foi apagado nesse meio tempo, 404.
- **Thread sem dono:** `POST /threads` não muda e a thread não pertence a nenhum assistant. A mesma thread pode ter mensagens de assistants diferentes, e o modelo recebe o histórico inteiro.
- **Resumo das threads:** rota nova `GET /threads/summaries` com, por thread, id, `created_at`, último assistant que respondeu, título (primeira mensagem do usuário), quantidade de mensagens e última atividade. Mais recente primeiro.
- **Front — mensagens e threads:**
  - cada mensagem vai com o `assistant_id` selecionado;
  - "Nova thread" só limpa o chat, e a thread é criada na primeira mensagem;
  - menu de threads no cabeçalho do chat com busca, grupos pelo último assistant que respondeu (o selecionado primeiro, "Sem assistant" no fim), histórico e apagar;
  - abrir uma thread seleciona o último assistant dela;
  - trocar o assistant abre a thread mais recente que ele respondeu, ou uma conversa vazia;
  - a lista de threads sai da sidebar.
- **Front — sidebar:** com um assistant selecionado, os campos de modelo, system instructions e tools mostram os dele e salvam nele (`POST /v1/assistants/{id}`). A opção "Sem assistant" mostra o estado global.
- **Front — ajustes:**
  - o "Load into chat" da 013 sai;
  - o botão `</>` vai para o canto direito do cabeçalho do chat.
- Testes: MockMvc no backend e Vitest no front.

**Fora:**
- persistir threads (change 017);
- paginação do resumo de threads.

## Requisitos

| ID | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-P01 | Mensagem com assistant | `POST /chat {conversation_id, prompt, assistant_id}` responde com a configuração do assistant; a thread não ganha metadata; id desconhecido → 404, modelo não chamado e histórico intacto |
| RF-P02 | Configuração do assistant | Modelo, instructions, tools, `temperature` e `top_p` do assistant, lidos a cada chamada, sem o `PUT /system-prompt`/`PUT /model` global e sem o catálogo `/tools`; dois assistants podem responder na mesma thread; sem `assistant_id`, o comportamento atual |
| RF-P03 | Tool pelo assistant do turno | `/tools/result` usa o assistant do turno que pediu a tool; se ele foi apagado → 404 sem chamar o LLM |
| RF-P04 | Resumo das threads | `GET /threads/summaries` → `[{conversation_id, created_at, assistant_id, title, message_count, last_activity_at}]`, mais recente primeiro. `assistant_id` é o do último assistant que respondeu (por `/chat` ou por run). `title` é a primeira mensagem do usuário, cortada em 80 caracteres, ou null |
| RF-P05 | Menu de threads | Cabeçalho do chat: botão com o título da thread aberta; painel com busca (título e id), "nova thread", grupos pelo último assistant (selecionado primeiro, "Sem assistant" no fim), tempo relativo, histórico e apagar com confirmação. Abrir uma thread seleciona o assistant dela. Cada mensagem vai com o assistant selecionado |
| RF-P06 | Sidebar do assistant | Com um assistant selecionado, modelo, system instructions e tools da sidebar são os dele e salvam nele; "Sem assistant" usa o estado global. O "Load into chat" sai |
| RF-P07 | Debug no cabeçalho | O botão `</>` fica no canto direito do cabeçalho do chat |
| RF-P08 | Testes | MockMvc: RF-P01 a RF-P04 com o LLM falso. Vitest: cliente das rotas novas e agrupamento/busca das threads |
| RF-P09 | Documentação | README do monorepo (contrato síncrono), `frontend/README.md` e master spec §11 |

## Detalhes

**Configuração de uma execução no sync:**

```
POST /chat {conversation_id, prompt, assistant_id?}
  assistant_id ?
     sim → AssistantRepository.find(id) → RunConfig(instructions, model, specs(tools), CallOptions(temperature, top_p))
           (não existe → 404, nada gravado)
     não → RunConfig(ChatSettings.systemPrompt, ChatSettings.model, ToolService.dynamicSpecifications)
  respostas gravadas com assistant_id (RunContext)

POST /tools/result
  assistant = assistant_id da última mensagem com tool calls (o turno que pediu a tool)
  → mesma resolução acima (apagado → 404)
```

A tool do assistant segue sendo uma tool do cliente: o front recebe `tool_call` e devolve o resultado. As system tools continuam entrando sempre (o runner as acrescenta).

**Comparação com a OpenAI:**

| OpenAI (`/v1`) | Sync (`/chat`) |
| --- | --- |
| thread só guarda mensagens | igual |
| `POST /threads/{id}/runs {assistant_id}` | `POST /chat {..., assistant_id}` |
| `submit_tool_outputs` na run, que mantém o assistant | `/tools/result` usa o assistant do turno que pediu a tool |
| `assistant_id` em cada mensagem do assistente | igual (visível em `GET /v1/threads/{id}/messages`) |

**Front:** a seleção do assistant fica em `hooks/useAssistants.ts`, porque o menu de threads, a sidebar e o envio de mensagens dependem dela. O `AssistantPicker` é controlado (`selectedId`, `onSelect`).

## Critérios de aceite globais cobertos

- **CA-16:** mensagens com assistants diferentes respondem cada uma com o prompt e as tools do seu assistant, inclusive na mesma thread. O menu agrupa as threads pelo último assistant que respondeu, junto com as criadas pelo Node-RED.

## Arquivos afetados

- **backend:**
  - alterados: `ChatPromptRequest`, `ChatController`, `ThreadController` (resumo), `ChatService`, `ConversationStore` (resumo e assistant do turno), `RunContext` (doc), `AssistantTool` (conversão compartilhada), `RunWorker`;
  - novo: `AssistantThreadControllerTest`.
- **front:**
  - alterados: `App.tsx`, `Sidebar.tsx`, `ChatContainer.tsx`, `AssistantPicker.tsx`, `services/api.ts`, `services/mappers.ts`, `types.ts`, testes;
  - novos: `components/ThreadMenu.tsx` e `hooks/useAssistants.ts`.
- **specs:** `sync-api` (mensagem com assistant, tool pelo assistant do turno, resumo) e `web-frontend` (menu de threads, sidebar do assistant, debug; remove o carregamento global da 013).

## Riscos

- **R-15:** como o chat usa o assistant de cada mensagem, editar um assistant no front muda as respostas dos flows do Node-RED que usam o mesmo assistant. Mesma mitigação do R-14: basic auth, e quem edita sabe o que está mudando.
- **Resumo em memória:** `GET /threads/summaries` percorre todas as threads. Com o volume esperado de um playground, isso é aceitável; se crescer, entra paginação.
