# Spec Delta

## ADDED Requirements

### Requirement: Arquivos no histórico
Cada mensagem de `GET /threads/{id}/history` SHALL trazer `files`, vazio quando não há arquivos. Cada item tem o nome, o tipo (`audio` ou `document`), o caminho `/media/{id}` do original e o texto extraído. O `content` traz só o que o usuário escreveu.

#### Scenario: Mensagem com PDF
- **WHEN** o usuário enviou "qual é o total?" com o arquivo `nota.pdf`
- **THEN** o `content` é "qual é o total?" e `files` tem um item com o nome `nota.pdf`, o texto extraído e o caminho do PDF

#### Scenario: Mensagem antiga
- **WHEN** a mensagem foi gravada antes desta change
- **THEN** `files` vem vazio, e o resto da mensagem não muda
