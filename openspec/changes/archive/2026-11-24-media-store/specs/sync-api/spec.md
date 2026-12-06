# Spec Delta

## MODIFIED Requirements

### Requirement: Histórico de conversa existente
O sistema SHALL devolver em `GET /threads/{id}/history` 200 com as mensagens visíveis da conversa (do usuário e respostas de texto do assistente), em ordem de criação, cada uma com `role`, `content` e `images` (lista vazia quando a mensagem não tem imagem); tool calls e resultados de tool não aparecem. Cada item de `images` é o caminho `/media/{id}` da imagem guardada, ou o data URL quando a mensagem foi gravada antes do armazenamento de mídia, com a imagem embutida.

#### Scenario: Thread nova sem mensagens
- **WHEN** o cliente consulta o histórico de uma thread recém-criada
- **THEN** a resposta é 200 com lista vazia

#### Scenario: Conversa com system tool
- **WHEN** o usuário envia uma mensagem, o modelo usa `get_current_datetime` e depois responde em texto
- **THEN** o histórico tem exatamente duas mensagens: a do usuário e a resposta em texto

#### Scenario: Mensagem com imagem
- **WHEN** o usuário enviou "o que tem aqui?" com uma imagem PNG e o modelo respondeu
- **THEN** a mensagem do usuário no histórico tem `content` "o que tem aqui?" e `images` com um caminho `/media/med_...`
- **AND** `GET` desse caminho devolve a imagem PNG enviada
- **AND** a resposta do modelo tem `images` vazia

#### Scenario: Mensagem antiga com imagem embutida
- **WHEN** a thread tem uma mensagem gravada antes do armazenamento de mídia, com a imagem embutida
- **THEN** o `images` dessa mensagem traz o data URL `data:image/png;base64,...` da imagem, como antes
