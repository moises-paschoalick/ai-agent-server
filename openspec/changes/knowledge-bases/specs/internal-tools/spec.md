# Spec Delta

## ADDED Requirements

### Requirement: Ferramenta oferecida pelas bases do assistant
`search_knowledge` SHALL ser oferecida pelas bases ligadas ao assistant, e não por uma function com o nome dela nem pela ausência de assistant. O nome SHALL ser reservado: o catálogo e os fluxos não podem usá-lo, e uma function com ele não vira tool do cliente.

#### Scenario: Function com o nome reservado
- **WHEN** um assistant sem bases declara uma function `search_knowledge`
- **THEN** o assistant é aceito, e o modelo não recebe `search_knowledge` nem uma tool do cliente com esse nome

#### Scenario: Catálogo
- **WHEN** o cliente cria no catálogo uma tool chamada `search_knowledge`
- **THEN** a resposta é 409 com `code` `conflict`, como nas outras ferramentas internas
