# agent-engine Specification

## Purpose

Conduz a conversa com o modelo de linguagem: envia o histórico e as tools disponíveis, executa no servidor as system tools que o modelo pedir, para quando o modelo pede uma tool do cliente e grava no histórico tudo o que aconteceu, para que a conversa possa continuar depois.

## Requirements

### Requirement: Chamada ao modelo com histórico e tools
A cada passo, o motor SHALL enviar ao modelo as instruções da execução (quando houver) como primeira mensagem, seguidas do histórico da conversa em ordem, e a lista de tools disponíveis (as tools informadas mais as system tools habilitadas para a execução). O motor SHALL pedir uma tool por vez só quando a execução desliga as chamadas paralelas; com elas ligadas, o modelo pode pedir várias tools na mesma resposta, e o motor as trata como em **Várias tools no mesmo turno**.

#### Scenario: Histórico e tools enviados
- **WHEN** uma conversa tem uma mensagem do usuário e o motor é executado com instruções, o catálogo de tools e todas as system tools habilitadas
- **THEN** o modelo recebe a mensagem de sistema com as instruções, depois a mensagem do usuário
- **AND** recebe as tools do catálogo e as system tools, entre elas `get_current_datetime`

#### Scenario: Sem instruções
- **WHEN** o motor é executado sem instruções
- **THEN** o modelo não recebe mensagem de sistema

#### Scenario: Só algumas system tools habilitadas
- **WHEN** o motor é executado com apenas `calculate` habilitada
- **THEN** o modelo recebe `calculate` e nenhuma outra system tool

#### Scenario: Chamadas paralelas ligadas
- **WHEN** a execução tem chamadas paralelas ligadas e o modelo pede `tool_teste` e `consultar_pedido`, duas tools de fluxo, na mesma resposta
- **THEN** os dois fluxos rodam no servidor, um depois do outro, na ordem pedida, e o modelo é chamado uma vez com os dois resultados

#### Scenario: Chamadas paralelas desligadas
- **WHEN** a execução tem chamadas paralelas desligadas
- **THEN** o pedido ao modelo leva uma tool por vez

### Requirement: Resposta em texto encerra a execução
Quando o modelo responder só com texto, o motor SHALL gravar a resposta no histórico como mensagem do assistente e terminar com resultado de mensagem, devolvendo o texto.

#### Scenario: Resposta direta
- **WHEN** o modelo responde "Olá!"
- **THEN** a execução termina com a mensagem "Olá!"
- **AND** o histórico ganha a mensagem do assistente "Olá!"

### Requirement: System tools executadas no servidor
Quando o modelo pedir apenas system tools habilitadas para a execução, o motor SHALL executá-las, gravar no histórico o pedido e cada resultado, e chamar o modelo de novo com o histórico atualizado. Uma system tool não habilitada é tratada como tool desconhecida.

#### Scenario: Data e hora antes de responder
- **WHEN** o modelo pede `get_current_datetime` e, na chamada seguinte, responde em texto
- **THEN** o modelo é chamado duas vezes
- **AND** a segunda chamada contém o pedido da tool e o resultado com a data e hora atual
- **AND** a execução termina com o texto da segunda resposta

#### Scenario: Erro numa system tool
- **WHEN** a execução de uma system tool falha
- **THEN** o resultado gravado e enviado ao modelo é uma mensagem de erro, e o loop continua

#### Scenario: Tool que não existe
- **WHEN** o modelo pede uma tool que não está no catálogo nem entre as system tools
- **THEN** o resultado gravado e enviado ao modelo informa que a tool é desconhecida, e o loop continua

#### Scenario: System tool não habilitada
- **WHEN** só `calculate` está habilitada e o modelo pede `get_current_datetime`
- **THEN** a tool não é executada e o resultado informa que ela é desconhecida

### Requirement: Tool do cliente interrompe a execução
Quando o modelo pedir pelo menos uma tool dinâmica, o motor SHALL executar as system tools pedidas no mesmo turno, gravar seus resultados e terminar com resultado de tool calls pendentes, contendo id, nome e argumentos (string JSON exatamente como o modelo enviou) de cada tool dinâmica pedida, sem chamar o modelo de novo.

#### Scenario: Uma tool dinâmica
- **WHEN** o modelo pede `get_order_status` com argumentos `{"order_id":"A-1001"}`
- **THEN** a execução termina com uma tool call pendente `get_order_status` e argumentos `{"order_id":"A-1001"}`
- **AND** o modelo foi chamado uma única vez

#### Scenario: Turno misto
- **WHEN** o modelo pede `get_current_datetime` e `list_orders` na mesma resposta
- **THEN** `get_current_datetime` é executada e seu resultado gravado
- **AND** a execução termina com `list_orders` como única pendente

### Requirement: Várias tools no mesmo turno
Todas as tool calls de uma mesma resposta do modelo SHALL ser gravadas juntas, numa única mensagem do assistente, identificadas como o mesmo turno.

#### Scenario: Duas tools dinâmicas
- **WHEN** o modelo pede `get_weather` e `get_order_status` na mesma resposta
- **THEN** o histórico ganha uma única mensagem do assistente com as duas tool calls
- **AND** a execução termina com as duas pendentes

### Requirement: Identificador de tool call
Toda tool call SHALL ter um id; quando o provedor não enviar um, o motor gera `call_` seguido de 24 caracteres alfanuméricos.

#### Scenario: Provedor sem id
- **WHEN** o modelo pede uma tool sem id
- **THEN** a tool call gravada e devolvida tem id que casa com `^call_[A-Za-z0-9]{24}$`

### Requirement: Limite de rodadas de tool
O motor SHALL contar as rodadas em que executou system tools e, quando passar de `agent.engine.max-tool-rounds` (padrão 10), gravar uma mensagem do assistente avisando que o limite foi atingido e terminar com resultado incompleto de motivo `max_tool_rounds`, sem chamar o modelo de novo.

#### Scenario: Modelo em loop
- **WHEN** o limite é 2 e o modelo pede `get_current_datetime` em toda resposta
- **THEN** o modelo é chamado 3 vezes
- **AND** a execução termina incompleta com motivo `max_tool_rounds` e o aviso gravado no histórico

### Requirement: Uso de tokens
O resultado da execução SHALL informar a soma do uso de tokens (entrada, saída e total) de todas as chamadas ao modelo feitas nela.

#### Scenario: Duas chamadas
- **WHEN** a execução faz duas chamadas, de 10 e 20 tokens totais
- **THEN** o resultado informa 30 tokens totais

### Requirement: Erros do modelo tipados
Quando a chamada ao modelo falhar, o motor SHALL terminar com resultado de falha de código `rate_limit_exceeded` (limite de requisições), `timeout` (tempo esgotado) ou `server_error` (demais erros), com mensagem que não contém a chave de API nem a mensagem original do provedor. O histórico não ganha resposta do assistente.

#### Scenario: Limite de requisições
- **WHEN** o provedor recusa a chamada por limite de requisições
- **THEN** a execução termina com falha `rate_limit_exceeded`

#### Scenario: Erro com detalhes sensíveis
- **WHEN** o provedor falha com uma mensagem que contém uma chave de API
- **THEN** a execução termina com falha `server_error` e a mensagem não contém a chave

### Requirement: Tool calls sem resultado fechadas
Antes de gravar uma nova mensagem do usuário, o sistema SHALL gravar o resultado `Tool call not executed.` para cada tool call da conversa que ainda não tenha resultado, para que o histórico enviado ao modelo seja sempre válido.

#### Scenario: Usuário segue sem devolver o resultado
- **WHEN** a última resposta do modelo pediu `get_order_status` e o usuário envia uma nova mensagem
- **THEN** o histórico ganha o resultado `Tool call not executed.` para essa tool call, antes da nova mensagem

### Requirement: Imagens da mensagem do usuário enviadas ao modelo
Ao enviar o histórico, o motor SHALL mandar cada mensagem do usuário com imagem como uma única mensagem com o texto (quando houver) seguido das imagens, na ordem gravada, com o tipo MIME de cada uma. Isso vale em todas as chamadas seguintes da conversa, e não só na que recebeu a imagem.

#### Scenario: Texto e imagem
- **WHEN** a conversa tem a mensagem do usuário "o que é isto?" com uma imagem PNG e o motor é executado
- **THEN** o modelo recebe uma mensagem do usuário com o texto "o que é isto?" e a imagem PNG

#### Scenario: Turno seguinte
- **WHEN** depois da resposta o usuário envia "e a cor?" sem imagem
- **THEN** o modelo recebe de novo a primeira mensagem com a imagem, a resposta anterior e "e a cor?"

#### Scenario: Só imagem
- **WHEN** a mensagem do usuário tem uma imagem e nenhum texto
- **THEN** o modelo recebe uma mensagem do usuário só com a imagem

### Requirement: Modelo sem suporte a imagem
Quando o provedor recusar a chamada por causa de uma imagem, o motor SHALL tratar o erro como os demais erros do provedor, sem verificar antes se o modelo aceita imagens.

#### Scenario: Provedor recusa a imagem
- **WHEN** o modelo escolhido não aceita imagens e o provedor responde 400 a uma chamada com imagem
- **THEN** a execução termina com o erro do provedor traduzido como nos demais erros, e a mensagem do usuário continua gravada

### Requirement: Execução de ferramentas internas
Quando o modelo pedir uma ferramenta interna oferecida à execução, o motor SHALL executá-la no servidor, no mesmo turno das system tools, gravar o resultado em texto como resultado da tool e chamar o modelo de novo, sem devolver a chamada ao cliente. As rodadas com ferramenta interna contam no limite `agent.engine.max-tool-rounds`.

#### Scenario: Imagem e depois texto
- **WHEN** o modelo pede `generate_image` e, depois do resultado, responde "Aqui está o gato."
- **THEN** a execução termina com a mensagem "Aqui está o gato.", e o histórico tem o pedido da tool, o resultado em texto e a resposta

#### Scenario: Ferramenta interna e tool do cliente no mesmo turno
- **WHEN** o modelo pede `generate_image` e uma tool dinâmica na mesma resposta
- **THEN** `generate_image` é executada e gravada, e a execução termina pedindo a tool dinâmica ao cliente

### Requirement: Mídia gerada anexada à resposta
Ao gravar uma resposta em texto do assistente, o motor SHALL anexar a ela, na ordem em que foram geradas, as imagens produzidas por ferramentas internas desde a última mensagem visível (do usuário ou resposta do assistente). As imagens continuam ligadas ao resultado da tool que as produziu. O modelo não recebe as imagens geradas de volta como imagem.

#### Scenario: Resposta com a imagem gerada
- **WHEN** o modelo gera uma imagem com `generate_image` e depois responde em texto
- **THEN** a resposta do assistente gravada tem essa imagem, e a mensagem anterior do usuário não muda

#### Scenario: Depois de uma tool do cliente
- **WHEN** o modelo gera uma imagem, pede uma tool do cliente no mesmo turno e responde em texto depois do `POST /tools/result`
- **THEN** a resposta em texto tem a imagem gerada antes da tool do cliente

#### Scenario: Turno seguinte
- **WHEN** o usuário envia outra mensagem depois da resposta com a imagem
- **THEN** o modelo recebe a resposta anterior só como texto, sem a imagem gerada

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

### Requirement: Execução de tools MCP
O motor SHALL oferecer ao modelo as tools MCP permitidas para a execução, chamá-las no servidor, uma por vez e na ordem pedida, e continuar a run com o resultado. A permissão SHALL ser conferida também na hora da chamada. Vale igual para `/chat` com assistant, `/v1`, playground e canais.

#### Scenario: Tool permitida
- **WHEN** o modelo pede `exa__web_search_exa`, marcada no assistant
- **THEN** o servidor chama o serviço, o modelo recebe o resultado, e a run não passa por `requires_action`

#### Scenario: Tool não marcada
- **WHEN** o modelo pede `exa__web_fetch_exa`, que não está marcada
- **THEN** o serviço não é chamado, e o modelo recebe que a tool é desconhecida

### Requirement: Falha de tool MCP
Uma falha do serviço SHALL NOT encerrar a run: o modelo SHALL receber um erro curto, sem endereço, credencial nem detalhes internos, e pode responder sem a tool.

#### Scenario: Serviço fora do ar
- **WHEN** o servidor MCP não responde
- **THEN** a run termina com uma resposta do modelo, e o log da run mostra a falha

### Requirement: Cancelamento durante uma tool MCP
Cancelar a execução durante uma chamada MCP SHALL interromper a espera em até 2 segundos, avisar o serviço quando o protocolo permite e não iniciar outra tool.

#### Scenario: Stop numa chamada lenta
- **WHEN** a pessoa clica em **Stop** durante uma chamada de 20 segundos
- **THEN** a run termina como cancelada em até 2 segundos

### Requirement: Modelo sem tools com MCP
Uma execução com tools MCP num modelo que não aceita tools SHALL falhar com `tools_not_supported`, sem responder como se tivesse consultado o serviço.

#### Scenario: Modelo sem suporte
- **WHEN** o assistant tem uma tool MCP marcada e um modelo sem suporte a tools
- **THEN** a run falha com `tools_not_supported`
