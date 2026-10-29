# Spec Delta

## MODIFIED Requirements

### Requirement: Persistência de assistants
Com `agent.assistants.persist` verdadeiro (padrão), o sistema SHALL gravar os assistants em `<agent.data-dir>/assistants.json` a cada mudança, sem nunca deixar o arquivo truncado, e recarregá-los na subida; com `false`, os assistants ficam só em memória e nenhum arquivo é escrito.

#### Scenario: Reinício preserva
- **WHEN** um assistant é criado com persistência ligada e a aplicação reinicia
- **THEN** `GET /v1/assistants/{id}` ainda devolve o assistant

#### Scenario: Reinício preserva todos os campos
- **WHEN** um assistant é criado com nome, descrição, modelo, instructions, uma tool function com `parameters` aninhados, `metadata` com 16 chaves, `temperature`, `top_p` e `response_format` objeto, e a aplicação reinicia
- **THEN** `GET /v1/assistants/{id}` devolve exatamente os mesmos valores, inclusive `created_at`

#### Scenario: Reinício preserva a ordem
- **WHEN** três assistants são criados, a aplicação reinicia e o cliente envia `GET /v1/assistants`
- **THEN** a lista vem na mesma ordem de antes do reinício

#### Scenario: Persistência desligada
- **WHEN** um assistant é criado com `agent.assistants.persist=false`
- **THEN** nenhum `assistants.json` é criado
