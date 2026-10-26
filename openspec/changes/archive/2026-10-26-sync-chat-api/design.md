# Design

## Context

- O `ChatController` recebe `ChatRequestDTO(conversationId, prompt)`, um `@Data` em camelCase, e devolve `ChatResponseDTO(text)`. O `ChatService` fecha as pendentes, grava o `user`, chama `AgentRunner.run(...)` com `RunConfig(systemPrompt, null, dynamicSpecifications)` e transforma `ToolCallsOutcome` num aviso.
- O `AgentRunner` já suporta a retomada: basta gravar um `TOOL` e chamar `run` de novo, porque o histórico reproduz `[ai(tool_calls)] + [tool(result)]`. O `RunContext` tem `initialRounds`, mas hoje é sempre 0.
- O `RunOutcome` não informa qual modelo respondeu. O `LlmGateway` devolve `LlmResult(providerId, modelName, response)`, e `response.modelName()` traz o nome exato do provedor.
- O `ConversationStore.pendingToolCalls` devolve as pendentes da última mensagem com tool calls, na ordem do turno.
- O `ModelRouter.resolve` valida `provider:modelo` e lança `ValidationException` para provedor inativo.
- `PromptController`, `ThreadControllerTest`, `SyncErrorAdviceTest` e `ChatControllerTest` usam `conversationId` no corpo do `/chat`.

## Goals / Non-Goals

**Goals:**
- O ciclo completo de tool do cliente no síncrono, reaproveitando o motor sem mudar o loop.
- Respostas no formato do master, com tipos explícitos.
- Configuração global trocável em tempo de execução.

**Non-Goals:**
- Persistir prompt e modelo (decisão: só em memória).
- Lock por thread entre `/chat`, `/tools/result` e `/v1` (008).
- `tool_input` no `/threads/{id}/history`.

## Decisions

### D1. DTOs como records em snake_case

`ChatRequest(@JsonProperty("conversation_id") conversationId, prompt)` e `ToolResultRequest(conversation_id, tool_name, tool_output, tool_call_id)`. A resposta é uma interface `ChatReply` com dois records:

- `MessageReply(type="message", content, metadata(latency_ms, total_tokens, model))`;
- `ToolCallReply(type="tool_call", tool, tool_input, tool_call_id)`.

Saem os `ChatRequestDTO`/`ChatResponseDTO` em `@Data`.

`tool_input` é o `argumentsJson` desserializado como `JsonNode`. Se não for JSON válido, segue como string, para o cliente nunca perder o que o modelo mandou.

### D2. Modelo no `RunOutcome`

`MessageOutcome` e `IncompleteOutcome` ganham `model`, o nome devolvido pelo provedor na última chamada, com o nome resolvido como reserva. O `AgentRunner` guarda o modelo da última resposta. Só esses dois records mudam; os testes existentes usam acessores e continuam valendo.

### D3. Entrega uma a uma sem chamar o modelo

Depois de gravar um resultado (ou depois de um `ToolCallsOutcome`), o `ChatService` consulta `pendingToolCalls`:
- se ainda houver pendente, devolve `ToolCallReply` da primeira, na ordem do turno, sem chamar o motor;
- se não houver, chama `runner.run(...)` para retomar.

O `/chat` responde com a primeira pendente do `ToolCallsOutcome`.

### D4. Regras do `/tools/result`

Na ordem:

1. conversa existe (404);
2. `tool_output` não nulo (400);
3. existe pendente (senão 409);
4. com `tool_call_id`, ele precisa estar entre as pendentes (senão 409); sem `tool_call_id`, usa a primeira;
5. `tool_name` igual ao nome da escolhida (senão 400);
6. grava `StoredMessage.toolResult`.

`tool_name` é obrigatório (400 se ausente), como no contrato do master.

### D5. Rodadas desde a última mensagem do usuário

Para a retomada, `initialRounds` é o número de mensagens do assistente com tool calls depois da última mensagem `USER`. Conta rodadas de system tools e de tools do cliente, o que também protege contra um cliente que devolve resultados em loop. O valor é derivado do histórico, então não há estado extra.

### D6. `ChatSettings` em memória

Bean com `systemPrompt` e `model` em campos `volatile`, inicializados por `agent.chat.system-prompt` e `agent.llm.default`.

- `PUT /model` valida com `ModelRouter.resolve` antes de gravar, e vazio volta ao padrão.
- `PUT /system-prompt` aceita vazio e recusa nulo ou mais de 20.000 caracteres.
- O `ChatService` lê os dois a cada chamada.
- Os controllers ficam em `controller/` (`SystemController`, `ModelController` e `ToolResultController`), ao lado do `ChatController`.

### D7. Métrica de resposta

`latency_ms` mede a execução do motor no `/chat` ou `/tools/result`, tool calls de servidor incluídas. `total_tokens` é `usage.totalTokenCount()`, ou 0 sem uso.

## Risks / Trade-offs

- [Clientes atuais quebram (Postman e o front que usa `conversationId` e `text`)] → **BREAKING** na proposal; README e exemplos atualizados; erro 400 claro para o campo antigo.
- [Duas requisições simultâneas na mesma conversa (`/chat` e `/tools/result`) podem gravar fora de ordem] → Aceito até a 008 (lock por thread compartilhado com o `/v1`, Q-10).
- [Prompt e modelo somem no reinício] → Decisão explícita; o valor inicial vem do `.env`.
- [`tool_input` como string quando o modelo manda JSON inválido] → Raro e visível ao cliente, em vez de esconder o problema.

## Migration Plan

Trocar `conversationId` por `conversation_id` no corpo do `/chat` e passar a ler `type`, `content` e `tool_call`. Não há dados persistidos para migrar.
