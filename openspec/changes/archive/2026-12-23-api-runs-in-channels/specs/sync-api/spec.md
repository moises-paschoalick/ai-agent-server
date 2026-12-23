# Spec Delta

## ADDED Requirements

### Requirement: Lista do playground sem as chamadas de programas
`GET /playground/messages` SHALL listar só as runs de origem `playground` (capability `api-runs`): um `POST /chat` feito com outra chave aceita é de origem `api` e fica fora dessa lista. As runs antigas sem origem, com `metadata.source` `playground`, continuam na lista.

#### Scenario: Envio do playground e chamada de um programa
- **WHEN** houve um envio no playground e um `POST /chat` de um programa com uma chave de `AGENT_API_KEYS`
- **THEN** `GET /playground/messages` lista só o envio do playground, e as duas runs têm `metadata.source` `playground`

### Requirement: Run do /chat reconhecida pela entrada
As regras que tratam à parte as runs do `POST /chat` (não bloqueiam a thread, não contam como run ativa do /v1, são paradas pelo chat) SHALL valer para as runs criadas pelo `POST /chat`, e não para uma run do /v1 que traga `metadata.source` `playground` no pedido.

#### Scenario: Run do /v1 com o metadata do playground
- **WHEN** um programa cria uma run pelo `/v1` com `metadata` `{"source":"playground"}` e ela fica em `requires_action`
- **THEN** um `POST /chat` na thread responde 400, como numa run ativa do /v1
