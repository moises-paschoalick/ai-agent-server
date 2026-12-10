## ADDED Requirements

### Requirement: Aviso de modelo que também gera imagem
No seletor de modelo, os itens com `image` em `output_modalities` SHALL ter uma etiqueta "image output". Com um desses modelos escolhido, o seletor SHALL mostrar o aviso "This model also generates images, but only its text reply is used here." Os modelos sem essa saída não têm etiqueta nem aviso.

#### Scenario: Modelo escolhido gera imagem
- **WHEN** o usuário escolhe um modelo com `output_modalities` `["text","image"]`
- **THEN** o seletor mostra o aviso e o chat continua funcionando com a resposta em texto

#### Scenario: Modelo só de texto
- **WHEN** o modelo escolhido tem `output_modalities` `null` ou `["text"]`
- **THEN** o seletor não mostra o aviso
