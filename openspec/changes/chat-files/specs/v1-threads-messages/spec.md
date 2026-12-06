# Spec Delta

## ADDED Requirements

### Requirement: Mensagens com arquivos no /v1
Uma mensagem do chat com arquivos SHALL aparecer no `/v1` como texto, com o que o usuário escreveu seguido do texto extraído de cada arquivo, igual ao que o assistant recebe. O `/v1` continua recusando `attachments`.

#### Scenario: Consultar a mensagem
- **WHEN** o cliente lista em `/v1/threads/{id}/messages` uma thread que recebeu um PDF pelo chat
- **THEN** a mensagem traz a pergunta e o texto do PDF em uma parte de texto

#### Scenario: Run na mesma thread
- **WHEN** o cliente cria uma run do `/v1` nessa thread
- **THEN** o assistant tem o texto do PDF
