# Spec Delta

## ADDED Requirements

### Requirement: Custo dos embeddings
`GET /usage/costs` SHALL somar as chamadas de embedding, da indexação e das buscas, aos totais e aos grupos, com tokens de entrada e saída zero. A indexação não tem thread nem assistant; a busca de uma execução tem os dois. Sem preço conhecido, a chamada conta em `unpriced_calls`.

#### Scenario: Indexação no período
- **WHEN** um documento de 10.000 tokens é indexado com um modelo de 0,02 dólar por 1M tokens
- **THEN** `by_model` traz esse modelo com 10.000 tokens de entrada e custo de 0,0002 dólar

#### Scenario: Busca numa conversa
- **WHEN** o assistant "Loja" faz uma busca numa thread
- **THEN** `GET /usage/costs?thread_id=...` inclui a chamada de embedding dessa busca
