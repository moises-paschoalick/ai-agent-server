## MODIFIED Requirements

### Requirement: Tempo até o primeiro pedaço na auditoria
Os eventos `llm_call` SHALL trazer `ttft_ms`:
- numa chamada que devolve texto, é o tempo até o primeiro pedaço dele, haja ou não alguém recebendo o streaming (uma run do `/v1`, um `/chat` sem `stream`);
- numa chamada que só devolve tool calls, é igual à latência.

#### Scenario: Chamada em streaming
- **WHEN** uma mensagem do `/chat` com `stream: true` recebe resposta em texto
- **THEN** o evento `llm_call` dessa chamada tem `ttft_ms` menor ou igual a `latency_ms`

#### Scenario: Run do /v1
- **WHEN** uma run do `/v1` recebe do modelo uma resposta em texto que chega aos pedaços
- **THEN** o evento `llm_call` dessa chamada tem `ttft_ms` menor que `latency_ms`
