# 008 — /v1: runs

**Fase:** 6 · **Depende de:** 004, 007 · **Change OpenSpec sugerida:** `v1-runs`
**Fonte:** `docs/prds/agentcore-master-spec.md` §8.3 (Run), §12.6, §13, D-9, D-10, RNF-05, RNF-06, RNF-11, R-1, R-4
**Status:** concluída (change `archive/2026-10-26-v1-runs`) · Q-6: `expires-after` = 600 s · com run ativa, `/chat` e `/tools/result` também respondem 400

## Objetivo

Executar assistants de forma assíncrona com polling: criar run, expor `requires_action` para o cliente executar dynamic tools, receber `submit_tool_outputs`, cancelar e expirar. É a parte mais trabalhosa e o maior risco do projeto (R-1).

## Escopo

**Dentro:** `Run`, `RunStatus`, `RequiredAction`, `LastError`, `RunService`, `RunWorker`, `RunExpirationJob`, `ThreadLocks`, `RunsConfiguration` (executor e `@EnableScheduling`), `Clock` como bean, `RunsController`.

**Fora:** streaming, run steps.

## Requisitos

| ID | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-V04 | Runs e máquina de estados | Estados e transições abaixo; transições inválidas rejeitadas |
| RF-V05 | `submit_tool_outputs` | Só em `requires_action`; ids iguais aos pendentes; run volta a `queued` e o worker é reagendado |
| RF-V06 | Cancelamento e expiração | Cancel conforme regras abaixo; `requires_action` além de `agent.runs.expires-after` (600 s) → `expired` |
| RF-V07 | Thread + run | `POST /v1/threads/runs` cria thread e run |
| RNF-05/06 | Concorrência | Uma run ativa por thread; transições atômicas sob `ThreadLocks`; nenhuma run presa após exceção |
| RNF-11 | Desempenho | `POST /runs` responde em < 50 ms |

## Detalhes

**Criar run:** `POST /v1/threads/{id}/runs` com `assistant_id` obrigatório e `model?`, `instructions?`, `additional_instructions?`, `additional_messages?`, `tools?`, `tool_choice?`, `parallel_tool_calls?`, `temperature?`, `top_p?`, `metadata?`, `stream?`.

- `stream:true` → 400 `Streaming is not supported.`
- outra run ativa → 400 `Thread thread_x already has an active run run_y.`
- instructions = `(instructions ?? assistant.instructions) + "\n\n" + additional_instructions`
- `additional_messages` gravadas antes; responde 200 com `queued`.

**Máquina de estados:**

```
               create / submit_tool_outputs
                         |
                         v
          +---------> queued --worker--> in_progress --+--> completed
          |                                  |         +--> failed     (last_error)
          |                                  |         +--> incomplete (max_tool_rounds)
          |                                  v
          +---- submit_tool_outputs --- requires_action --(expires-after)--> expired

          qualquer ativo --cancel--> cancelling --(worker parou)--> cancelled
```

Tabela completa de transições no master §13.

**Submit:** status ≠ `requires_action` → 400 `Runs in status "<status>" do not accept tool outputs.`; ids ≠ pendentes → 400 `Expected tool outputs for call ids [..], got [..].`; `output` null → 400, `""` válido.

**Cancel:** `queued` sem início ou `requires_action` → `cancelled` direto; `in_progress` → `cancelling` e `cancelled` quando o worker voltar; terminal → 400 `Cannot cancel run with status '<status>'.`; pendentes recebem `TOOL` `"Tool call cancelled."`.

**`required_action`:** `arguments` sempre string JSON; com N calls no turno, os N aparecem e os N são exigidos.

**Worker:** virtual threads; lock **não** segurado durante o LLM; relê o status ao iniciar e sai se não estiver `queued`; exceção → `failed`. Erro do LLM → `failed` com `last_error`, GETs continuam 200. Modelo indisponível → `failed` com `invalid_model`.

**Mensagem com run ativa:** 400 `Can't add messages to thread_x while a run run_y is active.`

**Observabilidade (RNF-13):** log por run com `run_id`, `thread_id`, provedor, modelo, status, latência e tokens.

## Arquivos afetados

- novos: `runs/*`, `configuration/RunsConfiguration.java`, `errors/ActiveRunException.java`, `api/v1/RunsController.java`, `api/v1/RunRequests.java`, `api/v1/dto/RunView.java`
- alterados: `engine/RunConfig` (`CallOptions`), `assistants/AssistantService` (`parseTools` público), `api/v1/MessagesController` e `services/ChatService` (regra de run ativa)

## Testes

T-01 caminho feliz · T-02 encadeamento com system tool · T-03 run ativa/cancel/retry · T-04 submit com id errado · T-06 `expired` com `Clock` · T-07 `failed` por exceção · T-08 dois calls no turno · T-09 `incomplete` · T-12 `stream:true` → 400 · teste de concorrência (duas runs simultâneas na mesma thread) · fixtures de run em cada status.

## Riscos

- R-1: concorrência; cobrir com testes paralelos e `FakeChatModel`.
- R-4: cancel não interrompe a chamada HTTP; latência de cancel ≤ timeout.
