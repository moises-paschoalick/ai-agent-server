## ADDED Requirements

### Requirement: Passos da run
`GET /v1/threads/{thread_id}/runs/{run_id}/steps` SHALL devolver uma lista (`object: "list"`) de passos `thread.run.step`, montados das mensagens que a run gravou na thread: um passo `tool_calls` por rodada em que o modelo pediu tools (cada tool com `id`, `type: "function"` e `function` com `name`, `arguments` e `output`) e um passo `message_creation` para a resposta. `order` aceita `asc` e `desc` (padrão `desc`). Run ou thread inexistente: 404.

#### Scenario: Run que chamou uma tool
- **WHEN** a run chamou `buscar_pedido` com `{"id":"A1"}`, recebeu o resultado e respondeu
- **THEN** com `order=asc` vêm um passo `tool_calls` com `buscar_pedido`, os argumentos e o resultado, e depois um passo `message_creation`

#### Scenario: Tool do cliente aguardando
- **WHEN** a run está em `requires_action` esperando o resultado de uma tool do cliente
- **THEN** o passo `tool_calls` vem com `status: "in_progress"` e a tool sem `output`

#### Scenario: Run inexistente
- **WHEN** o cliente pede os passos de uma run que não existe na thread
- **THEN** a resposta é 404

### Requirement: Detalhes do servidor nos passos
Além do formato da OpenAI, cada passo SHALL trazer `model`, `usage` (tokens) e `latency_ms` da chamada ao modelo que o produziu, quando a auditoria tem esse dado, e cada tool SHALL trazer `kind` (`flow`, `client`, `system`, `internal` ou `unknown`) e `duration_ms`. Uma tool que é um fluxo SHALL trazer `flow_execution` com `flow_id`, `id`, `status` e `duration_ms`. Um `output` com mais de 16 000 caracteres SHALL vir cortado, com `output_truncated: true`.

#### Scenario: Tool que é um fluxo
- **WHEN** a run chamou o fluxo publicado `buscar_pedido`
- **THEN** a tool vem com `kind: "flow"`, a duração e `flow_execution` com o id da execução, que `GET /flows/{flow_id}/executions/{id}` abre com os passos dos nós

#### Scenario: Resultado longo
- **WHEN** uma tool devolveu 50 000 caracteres
- **THEN** `output` vem com 16 000 caracteres e `output_truncated: true`
