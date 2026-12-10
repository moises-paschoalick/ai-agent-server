## ADDED Requirements

### Requirement: Motivo da falha do modelo no log
Quando a chamada ao modelo falhar, o log do servidor SHALL registrar o modelo, o tipo do erro e a mensagem do provedor, com toda chave de API configurada trocada por uma máscara e o texto cortado num tamanho máximo. A resposta ao cliente segue a requisição "Erros do modelo tipados" e não ganha a mensagem do provedor.

#### Scenario: Motivo da recusa no log
- **WHEN** o provedor recusa a chamada com a mensagem "The model `gpt-x` does not exist or you do not have access to it."
- **THEN** o log do servidor tem o modelo e essa mensagem, e a resposta ao cliente continua sem ela

#### Scenario: Chave na mensagem do provedor
- **WHEN** o provedor falha com uma mensagem que contém a chave de API configurada
- **THEN** o log do servidor tem a mensagem com a chave mascarada e não contém a chave
