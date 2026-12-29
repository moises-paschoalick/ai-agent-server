# Spec Delta

## ADDED Requirements

### Requirement: Armazenamento das bases de conhecimento
Bases, arquivos originais, documentos e trechos indexados SHALL ficar no PostgreSQL e sobreviver ao restart.

#### Scenario: Restart
- **WHEN** o backend reinicia com uma base de documentos `completed`
- **THEN** a base e os documentos continuam iguais, e a busca funciona sem nova indexação

### Requirement: Banco sem pgvector
Com `AGENT_STORE=postgres` e a extensão `vector` ausente, ou sem permissão para criá-la, o servidor SHALL subir normalmente, com as bases indisponíveis e o motivo no log e em `GET /knowledge-bases/status`. Quando a extensão passar a existir, as bases SHALL ficar disponíveis no próximo início, sem outro passo.

#### Scenario: PostgreSQL comum
- **WHEN** o servidor sobe com um PostgreSQL que não tem pgvector
- **THEN** conversas, assistants e canais funcionam, e o motivo cita a extensão `vector`

#### Scenario: Sem permissão
- **WHEN** a extensão está instalada no banco e o usuário não pode criá-la
- **THEN** o servidor sobe e o motivo traz o comando que um administrador deve executar

#### Scenario: Extensão criada depois
- **WHEN** um administrador cria a extensão e o servidor reinicia
- **THEN** as bases ficam disponíveis
