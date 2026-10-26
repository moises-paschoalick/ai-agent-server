# Proposal

## Why

Sem runs, o `/v1` só guarda assistants e mensagens: nada executa o modelo. O contrato que clientes como o Node-RED usam (C3 a C8 do master) é criar uma run, consultar o status por polling, executar a tool pedida em `requires_action`, devolver o resultado com `submit_tool_outputs` e ler a resposta. Com isso fica completo o objetivo do projeto: trocar só base URL, chave e `assistant_id`. Ver `docs/features/008-v1-runs.md` e o master spec, §12.6 e §13. Decisões desta change: Q-6, run em `requires_action` expira em 10 minutos (configurável); com run ativa, o `/chat` e o `/tools/result` também respondem 400.

## What Changes

- `POST /v1/threads/{id}/runs` cria uma run em `queued` e responde na hora; um worker em virtual thread executa o motor do agente com as tools, instruções, modelo e parâmetros do assistant (ou os da run).
- `POST /v1/threads/runs` cria thread e run numa chamada.
- `GET /v1/threads/{id}/runs` (paginado) e `GET /v1/threads/{id}/runs/{run_id}` com o objeto `thread.run` da OpenAI (status, `required_action`, `last_error`, `usage`, datas etc.).
- Máquina de estados: `queued` → `in_progress` → `completed` | `requires_action` | `incomplete` | `failed`; `cancelling` → `cancelled`; `requires_action` → `expired`. Transições inválidas recusadas.
- `POST .../submit_tool_outputs` (só em `requires_action`, com exatamente os ids pendentes) grava os resultados e volta a run para `queued`.
- `POST .../cancel` cancela direto runs paradas ou marca `cancelling` quando o worker está rodando.
- Expiração automática de runs em `requires_action` após `agent.runs.expires-after` (padrão `600s`).
- Uma run ativa por thread: criar outra, enviar mensagem pelo `/v1`, `/chat` ou `/tools/result` na mesma thread → 400. Tudo serializado por um lock por thread compartilhado entre `/v1` e o síncrono.
- Respostas da run aparecem em `GET /v1/threads/{id}/messages` com `assistant_id` e `run_id`.

Fora desta change: streaming (`stream:true` → 400), run steps, persistência de runs (somem no reinício), `tool_choice` aplicado ao modelo (aceito e devolvido, sem efeito).

## Capabilities

### New Capabilities

- `v1-runs`: criação e execução de runs, objeto `thread.run`, máquina de estados, `submit_tool_outputs`, cancelamento, expiração e a regra de uma run ativa por thread.

### Modified Capabilities

- `v1-threads-messages`: criar mensagem com run ativa passa a responder 400.
- `sync-api`: `/chat` e `/tools/result` com run ativa na thread passam a responder 400.

## Impact

- Código: novo pacote `runs` (run, store, locks, serviço, worker, job de expiração), `RunsController`, `ExecutorConfig` e `@EnableScheduling`. O motor recebe temperatura e `top_p` por execução. `ChatService` e `MessagesController` passam pelo lock e pela checagem de run ativa.
- Configuração: `agent.runs.expires-after` (`AGENT_RUN_EXPIRES`, padrão `600s`).
- Dependências: nenhuma nova. Testes usam o Awaitility, que já está no classpath de teste.
