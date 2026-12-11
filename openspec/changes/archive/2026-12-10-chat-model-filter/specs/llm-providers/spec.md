## MODIFIED Requirements

### Requirement: Somente modelos de chat descobertos
A descoberta SHALL descartar os modelos que o provedor classifica como não sendo de chat (embedding, geração de imagem, áudio, moderação e pontuação) e os que não devolvem texto. Um modelo que devolve texto e imagem continua, com as modalidades de saída. Modelos declarados na configuração não são descartados.

#### Scenario: Modelo de embedding
- **WHEN** o provedor publica um modelo de chat e um modelo de embedding
- **THEN** só o modelo de chat entra na listagem

#### Scenario: Modelo que só gera imagem
- **WHEN** o `openrouter` publica um modelo com saída só `image`
- **THEN** o modelo não entra na listagem

#### Scenario: Modelo que gera imagem e texto
- **WHEN** o `openrouter` publica um modelo com saída `text` e `image`
- **THEN** o modelo entra na listagem, com as modalidades de saída `text` e `image`

## ADDED Requirements

### Requirement: Modalidades de saída pelo nome
Quando o provedor não informa as modalidades de saída, a descoberta SHALL reconhecê-las pelas famílias conhecidas: geração só de imagem (como `gpt-image`, `dall-e`, `imagen`) fica de fora, e os modelos de chat que também geram imagem (como `gemini-*-image`) ficam com saída `text` e `image`. Os demais ficam sem modalidades de saída.

#### Scenario: Modelos de imagem do Gemini
- **WHEN** o `gemini` publica `gemini-2.5-flash`, `gemini-2.5-flash-image` e `imagen-4`, e o catálogo não marca nenhum como geração de imagem
- **THEN** a listagem tem `gemini:gemini-2.5-flash` sem modalidades de saída e `gemini:gemini-2.5-flash-image` com saída `text` e `image`, e não tem `gemini:imagen-4`

### Requirement: Modelos que leem imagem e arquivo continuam
Um modelo que recebe imagem ou arquivo e responde em texto SHALL continuar na listagem, com as modalidades de entrada que o provedor informar, para ler imagens e PDFs.

#### Scenario: Modelo que lê imagem e PDF
- **WHEN** o `openrouter` publica um modelo com entrada `text`, `image` e `file` e saída só `text`
- **THEN** o modelo entra na listagem, com as modalidades de entrada `text`, `image` e `file`

### Requirement: Suporte a tools descoberto
Quando o provedor informa os parâmetros aceitos por um modelo, a descoberta SHALL guardar se ele aceita tools. Sem essa informação, o suporte fica desconhecido.

#### Scenario: Modelo sem tools no OpenRouter
- **WHEN** o `openrouter` publica um modelo cujo `supported_parameters` não tem `tools`
- **THEN** o modelo entra na listagem marcado como sem suporte a tools

#### Scenario: Provedor que não informa
- **WHEN** o provedor não informa os parâmetros aceitos
- **THEN** o suporte a tools do modelo fica desconhecido
