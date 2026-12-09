# Spec Delta

## ADDED Requirements

### Requirement: Versão do Node-RED no E2E
O E2E SHALL rodar os flows na imagem oficial `nodered/node-red` na versão 5, com tag exata (por exemplo `5.0.9`) para o resultado não mudar sozinho. Os mesmos flows, sem alteração, continuam passando.

#### Scenario: Node-RED 5
- **WHEN** o E2E roda
- **THEN** o container do Node-RED usa a imagem `nodered/node-red:5.0.9` e os cenários orders, weather e retry passam
