# Design

## Context

- O `ChatService` grava `user` + `"processing: <prompt>"` no `MemoryService`, que guarda `entity/Message(role, content)` numa `ConcurrentHashMap<String, List<Message>>` com `ArrayList` sem sincronização. `ThreadController` e `ThreadControllerTest` dependem desse formato `{role, content}` no histórico.
- O `LlmGateway.chat(model, messages, options)` já resolve o provedor e traduz `CallOptions` (inclui `oneToolAtATime`), mas não recebe tools.
- O `ToolService.specifications()` devolve as tools dinâmicas e as system tools juntas; o `SystemToolExecutor` executa `get_current_datetime`.
- Na 1.21: `ChatRequest.Builder.toolSpecifications(List)`, `AiMessage.toolExecutionRequests()`, `AiMessage.from(String, List<ToolExecutionRequest>)`, `ToolExecutionResultMessage.from(id, name, text)` e `TokenUsage.sum(a, b)`.
- O `PromptController` já traduz `RateLimitException` e `TimeoutException`; o motor precisa da mesma classificação.
- Testes usam o provedor `stub`, servido por um único `StubChatModel` que só devolve uma resposta fixa.

## Goals / Non-Goals

**Goals:**
- Um motor reaproveitável pelo `/chat` agora e pelo `/tools/result` (005) e pelas runs (008) depois, sem conhecer HTTP.
- Histórico que permita retomar a conversa depois de uma tool do cliente, com os argumentos exatos.
- Motor testado de ponta a ponta sem rede, com respostas roteirizadas.

**Non-Goals:**
- Cancelamento real e locks por thread (008). O `RunContext` já carrega o `cancelRequested`, mas nada o aciona ainda.
- `tool_call` e `/tools/result` no `/chat` (005).
- Persistir conversas em disco.

## Decisions

### D1. Pacotes `memory` e `engine`

- `memory`: `StoredMessage`, `ToolCall` e `ConversationStore`.
- `engine`: `AgentRunner`, `RunConfig`, `RunContext`, `RunOutcome` (sealed: `MessageOutcome`, `ToolCallsOutcome`, `IncompleteOutcome`, `FailedOutcome`, `CancelledOutcome`), `MessageMapper` e `LlmFailures`.
- `MemoryService` e `entity/Message` são removidos.

### D2. `StoredMessage` (master §8.1)

Record com `id` (`msg_` + 24), `threadId`, `role` (`USER`, `ASSISTANT`, `TOOL`), `content`, `toolCalls` (`List<ToolCall(id, name, argumentsJson)>`), `toolCallId`, `toolName`, `turnId`, `runId`, `assistantId` e `createdAt` (epoch s). `visible()` é derivado: `USER`, ou `ASSISTANT` sem tool calls e com texto. Fábricas estáticas (`user`, `assistantText`, `assistantToolCalls`, `toolResult`) evitam construtores longos. `metadata` fica para o /v1.

### D3. `ConversationStore`

`ConcurrentHashMap<String, Conversation>`, em que cada `Conversation` guarda uma lista e serializa leitura e escrita com `synchronized`. A API tem `create()`, `exists`, `ids()`, `delete`, `messages(id)` (cópia), `append(id, msg)`, `pendingToolCalls(id)` e `closePendingToolCalls(id, text)`. Conversa inexistente gera `NotFoundException`, preservando o comportamento da spec `sync-api`.

Tool call pendente é a que aparece na **última** mensagem do assistente com tool calls e ainda não tem `TOOL` com o mesmo `toolCallId` depois dela.

### D4. Gateway com tools

`LlmGateway.chat(model, messages, tools, options)` passa `toolSpecifications(tools)` no `ChatRequest` e liga `oneToolAtATime` quando a lista não é vazia. A assinatura antiga delega com lista vazia, então o `PromptController` não muda.

### D5. Loop do `AgentRunner`

`run(threadId, RunConfig(instructions, model, tools), RunContext(runId, assistantId, cancelRequested, initialRounds))`:

1. Tools enviadas são `config.tools` mais `SystemToolExecutor.definitions()` convertidas. Nomes dinâmicos vêm de `config.tools`.
2. Em cada passo, checa o cancelamento, mapeia o histórico (`SystemMessage` só com instruções), chama o gateway, soma `TokenUsage` e checa o cancelamento de novo, descartando a resposta se for o caso.
3. Resposta só com texto: grava `assistantText` e devolve `MessageOutcome(text, usage)`.
4. Resposta com tool calls:
   - grava um `assistantToolCalls` com `turnId` novo; o id ausente vira `Ids.newId("call_")`;
   - executa as system tools (exceção vira `Error: <mensagem>`) e grava `toolResult`;
   - responde `Unknown tool '<nome>'.` para nome desconhecido.
5. Se houver alguma tool dinâmica, devolve `ToolCallsOutcome(pendentes, usage)`. Senão, `rounds++`; se `rounds > maxToolRounds`, grava o aviso `Stopped: the tool round limit (<n>) was reached.` e devolve `IncompleteOutcome("max_tool_rounds", usage)`. Caso contrário, volta ao passo 2.
6. `ApiException` (por exemplo, provedor inativo → 400) propaga sem virar falha. Qualquer outra exceção do modelo vira `FailedOutcome(code, message)` via `LlmFailures.classify`, com mensagem fixa por código (D6).

### D6. `LlmFailures`

Classifica `RateLimitException` como `rate_limit_exceeded`, `TimeoutException` como `timeout` e o resto como `server_error`, com mensagens fixas. O log registra só a classe da exceção. Também converte um código em `ApiException` (`LlmRateLimitException`, `LlmTimeoutException`, `LlmUpstreamException`) para o `/chat` usar.

### D7. `/chat`

O `ChatService` executa estes passos:

1. confirma que a conversa existe (404);
2. fecha as pendentes com `Tool call not executed.`;
3. grava o `user`;
4. chama o runner com `RunConfig(systemPrompt, null, toolService.dynamicSpecifications())`.

O resultado vira resposta assim:
- `MessageOutcome` → `{"text"}`;
- `ToolCallsOutcome` → `{"text":"The model asked for the client tool '<nomes>', which /chat does not support yet."}`;
- `IncompleteOutcome` → o aviso;
- `FailedOutcome` → a `ApiException` correspondente.

`agent.chat.system-prompt` vazio, que é o padrão, não manda instrução. O `ToolService` ganha `dynamicSpecifications()`.

### D8. Histórico visível

`ThreadController` passa a usar o `ConversationStore` e devolve `List<HistoryItem(role, content)>` só com `visible()`, com `role` em minúsculas. O JSON fica igual ao de hoje para user e assistant.

### D9. LLM roteirizado nos testes

O `StubChatModel` ganha uma fila (`enqueue(ChatResponse)`, `enqueueText`, `enqueueToolCalls`, `enqueueFailure`) e guarda **todas** as requisições. Fila vazia devolve a resposta padrão. Os testes do motor sobem o contexto com o provedor `stub` e usam o `AgentRunner` real.

## Risks / Trade-offs

- [Duas mensagens simultâneas na mesma conversa podem intercalar o histórico] → Aceito até a 008 (lock por thread, D-9). Cada escrita no `ConversationStore` é atômica, então o histórico nunca fica corrompido, só fora de ordem.
- [O catálogo inteiro vai em toda chamada do `/chat`] → Custo de tokens proporcional ao catálogo; aceitável com o seed atual. Assistants (007) terão tools próprias.
- [O provedor pode recusar o histórico se uma tool call ficar sem resultado] → `closePendingToolCalls` antes de cada mensagem nova do usuário.
- [Tool dinâmica no `/chat` ainda não tem retorno] → Resposta temporária explícita; a 005 troca pelo `tool_call`.

## Migration Plan

Conversas vivem só em memória, então não há migração. O `/chat` muda de comportamento (resposta real e novos erros); quem testava com o eco precisa de uma chave de LLM válida.
