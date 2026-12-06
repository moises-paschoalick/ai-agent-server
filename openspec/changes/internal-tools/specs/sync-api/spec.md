# Spec Delta

## ADDED Requirements

### Requirement: Imagens na resposta do chat
A resposta `message` de `POST /chat` e de `POST /tools/result` SHALL trazer `images` com o caminho `/media/{id}` de cada imagem da resposta do assistente, na ordem, quando houver alguma; sem imagem, o campo não aparece. Com `stream: true`, o evento `message` traz o mesmo campo, e os eventos `delta` não mudam.

#### Scenario: Imagem gerada sem streaming
- **WHEN** o modelo gera uma imagem com `generate_image` e responde "Pronto."
- **THEN** a resposta é 200 com `type` `message`, `content` "Pronto." e `images` com um caminho `/media/med_...`
- **AND** `GET` desse caminho devolve a imagem

#### Scenario: Imagem gerada com streaming
- **WHEN** o mesmo pedido é feito com `stream: true`
- **THEN** o último evento é `message` com o mesmo `images`

#### Scenario: Resposta sem imagem
- **WHEN** o modelo responde só com texto
- **THEN** a resposta `message` não tem o campo `images`

#### Scenario: Histórico com a imagem gerada
- **WHEN** o cliente consulta `GET /threads/{id}/history` depois de uma resposta com imagem gerada
- **THEN** a resposta do assistente no histórico tem `images` com o mesmo caminho
