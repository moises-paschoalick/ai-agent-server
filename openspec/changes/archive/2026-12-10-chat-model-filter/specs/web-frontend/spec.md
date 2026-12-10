## ADDED Requirements

### Requirement: Aviso de modelo que também gera imagem
No seletor de modelo, os itens com `image` em `output_modalities` SHALL ter uma etiqueta "image output". Com um desses modelos escolhido, o seletor SHALL mostrar o aviso "This model also generates images, but only its text reply is used here." Os modelos sem essa saída não têm etiqueta nem aviso.

#### Scenario: Modelo escolhido gera imagem
- **WHEN** o usuário escolhe um modelo com `output_modalities` `["text","image"]`
- **THEN** o seletor mostra o aviso e o chat continua funcionando com a resposta em texto

#### Scenario: Modelo só de texto
- **WHEN** o modelo escolhido tem `output_modalities` `null` ou `["text"]`
- **THEN** o seletor não mostra o aviso

### Requirement: Aviso de modelo sem suporte a tools
No seletor de modelo, os itens com `supports_tools` `false` SHALL ter uma etiqueta "no tools". Com um desses modelos escolhido, o seletor SHALL avisar "This model does not support tools, so the system tools are left out." e, quando o assistant ou a configuração global tiver tools, "This model does not support tools. Remove the assistant's tools or choose another model."

#### Scenario: Assistant com tools
- **WHEN** o assistant tem tools e o usuário escolhe um modelo com `supports_tools` `false`
- **THEN** o seletor pede para tirar as tools ou escolher outro modelo

#### Scenario: Sem tools
- **WHEN** não há tools e o modelo escolhido tem `supports_tools` `false`
- **THEN** o seletor avisa que as tools do sistema ficam de fora, e o chat funciona

### Requirement: Ordem dos modelos por texto e preço
Em cada provedor do seletor, os modelos SHALL vir nesta ordem: favoritos, na ordem recebida; depois os que respondem só texto; depois os que também geram imagem. Em cada grupo, do menor ao maior preço (entrada + saída), com os sem preço no fim, e então do mais novo ao mais antigo. O card SHALL mostrar o preço de entrada e de saída por 1M tokens, quando conhecido.

#### Scenario: Texto antes de imagem
- **WHEN** o provedor tem um modelo de saída `["text","image"]` mais barato que um modelo só de texto
- **THEN** o modelo só de texto vem antes

#### Scenario: Mais barato primeiro
- **WHEN** dois modelos só de texto custam 0.3 + 2.5 e 0.1 + 0.4 por 1M tokens, e um terceiro não tem preço
- **THEN** a ordem é o de 0.1 + 0.4, o de 0.3 + 2.5 e por último o sem preço
