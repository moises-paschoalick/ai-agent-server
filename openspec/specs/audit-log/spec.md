# audit-log Specification

## Purpose

Define a trilha de auditoria do servidor: quais eventos são registrados, o que cada evento guarda e nunca guarda, como consultá-los e por quanto tempo ficam.

## Requirements

### Requirement: Eventos de execução
O sistema SHALL registrar um evento de auditoria para cada:
- chamada ao modelo (`llm_call`): modelo, latência, tokens e resultado;
- tool pedida pelo modelo (`tool_call`): nome e tipo (`system` ou `client`);
- mudança de status de run (`run_status`).

Cada evento guarda data, tipo, thread, run, assistant e um hash da chave de API.

#### Scenario: Chamada ao modelo
- **WHEN** uma mensagem pelo `/chat` recebe resposta em texto do modelo
- **THEN** existe um evento `llm_call` com a thread, o modelo, `latency_ms` e os tokens dessa chamada

#### Scenario: System tool no meio
- **WHEN** o modelo pede `calculate` e depois responde em texto
- **THEN** existem dois eventos `llm_call` e um `tool_call` com `tool_name` `calculate` e tipo `system`

### Requirement: Eventos de alteração
O sistema SHALL registrar um evento, com a data, o id afetado e o hash da chave, para:
- criação, edição e remoção de assistant (`assistant_created`, `assistant_updated`, `assistant_deleted`);
- criação, edição e remoção de tool (`tool_created`, `tool_updated`, `tool_deleted`);
- remoção de thread (`thread_deleted`).

#### Scenario: Assistant editado
- **WHEN** o cliente altera um assistant por `POST /v1/assistants/{id}`
- **THEN** existe um evento `assistant_updated` com o id do assistant

### Requirement: Dados que a auditoria não guarda
Os eventos de auditoria SHALL NOT conter:
- o texto das mensagens, os argumentos e os resultados das tools, as instructions dos assistants;
- a chave de API (só um hash de 12 caracteres hexadecimais, que não permite recuperá-la);
- as chaves dos provedores.

#### Scenario: Conteúdo fora da auditoria
- **WHEN** o usuário envia "meu CPF é 123" e o modelo responde
- **THEN** nenhum evento de auditoria contém "123" nem a chave Bearer usada

### Requirement: Consulta da auditoria
O sistema SHALL responder a `GET /audit/events`, com a mesma autenticação do contrato síncrono, com os eventos do mais novo para o mais antigo.
- **Filtros opcionais:** `thread_id`, `run_id`, `assistant_id`, `type` e `since` (ISO-8601).
- **`limit`:** padrão 50, máximo 500; fora disso, 400.

Com `AGENT_STORE=memory`, os últimos 1.000 eventos ficam disponíveis em memória.

#### Scenario: Eventos de uma thread
- **WHEN** o cliente envia `GET /audit/events?thread_id=thread_abc&type=llm_call`
- **THEN** a resposta é 200 com os eventos `llm_call` dessa thread, mais novo primeiro

#### Scenario: Limite inválido
- **WHEN** o cliente envia `GET /audit/events?limit=1000`
- **THEN** a resposta é 400 com `code` `invalid_request`

### Requirement: Retenção e remoções
Os eventos SHALL sobreviver à remoção da thread, do assistant ou da tool a que se referem, e SHALL ser apagados quando ficarem mais velhos que `AGENT_AUDIT_RETENTION` (padrão 90 dias), numa limpeza diária. Uma falha ao gravar um evento SHALL NOT fazer a chamada do cliente falhar.

#### Scenario: Thread removida
- **WHEN** uma thread com conversa é removida por `DELETE /threads/{id}`
- **THEN** `GET /audit/events?thread_id={id}` continua devolvendo os eventos dela, mais o `thread_deleted`

#### Scenario: Evento antigo
- **WHEN** a retenção é de 1 dia e a limpeza roda com um evento de 2 dias
- **THEN** o evento não aparece mais na consulta

### Requirement: Tempo até o primeiro pedaço na auditoria
Os eventos `llm_call` SHALL trazer `ttft_ms`:
- numa chamada em streaming, é o tempo até o primeiro pedaço de texto;
- numa chamada sem streaming, ou numa que só devolve tool calls, é igual à latência.

#### Scenario: Chamada em streaming
- **WHEN** uma mensagem do `/chat` com `stream: true` recebe resposta em texto
- **THEN** o evento `llm_call` dessa chamada tem `ttft_ms` menor ou igual a `latency_ms`
