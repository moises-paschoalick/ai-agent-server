# media-store Specification

## Purpose

Guarda os arquivos de mídia das conversas (imagens hoje, áudio nas próximas changes) uma única vez, por id e ligados a uma thread, e os entrega sob demanda, para que mensagens e ferramentas citem a mídia sem carregar os bytes.

## Requirements

### Requirement: Mídia gravada por id
O sistema SHALL gravar cada arquivo de mídia com um id `med_...` gerado pelo servidor, o tipo (`image`, `audio` ou `document`), o tipo MIME, o tamanho em bytes, a data de criação e a thread a que pertence. O conteúdo de um id nunca muda depois de gravado.

#### Scenario: Imagem de uma mensagem
- **WHEN** o usuário envia pelo `POST /chat` uma mensagem com uma imagem PNG válida
- **THEN** a imagem fica gravada com um id `med_...`, tipo `image`, MIME `image/png` e a thread da conversa

#### Scenario: PDF de uma mensagem
- **WHEN** o usuário envia pelo `POST /chat` uma mensagem com um PDF válido
- **THEN** o PDF fica gravado com um id `med_...`, tipo `document`, MIME `application/pdf` e a thread da conversa

#### Scenario: Duas imagens iguais
- **WHEN** o usuário envia a mesma imagem em duas mensagens
- **THEN** cada mensagem aponta para um id diferente

### Requirement: Entrega da mídia
`GET /media/{id}` SHALL responder 200 com os bytes do arquivo, `Content-Type` igual ao tipo MIME gravado, `Content-Length`, `X-Content-Type-Options: nosniff` e `Cache-Control` privado de longa duração com `immutable`. A rota exige a chave de API como as demais. Id desconhecido responde 404 com `code` `not_found`.

#### Scenario: Imagem gravada
- **WHEN** o cliente pede `GET /media/{id}` de uma imagem PNG gravada
- **THEN** a resposta é 200 com `Content-Type` `image/png`, os mesmos bytes enviados e `Cache-Control` com `private` e `immutable`

#### Scenario: Id desconhecido
- **WHEN** o cliente pede `GET /media/med_nao_existe`
- **THEN** a resposta é 404 com `code` `not_found`

#### Scenario: Sem chave
- **WHEN** o cliente pede `GET /media/{id}` sem `Authorization`
- **THEN** a resposta é 401, como nas demais rotas

### Requirement: Sem upload direto
O sistema SHALL aceitar mídia nova só pelas mensagens (e, em changes futuras, pelas ferramentas internas); não há rota para enviar ou alterar um arquivo de mídia diretamente.

#### Scenario: Envio direto
- **WHEN** o cliente envia `POST /media` ou `PUT /media/{id}`
- **THEN** a resposta não é 2xx e nenhuma mídia é gravada

### Requirement: Mídia removida com a thread
Ao remover uma thread (`DELETE /threads/{id}` ou `DELETE /v1/threads/{id}`), o sistema SHALL remover também toda a mídia dela.

#### Scenario: Thread removida
- **WHEN** uma thread tem uma mensagem com imagem e o cliente a remove
- **THEN** `GET /media/{id}` dessa imagem responde 404

### Requirement: Imagens das mensagens guardadas como mídia
Ao gravar uma mensagem com imagens, por qualquer rota (`POST /chat` ou as mensagens do `/v1`), o sistema SHALL guardar cada imagem como mídia da thread e manter na mensagem só a referência, na mesma ordem. As regras de validação de imagem continuam as mesmas, e uma imagem recusada não grava mídia.

#### Scenario: Mensagem do /v1 com imagem
- **WHEN** o cliente envia `POST /v1/threads/{id}/messages` com uma parte `image_url` válida
- **THEN** a imagem fica gravada como mídia da thread e a resposta continua trazendo a parte `image_url` com o data URL da imagem

#### Scenario: Imagem inválida
- **WHEN** o cliente envia uma imagem `data:image/bmp;base64,...`
- **THEN** a resposta é 400 com `code` `invalid_request` e nenhuma mídia é gravada

#### Scenario: Mensagem antiga com imagem embutida
- **WHEN** uma conversa gravada antes desta change tem uma mensagem com a imagem embutida e o usuário envia uma nova mensagem
- **THEN** o modelo recebe a imagem antiga como antes, o `/v1` a devolve como data URL e o histórico a devolve como data URL
