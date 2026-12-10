## ADDED Requirements

### Requirement: Motivo da falha do modelo no log
Quando a chamada ao modelo falhar, o log do servidor SHALL registrar o modelo, o tipo do erro e a mensagem do provedor, com toda chave de API configurada trocada por uma máscara e o texto cortado num tamanho máximo. A resposta ao cliente segue a requisição "Erros do modelo tipados" e não ganha a mensagem do provedor.

#### Scenario: Motivo da recusa no log
- **WHEN** o provedor recusa a chamada com a mensagem "The model `gpt-x` does not exist or you do not have access to it."
- **THEN** o log do servidor tem o modelo e essa mensagem, e a resposta ao cliente continua sem ela

#### Scenario: Chave na mensagem do provedor
- **WHEN** o provedor falha com uma mensagem que contém a chave de API configurada
- **THEN** o log do servidor tem a mensagem com a chave mascarada e não contém a chave

### Requirement: Modelo sem suporte a tools
Quando o modelo da execução não aceita tools, por informação da descoberta ou por uma recusa anterior do provedor, o motor SHALL chamá-lo sem as tools do sistema e internas. Se a execução tiver tools declaradas (do assistant ou da configuração), o motor SHALL terminar com falha `tools_not_supported`, sem chamar o modelo.

#### Scenario: Chat sem tools declaradas
- **WHEN** o modelo não aceita tools e a execução não tem tools declaradas
- **THEN** o modelo é chamado sem tools e a resposta em texto encerra a execução

#### Scenario: Assistant com tools
- **WHEN** o modelo não aceita tools e o assistant declara `get_order_status`
- **THEN** a execução termina com falha `tools_not_supported` e a mensagem "This model does not support tools. Remove the assistant's tools or choose another model.", sem chamar o modelo

### Requirement: Recusa de tools pelo provedor
Quando o provedor recusar a chamada porque o modelo não aceita tools, o motor SHALL guardar o modelo como sem suporte até o servidor reiniciar e repetir a chamada uma vez sem as tools do sistema e internas, ou terminar com `tools_not_supported` se houver tools declaradas.

#### Scenario: Provedor recusa as tools
- **WHEN** o modelo consta como compatível, a execução não tem tools declaradas e o provedor recusa a chamada dizendo que o modelo não aceita function calling
- **THEN** o motor repete a chamada sem tools, responde em texto, e as próximas execuções com esse modelo já vão sem tools

#### Scenario: Recusa com tools declaradas
- **WHEN** o provedor recusa as tools e o assistant declara tools
- **THEN** a execução termina com falha `tools_not_supported`
