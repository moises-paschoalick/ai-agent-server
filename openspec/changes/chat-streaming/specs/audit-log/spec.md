# Spec Delta

## ADDED Requirements

### Requirement: Tempo até o primeiro pedaço na auditoria
Os eventos `llm_call` SHALL trazer `ttft_ms`:
- numa chamada em streaming, é o tempo até o primeiro pedaço de texto;
- numa chamada sem streaming, ou numa que só devolve tool calls, é igual à latência.

#### Scenario: Chamada em streaming
- **WHEN** uma mensagem do `/chat` com `stream: true` recebe resposta em texto
- **THEN** o evento `llm_call` dessa chamada tem `ttft_ms` menor ou igual a `latency_ms`
