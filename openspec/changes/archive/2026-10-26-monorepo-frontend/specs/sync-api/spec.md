# Spec Delta

## ADDED Requirements

### Requirement: Lista de modelos
O sistema SHALL expor `GET /models` → lista de strings, sem duplicatas, nesta ordem:
1. o modelo padrão (`agent.llm.default`);
2. os aliases configurados;
3. os modelos declarados em `agent.llm.providers.<id>.models` de cada provedor ativo, no formato `<id>:<modelo>`.

Provedores sem chave não entram. Como as demais rotas, exige a API key.

#### Scenario: Padrão, alias e provedor
- **WHEN** o padrão é `openai:gpt-5.4-mini`, existe o alias `fast` e o provedor ativo `openai` declara `gpt-5.4-mini` e `gpt-5.4`
- **THEN** `GET /models` devolve `["openai:gpt-5.4-mini","fast","openai:gpt-5.4"]`

#### Scenario: Provedor inativo
- **WHEN** o provedor `anthropic` declara modelos mas está sem chave
- **THEN** nenhum modelo `anthropic:` aparece na lista
