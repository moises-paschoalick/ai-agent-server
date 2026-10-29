# Spec Delta

## ADDED Requirements

### Requirement: Resposta do modelo em streaming
Os tipos de provedor `openai-compatible`, `anthropic` e `gemini` SHALL responder em streaming quando o servidor pede, com:
- os mesmos parâmetros da chamada sem streaming (temperatura, `top_p`, tokens máximos, uma tool por vez);
- a mesma resolução de `model`;
- a mesma tradução de erros (timeout, rate limit, erro do provedor).

O texto chega em pedaços, e as tool calls, completas, no fim.

#### Scenario: Mesmo resultado
- **WHEN** a mesma conversa é enviada com e sem streaming a um provedor de cada tipo
- **THEN** as duas respostas usam o mesmo modelo e os mesmos parâmetros, e a versão em streaming entrega o texto em um ou mais pedaços

#### Scenario: Rate limit no streaming
- **WHEN** o provedor responde 429 numa chamada em streaming
- **THEN** o erro é traduzido como na chamada sem streaming (`rate_limit_exceeded`)
