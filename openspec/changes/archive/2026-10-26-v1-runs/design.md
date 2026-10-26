# Design

## Context

- O motor (`AgentRunner.run(threadId, RunConfig, RunContext)`) já faz o que uma run precisa:
  - suporta retomada: grava o resultado da tool e chama de novo;
  - checa `cancelRequested` antes e depois da chamada ao modelo;
  - grava a resposta com `runId` e `assistantId` do contexto;
  - devolve `RunOutcome`.
  
  Hoje ele usa `CallOptions.defaults()`, então temperatura e `top_p` por execução não chegam ao modelo.
- O `ConversationStore` tem `pendingToolCalls`, `appendToolResult`, `closePendingToolCalls` e `toolRoundsSinceLastUserMessage`. A própria lista de mensagens serve de lock para cada escrita.
- O `AssistantService` já valida tools (`tools(JsonNode)`, privado), metadata e `model`. `MessageInput` (pacote `api.v1`) valida mensagens do /v1.
- O `ChatService` (`/chat`, `/tools/result`) roda o motor de forma síncrona, sem lock por thread.
- O Awaitility está no classpath de teste. O `Clock` é um bean.

## Goals / Non-Goals

**Goals:**
- O ciclo C1 a C8 do master funciona contra o servidor, com polling.
- Nenhuma run fica presa em estado ativo por exceção; nenhuma transição inválida acontece sob concorrência (R-1).
- `/v1` e síncrono nunca executam ao mesmo tempo na mesma thread.

**Non-Goals:**
- Persistir runs, streaming, run steps, fila externa ou múltiplas instâncias.
- Aplicar `tool_choice` ao modelo (aceito e devolvido).

## Decisions

### D1. Pacote `runs`

- `Run`: record imutável com cópias `with...`.
- `RunStatus`: enum com `isActive()` e `isTerminal()`.
- `RunStore`: `ConcurrentHashMap` por id, com índice por thread na ordem de criação.
- `ThreadLocks`: `ConcurrentHashMap<String, ReentrantLock>`.
- `RunService`: criar, consultar, listar, submit, cancel e `guardNoActiveRun`.
- `RunWorker`: uma etapa de execução.
- `RunExpirationJob`: varredura periódica com `@Scheduled`.
- `api.v1.RunsController` e `RunView` (DTO snake_case).
- `config.ExecutorConfig` (bean `runExecutor` com `Executors.newVirtualThreadPerTaskExecutor()`) e `@EnableScheduling`.

### D2. Estado e lock

Toda transição acontece com `ThreadLocks.lock(threadId)`, relendo a run do store e validando o estado de origem, o que impede transição inválida. O `cancelRequested` de cada run é um `AtomicBoolean` guardado no `RunStore`, lido pelo `RunContext` sem lock. Leituras (`GET`) devolvem o snapshot imutável do store, então nunca há estado intermediário (RNF-06).

### D3. Worker sem lock durante o modelo

O `RunWorker.run(runId)` faz:

1. Sob o lock: relê a run. Se não estiver `queued`, sai. Senão, passa para `in_progress` e preenche `started_at` (só na primeira vez).
2. Sem o lock: monta `RunConfig` e `RunContext(runId, assistantId, cancelFlag, rounds desde a última mensagem do usuário)` e chama o `AgentRunner`.
3. Sob o lock: aplica o resultado, somando o `usage` ao acumulado:
   - se o cancelamento foi pedido, ou o resultado é `CancelledOutcome` → `cancelled`;
   - `MessageOutcome` → `completed`;
   - `ToolCallsOutcome` → `requires_action`, com `required_action` montado a partir de **todas** as pendentes do turno (`ConversationStore.pendingToolCalls`) e `expires_at = now + expires-after`;
   - `IncompleteOutcome` → `incomplete`;
   - `FailedOutcome` → `failed`, com `last_error {code, message}`.
4. Qualquer exceção leva a `failed` com `server_error` num `finally`, e a run nunca fica em `in_progress`.

O log INFO de cada transição leva `run_id`, `thread_id`, modelo, status, latência e tokens, nunca conteúdo (RNF-13).

### D4. Configuração efetiva e opções no motor

`RunConfig` ganha `CallOptions options`. O construtor antigo continua, com `defaults()`, e o `AgentRunner` passa `config.options()` ao gateway. A run guarda na criação:

- `model` (`run.model ?? assistant.model`, validado pelo `ModelRouter`);
- `instructions` efetivas (com `additional_instructions`);
- `tools` (da run, validadas por `AssistantService.parseTools`, que fica público; ou as do assistant);
- `temperature` e `top_p`.

As `AssistantTool` viram `ToolSpecification` via `ToolDefinition` + `SchemaConverter`. Mudanças no assistant depois da criação não afetam a run, como na OpenAI.

### D5. Uma run ativa por thread

`RunService.guardNoActiveRun(threadId)` lança `ActiveRunException`, uma nova `ApiException` 400 `invalid_request_error`/`invalid_request`, com a mensagem pedida pela spec. Ela é chamada sob o lock em:

- criar run;
- `POST /v1/threads/{id}/messages`;
- `ChatService.chat` e `ChatService.toolResult`.

O síncrono segura o lock da thread durante toda a chamada. Ele já é síncrono, e assim um `POST /runs` concorrente na mesma thread espera em vez de intercalar.

### D6. `submit_tool_outputs` e cancelamento

Ambos sob o lock.

**Submit:**
- valida status, saídas não nulas e o conjunto exato de ids (sem duplicatas);
- grava `appendToolResult` de cada saída;
- limpa `required_action` e volta para `queued`;
- agenda o worker.

**Cancel:**
- `queued` ou `requires_action` → `cancelled` direto, com `closePendingToolCalls("Tool call cancelled.")`;
- `in_progress` → `cancelling` e liga o flag; o worker conclui;
- terminal → 400.

Uma run `queued` cujo worker já foi agendado também vai direto para `cancelled`, e o worker vê o status e sai (D3, passo 1).

### D7. Expiração

O `RunExpirationJob.expire()` roda com `@Scheduled(fixedDelayString = "${agent.runs.expiration-check:30s}")`. Para cada run em `requires_action` com `now(clock) > expires_at`, sob o lock da thread, passa para `expired` e grava `closePendingToolCalls("Tool call expired.")`. O método é público para os testes chamarem com um `Clock` avançado.

`expires_at` é definido ao entrar em `requires_action`. Antes disso, é `created_at + expires-after`, como referência.

### D8. Testes assíncronos

Os testes de API usam o worker real em virtual threads, com o Awaitility esperando o status no `GET` da run (timeout de 5 s). Os testes de concorrência disparam criações simultâneas na mesma thread e conferem que exatamente uma é aceita. O teste de expiração usa um `Clock` mutável de teste, trocado via `@TestConfiguration` `@Primary`.

## Risks / Trade-offs

- [Corrida entre o cancelamento e uma resposta já gravada pelo motor (`MessageOutcome` antes do flag)] → A run vai para `cancelled` mesmo assim; a mensagem do assistente pode ficar no histórico. Janela mínima, aceita e documentada.
- [Lock segurado pelo síncrono durante a chamada ao modelo] → Só afeta a mesma thread; outras threads seguem livres.
- [Runs somem no reinício (R-5)] → Fora do escopo, documentado no README; o cliente recebe 404.
- [Worker morre com a JVM no meio de uma run] → Mesmo caso de R-5.
- [`tool_choice` sem efeito] → Documentado; os clientes Node-RED do contrato usam `auto`.

## Migration Plan

Nada a migrar. Nova propriedade `AGENT_RUN_EXPIRES` (padrão `600s`). Rollback: reverter os commits.
