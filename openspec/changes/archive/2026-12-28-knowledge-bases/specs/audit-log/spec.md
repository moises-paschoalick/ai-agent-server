# Spec Delta

## ADDED Requirements

### Requirement: Eventos das bases de conhecimento
Cada chamada de embedding SHALL gerar um evento `embedding_call` com modelo, duração, tokens, custo, resultado e a operação (`index`, `search` ou `check`). Criar, alterar e apagar bases e documentos SHALL gerar eventos de alteração. Nenhum deles SHALL conter a pergunta, trechos ou nomes de arquivos.

#### Scenario: Busca auditada
- **WHEN** o modelo busca "salário da Ana"
- **THEN** existem um `tool_call` de `search_knowledge` do tipo `internal` e um `embedding_call` com a operação `search`, e nenhum evento contém "Ana"
