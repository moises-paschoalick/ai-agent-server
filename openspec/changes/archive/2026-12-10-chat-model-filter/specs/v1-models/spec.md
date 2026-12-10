## ADDED Requirements

### Requirement: Modalidades de saída do modelo
Cada item da listagem SHALL ter `output_modalities`: a lista do que o modelo devolve (por exemplo `["text","image"]`), ou `null` quando não se sabe. A API usa só a resposta em texto, mesmo de um modelo que também gera imagem.

#### Scenario: Modelo que também gera imagem
- **WHEN** a descoberta do `openrouter` traz um modelo com saída `text` e `image`
- **THEN** o item tem `output_modalities` `["text","image"]`

#### Scenario: Modelo sem informação
- **WHEN** o modelo é só declarado na configuração, ou o provedor não informa a saída
- **THEN** o item tem `output_modalities` `null`

### Requirement: Suporte a tools do modelo
Cada item da listagem SHALL ter `supports_tools`: `true` ou `false` quando o provedor informa, ou `null` quando não se sabe.

#### Scenario: Modelo sem suporte
- **WHEN** a descoberta do `openrouter` traz um modelo sem `tools` nos parâmetros aceitos
- **THEN** o item tem `supports_tools` `false`

#### Scenario: Modelo declarado
- **WHEN** o modelo é só declarado na configuração
- **THEN** o item tem `supports_tools` `null`

### Requirement: Preço do modelo
Cada item da listagem SHALL ter `pricing`, com `input` e `output` em US$ por 1M tokens quando o provedor informa o preço, ou `null` quando não se sabe ou o preço é variável.

#### Scenario: Preço do OpenRouter
- **WHEN** o `openrouter` informa `pricing.prompt` `"0.0000003"` e `pricing.completion` `"0.0000025"`
- **THEN** o item tem `pricing` `{"input":0.3,"output":2.5}`

#### Scenario: Sem preço
- **WHEN** o modelo é só declarado, ou o provedor não informa o preço, ou informa um preço negativo
- **THEN** o item tem `pricing` `null`
