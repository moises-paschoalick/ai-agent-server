# Spec Delta

## ADDED Requirements

### Requirement: Armazenamento dos canais
O sistema SHALL guardar canais, contatos e mensagens de canal conforme `AGENT_STORE`. Com `postgres`, tudo fica no banco. Com `memory`, os canais ficam em um arquivo de `data/`, com o token cifrado, e os contatos e as mensagens ficam em memória, como as threads.

#### Scenario: Restart com postgres
- **WHEN** o backend reinicia com `postgres` e um canal ativo
- **THEN** o canal volta a receber mensagens e cada contato continua na mesma thread

#### Scenario: Restart com memory
- **WHEN** o backend reinicia com `memory` e um canal ativo
- **THEN** o canal volta a receber mensagens, e cada contato começa uma thread nova

### Requirement: Mensagens de canal depois do restart
Na subida com `postgres`, o sistema SHALL retomar as mensagens de canal que não terminaram, sem executar o assistant duas vezes para a mesma mensagem. Um envio interrompido não é repetido sozinho, para não duplicar a resposta.

#### Scenario: Mensagem em fila
- **WHEN** o backend reinicia com uma mensagem `queued`
- **THEN** ela é processada e respondida depois da subida

#### Scenario: Run interrompida
- **WHEN** o backend reinicia durante a run de uma mensagem
- **THEN** a run aparece `failed`, o contato recebe o texto de falha e a mensagem pode ser repetida

#### Scenario: Envio interrompido
- **WHEN** o backend reinicia durante o envio da resposta
- **THEN** a etapa 3 fica `failed`, com a indicação de que o envio foi interrompido, e a mensagem pode ser repetida
