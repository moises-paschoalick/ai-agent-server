# Spec Delta

## ADDED Requirements

### Requirement: Anexar imagens à mensagem
A caixa de mensagem SHALL ter uma ação de anexar imagem (seletor de arquivo) e aceitar imagem colada da área de transferência. As imagens escolhidas aparecem como prévias removíveis acima do campo até o envio e vão no campo `images` do `POST /chat`, como data URLs, com ou sem streaming. Dá para enviar só imagem, sem texto.

#### Scenario: Anexar e enviar
- **WHEN** o usuário anexa uma foto PNG, escreve "o que é isto?" e envia
- **THEN** o front envia `POST /chat` com `prompt` "o que é isto?" e `images` com o data URL da foto, e as prévias somem do campo

#### Scenario: Colar imagem
- **WHEN** o usuário cola uma imagem copiada (Ctrl+V) na caixa de mensagem
- **THEN** a imagem aparece como prévia, como se tivesse sido anexada

#### Scenario: Remover antes de enviar
- **WHEN** o usuário anexa duas imagens e remove uma pela prévia
- **THEN** só a outra vai no `images` do envio

#### Scenario: Só imagem
- **WHEN** o campo de texto está vazio e há uma imagem anexada
- **THEN** o envio fica habilitado e o `POST /chat` vai sem `prompt` e com a imagem

### Requirement: Limites de imagem checados no front
Antes de anexar, o front SHALL recusar arquivos que não sejam PNG, JPEG, WebP ou GIF, arquivos acima de 5 MB e o que passar de 4 imagens na mensagem, mostrando o motivo junto à caixa de mensagem e mantendo as imagens já anexadas e o texto digitado.

#### Scenario: Arquivo grande demais
- **WHEN** o usuário tenta anexar uma imagem de 6 MB
- **THEN** a imagem não é anexada, o front mostra que o limite é 5 MB e nada é enviado ao backend

#### Scenario: Quinta imagem
- **WHEN** há 4 imagens anexadas e o usuário tenta anexar outra
- **THEN** a quinta não é anexada e o front mostra que o limite é 4

### Requirement: Imagens no histórico da conversa
O front SHALL mostrar as imagens de cada mensagem do usuário como miniaturas junto ao texto, tanto na mensagem recém-enviada quanto ao abrir a thread (a partir de `images` de `GET /threads/{id}/history`). Clicar numa miniatura abre a imagem em tamanho maior dentro da página.

#### Scenario: Abrir thread com imagem
- **WHEN** o usuário abre uma thread cuja primeira mensagem tem texto e uma imagem
- **THEN** essa mensagem aparece com o texto e a miniatura da imagem

#### Scenario: Ampliar
- **WHEN** o usuário clica na miniatura
- **THEN** a imagem abre ampliada na própria página e fecha sem perder a conversa

### Requirement: Proxy aceita mensagens com imagens
O proxy de `/api` SHALL aceitar requisições de até 30 MB, tanto na imagem do front quanto na imagem única e no servidor de desenvolvimento, para que uma mensagem com 4 imagens de 5 MB (em base64) chegue ao backend.

#### Scenario: Quatro imagens grandes
- **WHEN** o usuário envia uma mensagem com 4 imagens de quase 5 MB pelo front publicado
- **THEN** a requisição chega ao backend e não é recusada pelo proxy com 413
