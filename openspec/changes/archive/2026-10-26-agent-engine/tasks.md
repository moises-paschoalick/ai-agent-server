# Tasks

## 1. Histórico

- [x] 1.1 Criar `memory/StoredMessage` e `memory/ToolCall` com as fábricas e o `visible()` derivado (design D2); verificar com teste unitário a visibilidade de cada tipo de mensagem e o id `msg_` + 24
- [x] 1.2 Criar o `ConversationStore` (design D3) com `pendingToolCalls` e `closePendingToolCalls`; verificar com teste unitário: conversa inexistente → `NotFoundException`, cópia defensiva em `messages`, pendentes só da última mensagem com tool calls e fechamento com `Tool call not executed.`
- [x] 1.3 Migrar `ThreadController` e `ChatService` para o `ConversationStore`, devolver o histórico visível como `{role, content}` (design D8) e remover `MemoryService` e `entity/Message`; verificar que o `ThreadControllerTest` continua passando sem alteração

## 2. Base do motor

- [x] 2.1 Adicionar tools ao `LlmGateway` (design D4) mantendo a assinatura antiga; verificar com teste que as tools chegam no `ChatRequest` e que `oneToolAtATime` é ligado só quando há tools
- [x] 2.2 Criar `RunConfig`, `RunContext`, `RunOutcome` (sealed), `MessageMapper` e `LlmFailures` (design D1, D6); verificar com testes unitários o mapeamento de cada `StoredMessage` para o LangChain4j (incluindo tool calls com argumentos exatos e `SystemMessage` só com instruções) e a classificação das três exceções sem vazar a mensagem original
- [x] 2.3 Dar fila de respostas ao `StubChatModel` (design D9); verificar que respostas roteirizadas saem na ordem e que todas as requisições ficam registradas

## 3. Loop

- [x] 3.1 Implementar o `AgentRunner` (design D5) com `agent.engine.max-tool-rounds`; verificar com testes de contexto usando o stub todos os cenários da spec `agent-engine`: histórico e tools enviados, sem instruções, texto direto, system tool e segunda chamada, erro em system tool, tool desconhecida, uma tool dinâmica, turno misto, duas tools no mesmo turno, id gerado `call_`, limite de rodadas com o modelo chamado 3 vezes, soma de tokens, falhas tipadas e mensagem sem chave
- [x] 3.2 Verificar o cancelamento: `cancelRequested` antes da chamada não chama o modelo e, depois dela, descarta a resposta sem gravar; ambos terminam com `CancelledOutcome`

## 4. /chat

- [x] 4.1 Reescrever o `ChatService` (design D7) com `agent.chat.system-prompt` e `ToolService.dynamicSpecifications()`; verificar com MockMvc os cenários da spec `sync-api`: resposta do modelo, system tool usada, tool dinâmica com aviso citando o nome, limite de rodadas, timeout → 504, histórico com só duas mensagens após uma system tool, e pendente fechada na mensagem seguinte

## 5. Documentação

- [x] 5.1 Atualizar o README (o `/chat` responde com o modelo, tool do cliente ainda não suportada, `AGENT_MAX_TOOL_ROUNDS` e `AGENT_CHAT_SYSTEM_PROMPT`) e o `.env.example`; verificar que os nomes batem com o `application.properties`
- [x] 5.2 Marcar D-8 como confirmada no master spec, atualizar a feature 004 e o `check-list.md` (o `/chat` parcial puxado da 005); verificar que os links do checklist resolvem

## 6. Verificação integrada

- [x] 6.1 Rodar `./gradlew test` offline e sem `.env` e `openspec validate agent-engine --strict`; ambos devem passar
- [x] 6.2 Smoke real com a OpenAI numa porta separada: `/chat` simples, "que horas são?" (usa `get_current_datetime`), "qual o status do pedido A-1001?" (aviso de tool do cliente) e a mensagem seguinte na mesma conversa funcionando

## Workflow follow-up

- Arquivar com `/opsx:archive`, criando `openspec/specs/agent-engine` e atualizando `sync-api`.
- A feature 005 substitui o aviso de tool do cliente pelo `tool_call` e pelo `/tools/result`.
