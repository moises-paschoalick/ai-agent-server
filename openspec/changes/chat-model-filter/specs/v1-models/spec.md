## ADDED Requirements

### Requirement: Modalidades de saída do modelo
Cada item da listagem SHALL ter `output_modalities`: a lista do que o modelo devolve (por exemplo `["text","image"]`), ou `null` quando não se sabe. A API usa só a resposta em texto, mesmo de um modelo que também gera imagem.

#### Scenario: Modelo que também gera imagem
- **WHEN** a descoberta do `openrouter` traz um modelo com saída `text` e `image`
- **THEN** o item tem `output_modalities` `["text","image"]`

#### Scenario: Modelo sem informação
- **WHEN** o modelo é só declarado na configuração, ou o provedor não informa a saída
- **THEN** o item tem `output_modalities` `null`
