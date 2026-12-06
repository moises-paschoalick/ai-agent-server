# v1-models Specification

## Purpose

Lista, no contrato `/v1` e no formato da OpenAI, os modelos que um cliente pode usar no campo `model`: o padrão, os aliases, os favoritos configurados e os modelos descobertos nos provedores ativos.

## Requirements

### Requirement: Listagem de modelos no /v1
O sistema SHALL responder a `GET /v1/models` com 200 e `{"object":"list","data":[...]}`, sem paginação, com um objeto por modelo. Como as demais rotas `/v1`, exige a API key.

#### Scenario: Lista com provedor ativo
- **WHEN** o provedor `openrouter` está ativo e o cliente envia `GET /v1/models` com a API key
- **THEN** a resposta é 200 com `object` `list` e `data` contendo modelos cujo `id` começa com `openrouter:`

#### Scenario: Sem API key
- **WHEN** o cliente envia `GET /v1/models` sem a API key
- **THEN** a resposta é 401 no formato de erro da autenticação

### Requirement: Objeto de modelo
Cada item SHALL ter `id`, `object` `model`, `created` (segundos Unix, 0 quando desconhecido), `owned_by`, `display_name`, `context_window` e `favorite`. O `id` é um valor aceito no campo `model` (`<provedor>:<modelo>` ou nome de alias). `display_name` e `context_window` são `null` quando o provedor não informa.

#### Scenario: Modelo descoberto
- **WHEN** o provedor `openrouter` informa o modelo `google/gemini-3-flash-preview` com nome de exibição e janela de contexto
- **THEN** a lista tem um item com `id` `openrouter:google/gemini-3-flash-preview`, `owned_by` `openrouter`, `display_name` e `context_window` preenchidos e `favorite` `false`

#### Scenario: Id usável no campo model
- **WHEN** o cliente cria uma run com `model` igual a um `id` da lista
- **THEN** a chamada vai para o provedor e o modelo daquele item

### Requirement: Ordem e favoritos da lista
A lista SHALL vir nesta ordem, sem ids repetidos (vale a primeira ocorrência): o modelo padrão, os aliases em ordem alfabética, os modelos declarados em `agent.llm.providers.<id>.models` e os modelos descobertos, esses dois agrupados por provedor em ordem alfabética. O padrão, os aliases e os declarados têm `favorite` `true`.

#### Scenario: Favorito também descoberto
- **WHEN** o provedor ativo `openrouter` declara `google/gemini-3-flash-preview` e a descoberta também devolve esse modelo
- **THEN** o item aparece uma única vez, entre os favoritos, com `favorite` `true`

#### Scenario: Alias
- **WHEN** existe o alias `fast`
- **THEN** a lista tem o item `fast` logo depois do padrão, com `owned_by` `alias` e `favorite` `true`

### Requirement: Somente provedores ativos
Modelos declarados ou descobertos de provedores sem chave SHALL ficar fora da lista, e nenhuma consulta é feita a esses provedores.

#### Scenario: Provedor sem chave
- **WHEN** o provedor `anthropic` declara modelos e está sem chave
- **THEN** nenhum item tem `id` começando com `anthropic:`, e a API da Anthropic não é chamada
