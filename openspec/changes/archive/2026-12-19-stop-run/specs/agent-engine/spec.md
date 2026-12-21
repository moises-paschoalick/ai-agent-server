# Spec Delta

## ADDED Requirements

### Requirement: Interrupção da chamada ao modelo
Quando uma execução for cancelada durante uma chamada ao modelo, o motor SHALL encerrar a execução como cancelada sem esperar o fim da geração e fechar a conexão com o provedor assim que ela permitir. Vale com ou sem streaming para o cliente.

#### Scenario: Cancelar no meio do texto
- **WHEN** a execução é cancelada depois de o modelo enviar parte do texto
- **THEN** a execução termina como cancelada em até 2 segundos e a conexão com o provedor é fechada

#### Scenario: Cancelar antes do primeiro texto
- **WHEN** a execução é cancelada enquanto o modelo ainda não enviou nada
- **THEN** a execução termina como cancelada em até 2 segundos, sem esperar o modelo, e nenhuma mensagem do assistente é gravada

#### Scenario: Cancelar durante uma tool
- **WHEN** a execução é cancelada enquanto uma tool do servidor roda
- **THEN** o modelo não é chamado de novo, e as tool calls sem resultado recebem um resultado de cancelamento

### Requirement: Texto interrompido guardado
Quando a execução for cancelada com parte do texto já recebida, o motor SHALL gravar esse texto como mensagem do assistente marcada como interrompida, com a run e o assistant da execução.

#### Scenario: Parte do texto recebida
- **WHEN** o modelo enviou "Era uma vez" e a execução é cancelada
- **THEN** a conversa ganha a mensagem do assistente "Era uma vez", marcada como interrompida

### Requirement: Texto interrompido fora do contexto
O motor SHALL deixar as mensagens interrompidas fora do histórico enviado ao modelo.

#### Scenario: Mensagem depois de uma interrupção
- **WHEN** o usuário envia uma mensagem numa conversa cuja última resposta foi interrompida
- **THEN** o modelo recebe as mensagens do usuário e não recebe o texto interrompido

### Requirement: Resposta cortada pelo limite de tokens
Quando o modelo parar por atingir o limite de tokens, o motor SHALL gravar o texto recebido como resposta, marcada como cortada, e terminar a execução como incompleta com o motivo `max_completion_tokens`. A resposta cortada continua no histórico enviado ao modelo.

#### Scenario: Texto cortado
- **WHEN** o modelo para no limite depois de gerar texto
- **THEN** a execução termina incompleta com o motivo `max_completion_tokens`, e o texto fica na conversa

#### Scenario: Limite gasto só com raciocínio
- **WHEN** o modelo atinge o limite sem gerar texto
- **THEN** a execução termina incompleta com o motivo `max_completion_tokens`, e nenhuma mensagem vazia é gravada

#### Scenario: Tool call cortada
- **WHEN** o modelo atinge o limite enquanto pede uma tool
- **THEN** nenhuma tool é executada e a execução termina incompleta
