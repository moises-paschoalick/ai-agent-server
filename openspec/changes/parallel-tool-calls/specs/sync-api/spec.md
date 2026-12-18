## ADDED Requirements

### Requirement: Chamadas paralelas no chat
`POST /chat` e `POST /tools/result` SHALL chamar o modelo com o `parallel_tool_calls` do assistant da mensagem (ou do turno que pediu a tool); sem assistant, com chamadas paralelas ligadas. Várias tools do cliente na mesma resposta continuam saindo uma por resposta, como em **Várias tools do cliente entregues uma por vez**.

#### Scenario: Assistant com chamadas paralelas desligadas
- **WHEN** o assistant tem `parallel_tool_calls` `false` e o cliente envia `POST /chat` com ele
- **THEN** o modelo é chamado com uma tool por vez
