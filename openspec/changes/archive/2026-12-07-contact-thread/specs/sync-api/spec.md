# Spec Delta

## ADDED Requirements

### Requirement: Contato no resumo das threads
Cada item de `GET /threads/summaries` SHALL ter `contact`: `{channel_id, id, name}` do contato de canal que usa a thread no momento, ou null.

#### Scenario: Thread de um contato
- **WHEN** a thread é a atual de um contato do Telegram
- **THEN** o resumo dela tem `contact` com o canal, o id e o nome dele

#### Scenario: Thread comum
- **WHEN** a thread foi criada pelo playground e nenhum contato a usa
- **THEN** `contact` é null

#### Scenario: Contato mudou de thread
- **WHEN** outra thread é escolhida para o contato
- **THEN** `contact` passa para o resumo da thread escolhida e fica null na anterior
