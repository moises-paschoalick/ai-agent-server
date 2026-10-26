# Tasks

## 1. Base

- [x] 1.1 Adicionar `CallOptions options` ao `RunConfig` (mantendo o construtor atual) e usá-lo no `AgentRunner` (design D4); verificar com teste que temperatura e `top_p` chegam ao modelo e que os testes existentes do motor passam
- [x] 1.2 Criar `Run`, `RunStatus` (com `isActive`/`isTerminal`), `RunStore`, `ThreadLocks`, `ActiveRunException`, `ExecutorConfig` (virtual threads) e `@EnableScheduling`, e adicionar `agent.runs.expires-after=${AGENT_RUN_EXPIRES:600s}` (design D1, D2); verificar com testes unitários: transições de status, índice por thread em ordem de criação e flag de cancelamento

## 2. Execução

- [x] 2.1 Criar o `RunWorker` (design D3) e o `RunService.create` com a configuração efetiva (design D4), tornando público o parser de tools do `AssistantService`; verificar com testes: `queued` → `in_progress` → `completed` com `usage` e mensagem com `run_id`/`assistant_id`; `requires_action` com todas as pendentes e `arguments` string; `incomplete`; `failed` por exceção do modelo; exceção inesperada → `failed`; instruções adicionais e tools só do assistant chegando ao modelo
- [x] 2.2 Implementar `submit_tool_outputs` e cancelamento (design D6); verificar com testes: ciclo completo até `completed` com `usage` somado (10 + 20) e `null` durante `requires_action`; id errado e status errado → 400 sem mudar a run; `output` nulo → 400 e `""` aceito; cancelar em `requires_action` (pendente recebe `Tool call cancelled.`), em `in_progress` (passa por `cancelling` e descarta a resposta) e terminal → 400
- [x] 2.3 Implementar o `RunExpirationJob` (design D7); verificar com `Clock` mutável: run em `requires_action` além do prazo → `expired` com `Tool call expired.`, e `submit_tool_outputs` depois → 400

## 3. API /v1

- [x] 3.1 Criar o `RunsController` e o `RunView` (`POST /v1/threads/{id}/runs`, `POST /v1/threads/runs`, `GET` lista e unitária, `submit_tool_outputs`, `cancel`); verificar com MockMvc e Awaitility todos os cenários da spec `v1-runs`, incluindo `stream:true` → 400, assistant inexistente → 404, run inexistente → 404, listagem com `first_id` e `data[0].thread_id`, e o objeto completo com `null`s
- [x] 3.2 Aplicar a regra de uma run ativa (design D5) em criar run, mensagens do /v1, `/chat` e `/tools/result`; verificar com MockMvc: segunda run → 400, mensagem com run ativa → 400 e aceita depois do cancel, `/chat` e `/tools/result` com run ativa → 400 sem chamar o modelo
- [x] 3.3 Verificar a concorrência: 10 criações simultâneas de run na mesma thread aceitam exatamente uma; GETs concorrentes durante a execução nunca veem estado inválido; nenhuma run fica ativa depois de todas terminarem

## 4. Documentação

- [x] 4.1 Atualizar o README (seção /v1 com runs, polling, `submit_tool_outputs`, cancel, `AGENT_RUN_EXPIRES`, exemplo `curl` do ciclo C1 a C8, runs em memória) e o `.env.example`; verificar os exemplos contra o servidor
- [x] 4.2 Registrar Q-6 no master spec, atualizar a feature 008 (corrigindo o recuo acidental do título) e o `check-list.md` (CA-03, CA-04, CA-06, CA-07); verificar que os links do checklist resolvem

## 5. Verificação integrada

- [x] 5.1 Rodar `./gradlew test` offline e sem `.env` e `openspec validate v1-runs --strict`; ambos devem passar
- [x] 5.2 Smoke real com a OpenAI numa porta separada, seguindo o fluxo do cliente: assistant com `get_order_status` → thread → mensagem → run → polling até `requires_action` → `submit_tool_outputs` → polling até `completed` → `GET messages?limit=2` com a resposta; e um cancel

## Workflow follow-up

- Arquivar com `/opsx:archive`, criando `openspec/specs/v1-runs` e atualizando `v1-threads-messages` e `sync-api`.
- A feature 009 fecha com testes de contrato, E2E com Node-RED e container.
