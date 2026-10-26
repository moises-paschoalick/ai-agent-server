# 004 — Motor do agente

**Fase:** 4 · **Depende de:** 002, 003 · **Change OpenSpec sugerida:** `agent-engine`
**Fonte:** `docs/prds/agentcore-master-spec.md` §3 (D-7, D-8), §8, §9, PRD 001
**Status:** concluída (change `archive/2026-10-26-agent-engine`) · D-8 confirmada · `/chat` já usa o motor (só texto; o `tool_call` fica na 005)

## Objetivo

Implementar o `AgentRunner`: o loop que chama o LLM, executa system tools no servidor e para quando precisa que o cliente execute uma dynamic tool. É a peça usada tanto pelo contrato síncrono (feature 005) quanto pelas runs /v1 (feature 008).

## Escopo

**Dentro:** `StoredMessage`, `ConversationStore`, `MessageMapper`, `AgentRunner`, `RunConfig`, `RunContext`, `RunOutcome`, `FakeChatModel`.

**Fora:** endpoints (features 005 e 008), máquina de estados de run (feature 008), locks por thread (feature 008).

## Requisitos

| ID | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-M01 | Chamada real ao LLM | `ChatModel.chat(ChatRequest)` com `toolSpecifications` e parâmetros do adaptador (feature 002) |
| RF-M02 | Memória com modelo próprio | `StoredMessage` guarda user, assistant com tool calls e resultados; `MessageMapper` reproduz o histórico; `ConversationStore` substitui o `MemoryService` |
| RF-M03 | Loop | System tool executa e repete; dynamic tool → `ToolCallsOutcome`; texto → `MessageOutcome` |
| RF-M04 | Limite de rodadas | `rounds > agent.engine.max-tool-rounds` (padrão 10) → aviso gravado + `IncompleteOutcome("max_tool_rounds")` |
| RF-M05 | Uso de tokens | `tokenUsage()` acumulado no outcome |
| RF-M06 | Várias tools no mesmo turno | Um `StoredMessage` ASSISTANT com todos os calls (mesmo `turnId`); LLM só é reinvocado quando todos têm resultado |
| RF-M07 | Erros do LLM | `RateLimitException` → `FailedOutcome(rate_limit_exceeded)`; `TimeoutException` → `FailedOutcome(server_error, "timeout")`; demais → `FailedOutcome(server_error)`; mensagem nunca contém chave |
| RF-Q01 | LLM falso | `StubChatModel` com fila roteirizada (texto, tool calls, exceção), registra os `ChatRequest`; servido pelo provedor `stub` dos testes |

## Detalhes

**Assinatura:** `RunOutcome run(String threadId, RunConfig config, RunContext ctx)`; `RunOutcome` sealed = `MessageOutcome | ToolCallsOutcome | IncompleteOutcome | FailedOutcome | CancelledOutcome`.

**Algoritmo:** master §9.2. Pontos de atenção:

- cancel checado antes **e depois** da chamada ao LLM (resposta descartada);
- tool call sem id (Gemini) recebe `call_` gerado;
- `rounds` continua na retomada e só zera numa nova mensagem do usuário;
- sem `instructions`, a `SystemMessage` é omitida;
- `argumentsJson` guardado exatamente como o LLM devolveu.

**StoredMessage e MessageMapper:** master §8.1 e §8.2.

## Arquivos afetados

- substitui `services/MemoryService.java`, `entity/Message.java`
- novos: `memory/*`, `engine/AgentRunner.java`, `engine/RunConfig.java`, `engine/RunContext.java`, `engine/RunOutcome.java`, `engine/MessageMapper.java`
- teste: `FakeChatModel`

## Testes

- Unitários do runner com `FakeChatModel`: texto direto; system tool + texto; dynamic tool; dois calls no mesmo turno; `max-tool-rounds`; exceções → `FailedOutcome`; cancel antes e depois da chamada.
- T-17: tool call sem id recebe `call_`.
- `MessageMapper` ida e volta.
