## MODIFIED Requirements

### Requirement: Uma tool por vez em cada tipo de provedor
O sistema SHALL pedir ao provedor uma tool por vez quando a chamada tem tools e a execução desliga as chamadas paralelas: parâmetro de chamadas paralelas desligado nos provedores `openai-compatible`, uso paralelo de tools desabilitado nos provedores `anthropic`; provedores `gemini` não têm esse controle e recebem a chamada sem ele. Com as chamadas paralelas ligadas, ou sem tools, a requisição vai sem esse parâmetro e vale o padrão do provedor.

#### Scenario: Provedor compatível com OpenAI
- **WHEN** uma chamada com uma tool por vez é enviada a um provedor `openai-compatible`
- **THEN** a requisição ao provedor leva chamadas paralelas de tools desligadas

#### Scenario: Provedor Anthropic
- **WHEN** uma chamada com uma tool por vez é enviada a um provedor `anthropic`
- **THEN** a requisição ao provedor leva o uso paralelo de tools desabilitado

#### Scenario: Chamadas paralelas ligadas
- **WHEN** uma chamada com tools e chamadas paralelas ligadas é enviada a um provedor `openai-compatible` ou `anthropic`
- **THEN** a requisição não leva o parâmetro de chamadas paralelas nem o de uso paralelo desabilitado
