# Spec Delta

## MODIFIED Requirements

### Requirement: Criação de mensagem
`POST /v1/threads/{id}/messages` com `{"role":"user"|"assistant","content","metadata"?}` SHALL gravar a mensagem e responder 200 com o objeto `thread.message`. `content` é uma string ou uma lista de partes `{"type":"text","text":"..."}` (unidas por quebra de linha) e, só para `role` `user`, `{"type":"image_url","image_url":{"url":"data:<mime>;base64,...","detail"?}}`, validadas pelas regras de imagem da mensagem. Outro `role`, `content` sem texto e sem imagem, imagem em mensagem `assistant`, outro tipo de parte ou `attachments` não vazios → 400.

#### Scenario: Conteúdo como string
- **WHEN** o cliente envia `{"role":"user","content":"Olá"}`
- **THEN** a resposta é 200 com `content` `[{"type":"text","text":{"value":"Olá","annotations":[]}}]`

#### Scenario: Conteúdo em partes
- **WHEN** o cliente envia `content` `[{"type":"text","text":"a"},{"type":"text","text":"b"}]`
- **THEN** o valor gravado é `a\nb`

#### Scenario: Imagem
- **WHEN** o cliente envia `content` `[{"type":"text","text":"o que é isto?"},{"type":"image_url","image_url":{"url":"data:image/png;base64,..."}}]` com `role` `user`
- **THEN** a resposta é 200 e a mensagem gravada tem o texto "o que é isto?" e a imagem

#### Scenario: Imagem por URL externa
- **WHEN** o cliente envia uma parte `image_url` com `url` `https://exemplo.com/foto.png`
- **THEN** a resposta é 400

#### Scenario: Imagem em mensagem do assistente
- **WHEN** o cliente envia uma parte `image_url` com `role` `assistant`
- **THEN** a resposta é 400 com `param` `content`

#### Scenario: Arquivo de imagem
- **WHEN** o cliente envia uma parte `{"type":"image_file",...}`
- **THEN** a resposta é 400

### Requirement: Objeto de mensagem
Cada mensagem SHALL ser representada como `{"id":"msg_...","object":"thread.message","created_at","thread_id","status","incomplete_details","completed_at","incomplete_at","role","content":[...],"assistant_id","run_id","attachments":[],"metadata"}`, com `assistant_id` e `run_id` `null` quando não houver; só mensagens visíveis (do usuário e respostas de texto) aparecem no /v1. `content` tem a parte `{"type":"text","text":{"value","annotations":[]}}` quando a mensagem tem texto, seguida de uma parte `{"type":"image_url","image_url":{"url":"data:...","detail":"auto"}}` por imagem, na ordem em que foram enviadas.

#### Scenario: Conversa do síncrono com system tool
- **WHEN** uma thread tem uma pergunta, uma tool call interna e a resposta em texto
- **THEN** `GET /v1/threads/{id}/messages` lista só a pergunta e a resposta

#### Scenario: Mensagem com imagem
- **WHEN** a mensagem do usuário tem o texto "o que é isto?" e uma imagem PNG
- **THEN** o `content` dela é a parte de texto seguida de uma parte `image_url` com o data URL da imagem

#### Scenario: Mensagem só com imagem
- **WHEN** a mensagem do usuário tem uma imagem e nenhum texto
- **THEN** o `content` dela tem só a parte `image_url`

## ADDED Requirements

### Requirement: Imagens nas mensagens iniciais e adicionais
As mensagens de `POST /v1/threads` (`messages`), `POST /v1/threads/runs` (`thread.messages`) e `POST /v1/threads/{id}/runs` (`additional_messages`) SHALL aceitar partes `image_url` pelas mesmas regras de `POST /v1/threads/{id}/messages`.

#### Scenario: Run com mensagem adicional com imagem
- **WHEN** o cliente cria uma run com `additional_messages` contendo uma mensagem `user` com texto e uma parte `image_url` válida
- **THEN** a mensagem é gravada com a imagem e a run envia a imagem ao modelo

#### Scenario: Thread com imagem inválida
- **WHEN** o cliente cria uma thread com uma mensagem cuja parte `image_url` é `data:image/bmp;base64,...`
- **THEN** a resposta é 400 e nenhuma thread é criada
