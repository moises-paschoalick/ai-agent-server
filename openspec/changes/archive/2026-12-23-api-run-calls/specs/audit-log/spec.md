# Spec Delta

## ADDED Requirements

### Requirement: Eventos de chamadas da API
A auditoria SHALL ter o tipo `api_call`, com as chamadas de programas às rotas de conversa (capability `api-run-calls`), consultável por `GET /audit/events?type=api_call` com os mesmos filtros, a mesma retenção e o hash da chave. O `detail` traz `method`, `route`, `status` e, nas consultas agrupadas, `count`, `last_at` e `run_status`.

#### Scenario: Chamadas de uma thread
- **WHEN** o cliente envia `GET /audit/events?thread_id=thread_abc&type=api_call`
- **THEN** a resposta tem as chamadas do programa nessa thread, mais nova primeiro, sem o corpo dos pedidos
