# Spec Delta

## MODIFIED Requirements

### Requirement: Configuração efetiva da run
A run SHALL usar `model`, `instructions`, `tools`, `temperature` e `top_p` da run ou, na falta, do assistant; `additional_instructions` vêm depois das instruções, separadas por uma linha em branco. Junto das tools entram as system tools habilitadas pelo modo (todas em `all`, só as declaradas em `declared`), nunca o catálogo global, e uma declaração de system tool não vira tool do cliente. `additional_messages` são gravadas na thread antes da execução.

#### Scenario: Instruções adicionais
- **WHEN** o assistant tem as instruções "Ajude com pedidos." e a run envia `additional_instructions` "Responda em uma frase."
- **THEN** o modelo recebe "Ajude com pedidos.\n\nResponda em uma frase." como mensagem de sistema

#### Scenario: Tools do assistant
- **WHEN** o assistant tem só a tool `get_order_status` e o catálogo global tem outras
- **THEN** o modelo recebe `get_order_status` e, no modo `all`, as system tools, e nenhuma tool do catálogo global

#### Scenario: System tool declarada
- **WHEN** o modo é `declared`, o assistant declara `calculate` e o modelo pede `calculate` com `2+2`
- **THEN** a run não passa por `requires_action`, o resultado `4` é gravado e a run segue até `completed`
