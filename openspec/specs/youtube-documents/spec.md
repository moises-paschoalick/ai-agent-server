# youtube-documents Specification

## Purpose

Usar a legenda de um vídeo do YouTube como documento de uma base de conhecimento, a partir do link e sem copiar o texto à mão.

## Requirements

### Requirement: Envio de um vídeo
`POST /knowledge-bases/{id}/documents` SHALL aceitar `youtube_url` no lugar de `name` e `text`, com `language` opcional. A resposta é 202 com o documento `in_progress`, e a transcrição é pedida em segundo plano. O documento segue as mesmas regras dos demais: estados, limites, busca e remoção.

#### Scenario: Vídeo com legenda
- **WHEN** o cliente envia o link de um vídeo público com legenda
- **THEN** o documento fica `in_progress` e depois `completed`, e a busca encontra o que foi dito no vídeo

#### Scenario: Link e texto juntos
- **WHEN** o corpo traz `youtube_url` e `text`
- **THEN** a resposta é 400 e nada é criado

### Requirement: Links aceitos
O sistema SHALL aceitar links de um vídeo nos formatos `youtube.com/watch`, `youtu.be`, `/shorts/`, `/live/` e `/embed/`, e usar só o id do vídeo. Outros links são recusados com 400, sem nenhuma chamada externa.

#### Scenario: Link com playlist e tempo
- **WHEN** o link é `https://www.youtube.com/watch?v=ID&list=PL1&t=90s`
- **THEN** só o vídeo `ID` é usado

#### Scenario: Playlist ou canal
- **WHEN** o link é de uma playlist ou de um canal
- **THEN** a resposta é 400 e diz que só vídeos são aceitos, um por vez

#### Scenario: Outro site
- **WHEN** o link é `https://youtube.com.exemplo.com/watch?v=ID`
- **THEN** a resposta é 400 e nenhum endereço é acessado

### Requirement: Vídeo repetido
O sistema SHALL recusar com 409 um vídeo que já está na base, para não pagar de novo. A comparação é pelo id do vídeo.

#### Scenario: Mesmo vídeo em outro formato de link
- **WHEN** a base já tem o vídeo e o cliente envia o link curto dele
- **THEN** a resposta é 409, com o id do documento que já existe, e o Apify não é chamado

### Requirement: Identificação do documento
O documento SHALL ter o título do vídeo como nome e `source_url` com o link do vídeo. Enquanto o título não é conhecido, o nome é `YouTube` seguido do id. Nos outros documentos, `source_url` é nulo.

#### Scenario: Nome depois da transcrição
- **WHEN** a transcrição de um vídeo chega
- **THEN** o documento passa a ter o título do vídeo, e os trechos entregues ao modelo citam esse título

### Requirement: Idioma da legenda
O sistema SHALL usar a legenda no idioma de `language`, quando informado e existente, e senão a do idioma original do vídeo. Uma legenda escrita por uma pessoa vem antes da automática. O texto não é traduzido.

#### Scenario: Sem idioma informado
- **WHEN** um vídeo falado em português tem legendas em português e inglês, e `language` não foi informado
- **THEN** o documento fica em português

#### Scenario: Idioma que não existe
- **WHEN** `language` é `fr` e o vídeo só tem legenda em português
- **THEN** o documento usa a legenda em português

### Requirement: Recurso sem token
Sem `APIFY_TOKEN`, o envio de um vídeo SHALL responder 503 com `youtube_unavailable` e a variável que falta. O resto das bases continua funcionando, e `GET /knowledge-bases/status` informa se os vídeos estão disponíveis.

#### Scenario: Servidor sem token
- **WHEN** o cliente envia um vídeo e `APIFY_TOKEN` não foi definida
- **THEN** a resposta é 503, a mensagem cita `APIFY_TOKEN` e nenhum documento é criado

### Requirement: Vídeo sem legenda
Um vídeo sem legenda, privado, removido ou com restrição SHALL terminar como `failed`, com `transcript_unavailable` e uma mensagem que sugere colar o texto.

#### Scenario: Vídeo sem legenda
- **WHEN** o Apify responde que o vídeo não tem legenda
- **THEN** o documento fica `failed` com `transcript_unavailable` e não tem trechos

### Requirement: Falhas do Apify
Uma falha do Apify SHALL deixar o documento `failed` com um motivo próprio: token recusado, falta de crédito, limite de uso, tempo esgotado ou erro do serviço. O pedido tem no máximo 5 minutos. A mensagem não repete a resposta do serviço nem o token.

#### Scenario: Token recusado
- **WHEN** o Apify recusa o token
- **THEN** o documento fica `failed`, a mensagem pede para conferir `APIFY_TOKEN` e o token não aparece na resposta nem no log

#### Scenario: Tempo esgotado
- **WHEN** a transcrição não chega em 5 minutos
- **THEN** a execução no Apify é interrompida e o documento fica `failed`

### Requirement: Cobrança única
Cada pedido ao Apify SHALL levar um teto de gasto de 0,05 dólar. Uma transcrição já recebida fica guardada com o documento, e uma já pedida é retomada depois de um reinício, sem um pedido novo.

#### Scenario: Falha na indexação
- **WHEN** a transcrição chegou, os embeddings falharam e a pessoa pede nova tentativa
- **THEN** a indexação recomeça com o texto guardado, e o Apify não é chamado

#### Scenario: Servidor reiniciado
- **WHEN** o servidor reinicia enquanto espera a transcrição
- **THEN** ele volta a acompanhar a mesma execução no Apify

#### Scenario: Nova tentativa sem texto
- **WHEN** o pedido ao Apify falhou e a pessoa pede nova tentativa
- **THEN** um novo pedido é feito

### Requirement: Remoção durante a espera
Remover o documento, ou a base, enquanto a transcrição é esperada SHALL interromper a execução no Apify, e o texto que ainda chegar é descartado.

#### Scenario: Documento removido
- **WHEN** a pessoa remove o vídeo antes de a transcrição chegar
- **THEN** o documento deixa de existir e não volta a aparecer

### Requirement: Registro na auditoria
Cada pedido ao Apify SHALL ficar na auditoria com o id do documento, o resultado, a duração e o custo informado pelo serviço, sem o título, o link nem o texto do vídeo.

#### Scenario: Transcrição recebida
- **WHEN** uma transcrição chega
- **THEN** a auditoria tem um evento com o custo informado, e nenhum campo traz o texto
