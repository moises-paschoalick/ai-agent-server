# Design

## Context

- O sync e o `/v1` usam o mesmo `ConversationStore`. Cada thread tem `created_at` e `metadata`; cada `StoredMessage` tem `createdAt` e, quando veio de uma run, `assistantId`.
- `ChatService.execute` monta `RunConfig(settings.systemPrompt(), settings.model(), tools.dynamicSpecifications())`.
- `RunWorker` já converte `AssistantTool` em `ToolSpecification` (`specifications(...)`) e passa `CallOptions(temperature, top_p)`.
- No front, o `AssistantPicker` guarda a seleção sozinho. O `App` é dono do `config` global, das threads e da conversa aberta. A 013 deixou um `handleApplyAssistant` que copia o assistant para o estado global.

## Goals / Non-Goals

**Goals:**
- A configuração de uma chamada do sync sai do assistant da mensagem, lida a cada chamada, para que edições no assistant valham já na próxima mensagem.
- O front não faz nenhuma escrita global ao trocar de assistant.

**Non-Goals:**
- Mudar o `/v1`.
- Cache do resumo de threads.

## Decisions

1. **A thread não pertence a nenhum assistant; o assistant vai em cada `/chat` (revisado em 2026-10-27).** É o modelo da OpenAI: a thread só guarda a conversa e a run escolhe o assistant. No sync, a "run" é a chamada de `/chat`, então `assistant_id` entra no corpo. As respostas gravadas levam esse `assistantId` (via `RunContext`), como as das runs.
   - **Alternativa (a primeira versão):** `metadata.assistant_id` na thread. Rejeitada na revisão: foge do modelo da OpenAI e impede uma thread de conversar com outro assistant.

2. **`/tools/result` usa o assistant do turno que pediu a tool.** `ConversationStore.toolCallAssistant` devolve o `assistantId` da última mensagem com tool calls. É o equivalente a uma run que mantém o seu assistant até os `tool_outputs` chegarem, e evita que o cliente precise reenviar o id. Se o assistant foi apagado nesse meio tempo, a resposta é 404.

3. **Resolução da configuração num só lugar.** `ChatService.configFor(assistantId, mensagem404)` devolve o `RunConfig`: o do assistant, lido a cada chamada, ou o global (`ChatSettings`, `ToolService`). Ele roda dentro do lock, antes de `closePendingToolCalls`/`append`, para que o 404 não grave nada. A conversão `AssistantTool` → `ToolSpecification` fica em `AssistantTool.specifications`, usada também pelo `RunWorker`.

4. **`GET /threads/summaries`.**
   - O `ConversationStore` ganha um método que monta o resumo de cada thread de uma vez (com o mesmo cuidado de concorrência das leituras atuais).
   - `assistant_id` é o da última mensagem do assistente (por `/chat` ou por run).
   - A ordenação é por `last_activity_at` decrescente e, no empate, pelo id.
   - A rota é literal (`/summaries`). O `ThreadController` não tem `GET /{id}`, então não há conflito; o teste cobre isso.

5. **Front: seleção no `App`.**
   - O `App` passa a ter `selectedAssistantId` (com `localStorage` como hoje, a chave `selected_assistant_id`), a lista de assistants e o assistant completo selecionado (`GET /v1/assistants/{id}`).
   - O `AssistantPicker` vira controlado: recebe `assistants`, `selectedId`, `onSelect`, `onChanged` (recarregar). A opção `""` é "Sem assistant".
   - Cada `sendMessage` leva `assistantId` (o selecionado). "Nova thread" só limpa o chat; `POST /threads` acontece na primeira mensagem.
   - Trocar a seleção abre a thread mais recente que esse assistant respondeu, ou uma conversa vazia; abrir uma thread seleciona o último assistant dela.
   - A sidebar recebe `assistant` (detalhe ou null). Com assistant:
     - o seletor de modelo e o prompt mostram `model` e `instructions` dele;
     - salvar, ou trocar o modelo, faz `updateAssistant` com o campo;
     - a lista de tools vem de `assistant.tools`, e criar, editar e apagar enviam a lista inteira de tools;
     - os mapeadores existentes convertem entre o formato do modal de tool e `AssistantTool`.
   - Sem assistant, segue o código atual. O `handleApplyAssistant`, o `toChatTools` e o link "Load into chat" saem.

6. **Front: `ThreadMenu`.**
   - É um componente com o botão (título da thread) e um painel suspenso: busca, nova thread e grupos.
   - O agrupamento e a busca ficam numa função pura em `mappers.ts` (`groupThreads(summaries, assistants, selectedId, query)`), testada no Vitest.
   - Fecha com Esc e com clique fora.
   - Abrir uma thread de outro assistant chama `onSelect` do assistant dela; uma thread sem assistant seleciona "Sem assistant".
   - O tipo `Thread` passa a ter os campos do resumo. `getThreads` (ids) deixa de ser usado no front.

7. **Debug no cabeçalho.** O botão `</>` sai do cabeçalho da sidebar e vai para o lado direito do cabeçalho do `ChatContainer`, junto do indicador de carregando. O `ChatContainer` recebe `isDebugMode`/`onToggleDebug`.

## Risks / Trade-offs

- **[Assistant apagado]** → a mensagem com ele responde 404; a thread continua usável com outro assistant e aparece no menu agrupada pelo id antigo até alguém responder nela.
- **[O resumo percorre todas as threads e mensagens a cada chamada]** → aceitável no volume de playground; o front só chama ao carregar e depois de ações. Paginação fica para depois.
- **[Editar tools na sidebar envia a lista inteira de tools]** → duas abas editando o mesmo assistant perdem uma alteração (último vence). Mesmo comportamento do editor da 013.
- **[R-15: o chat segue o assistant, então editar no front muda os flows]** → basic auth (Q-12); o seletor mostra o id.

## Migration Plan

1. `assistants-web-view` (013) já está arquivada, então o requisito "Assistant selecionado carregado no chat" está na spec principal e pode ser removido aqui.
2. Nada a migrar: threads são só conversas; as existentes aparecem pelo último assistant que respondeu (ou em "Sem assistant").
3. Rollback: reverter o front faz o chat voltar a usar só o estado global. As threads com metadata continuam válidas no `/v1`.
