# Spec Delta

## ADDED Requirements

### Requirement: Texto da resposta conforme chega
Com o interruptor **Stream responses** ligado (padrão, guardado no navegador), o front SHALL enviar `stream: true` no `/chat` e no `/tools/result` e:
- mostrar o texto do assistente conforme os `delta` chegam, com um indicador de que ainda está escrevendo;
- tratar o `tool_call` final como hoje;
- mostrar um `error` na própria mensagem, sem apagar o texto já recebido.

Com o interruptor desligado, a resposta é a inteira, como hoje.

#### Scenario: Resposta longa
- **WHEN** o usuário envia uma pergunta e o backend envia vários `delta`
- **THEN** o texto aparece aos poucos e, no fim, é igual ao `content` do `message`

#### Scenario: Erro no meio
- **WHEN** o backend envia um `delta` e depois um `error`
- **THEN** a mensagem mostra o texto recebido e o erro

#### Scenario: Interruptor desligado
- **WHEN** o usuário desliga **Stream responses** e envia uma mensagem
- **THEN** o pedido vai sem `stream` e a resposta aparece inteira

### Requirement: Proxy sem buffer
O proxy de `/api` SHALL repassar as respostas `text/event-stream` sem segurá-las, tanto na imagem publicada quanto no servidor de desenvolvimento, com tempo de leitura acima do timeout do modelo.

#### Scenario: Primeiro pedaço antes do fim
- **WHEN** o front pede uma resposta em streaming pelo proxy e o modelo leva vários segundos para terminar
- **THEN** o primeiro `delta` chega ao navegador antes do fim da geração
