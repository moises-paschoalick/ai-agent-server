# Spec Delta

## ADDED Requirements

### Requirement: Execução de tools de fluxo
Quando o modelo pedir a tool de um fluxo publicado e oferecido à execução, o motor SHALL executar o fluxo no servidor, no mesmo turno das system tools e das internas, uma chamada de cada vez, gravar o resultado como resultado da tool e chamar o modelo de novo, sem devolver a chamada ao cliente. As rodadas com tools de fluxo contam no limite `agent.engine.max-tool-rounds`.

#### Scenario: Só tools de fluxo
- **WHEN** o modelo pede `consultar_pedido`, atendida por um fluxo, e depois responde "Seu pedido foi enviado."
- **THEN** a execução termina com essa mensagem sem passar por tool calls pendentes, e o histórico tem o pedido da tool, o resultado do fluxo e a resposta

#### Scenario: Fluxo e tool do cliente no mesmo turno
- **WHEN** o modelo pede `consultar_pedido` (fluxo) e `abrir_chamado` (tool do cliente) na mesma resposta
- **THEN** o fluxo é executado e seu resultado gravado, e a execução termina com `abrir_chamado` como única pendente

#### Scenario: Erro no fluxo
- **WHEN** o fluxo de `consultar_pedido` termina com erro
- **THEN** o resultado gravado da tool é `{"error": ...}` e o modelo é chamado de novo com ele

### Requirement: Fluxos oferecidos à execução
Uma execução com assistant (run do `/v1` ou `POST /chat` com `assistant_id`) SHALL receber a tool de um fluxo publicado só quando o assistant declara uma function com esse nome; a declaração não vira tool do cliente. Uma execução sem assistant SHALL NOT receber tools de fluxo. O modelo recebe a descrição e o schema do gatilho da versão publicada, não os da declaração.

#### Scenario: Assistant que declara o fluxo
- **WHEN** o assistant declara a function `consultar_pedido` e existe um fluxo publicado com esse nome
- **THEN** o modelo recebe `consultar_pedido` com a descrição e os parâmetros do gatilho publicado

#### Scenario: Assistant que não declara
- **WHEN** existe um fluxo publicado `consultar_pedido` e o assistant não declara essa function
- **THEN** o modelo não recebe a tool

#### Scenario: Chat sem assistant
- **WHEN** o cliente chama `POST /chat` sem `assistant_id`
- **THEN** nenhuma tool de fluxo é oferecida

### Requirement: Cancelamento durante um fluxo
Quando a execução for cancelada enquanto um fluxo roda, o motor SHALL interromper o fluxo antes do próximo nó, sem chamar o modelo de novo, e terminar a execução como cancelada.

#### Scenario: Cancelar a run
- **WHEN** o cliente cancela a run enquanto o nó HTTP de um fluxo espera a resposta
- **THEN** nenhum nó seguinte executa e a run termina como `cancelled`

### Requirement: Fluxo executado uma vez por tool call
O motor SHALL NOT executar o mesmo fluxo duas vezes para o mesmo `tool_call_id`. Uma execução interrompida por restart do servidor SHALL NOT ser repetida sozinha; a run termina como as outras runs interrompidas.

#### Scenario: Restart no meio do fluxo
- **WHEN** o servidor reinicia enquanto um fluxo de uma run executa
- **THEN** a run termina como `failed` depois do restart e o fluxo não é executado de novo
