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

### Requirement: Modalidades de saída do modelo
Cada item da listagem SHALL ter `output_modalities`: a lista do que o modelo devolve (por exemplo `["text","image"]`), ou `null` quando não se sabe. A API usa só a resposta em texto, mesmo de um modelo que também gera imagem.

#### Scenario: Modelo que também gera imagem
- **WHEN** a descoberta do `openrouter` traz um modelo com saída `text` e `image`
- **THEN** o item tem `output_modalities` `["text","image"]`

#### Scenario: Modelo sem informação
- **WHEN** o modelo é só declarado na configuração, ou o provedor não informa a saída
- **THEN** o item tem `output_modalities` `null`

### Requirement: Suporte a tools do modelo
Cada item da listagem SHALL ter `supports_tools`: `true` ou `false` quando o provedor informa, ou `null` quando não se sabe.

#### Scenario: Modelo sem suporte
- **WHEN** a descoberta do `openrouter` traz um modelo sem `tools` nos parâmetros aceitos
- **THEN** o item tem `supports_tools` `false`

#### Scenario: Modelo declarado
- **WHEN** o modelo é só declarado na configuração
- **THEN** o item tem `supports_tools` `null`

### Requirement: Preço do modelo
Cada item da listagem SHALL ter `pricing`, com `input` e `output` em US$ por 1M tokens quando o provedor informa o preço, ou `null` quando não se sabe ou o preço é variável.

#### Scenario: Preço do OpenRouter
- **WHEN** o `openrouter` informa `pricing.prompt` `"0.0000003"` e `pricing.completion` `"0.0000025"`
- **THEN** o item tem `pricing` `{"input":0.3,"output":2.5}`

#### Scenario: Sem preço
- **WHEN** o modelo é só declarado, ou o provedor não informa o preço, ou informa um preço negativo
- **THEN** o item tem `pricing` `null`

### Requirement: Notas do modelo
Cada item de `GET /v1/models` SHALL ter `scores`, com `intelligence` (0 a 100) e `popularity` (posição no top semanal, começando em 1), cada um `null` quando não se sabe; `scores` é `null` quando o modelo não tem nenhum dos dois. Um alias SHALL ter as notas do modelo para o qual aponta.

#### Scenario: Modelo com notas
- **WHEN** a descoberta traz inteligência 65 e popularidade 3 para `openrouter:google/gemini-4-neon`
- **THEN** o item tem `scores` `{"intelligence":65,"popularity":3}`

#### Scenario: Modelo sem notas
- **WHEN** o modelo é só declarado, ou nenhuma fonte tem notas para ele
- **THEN** o item tem `scores` `null`

### Requirement: Informação das fontes na listagem
A resposta de `GET /v1/models` SHALL ter `scores_info` com as fontes das notas (nome e link), para o cliente dar o crédito; `null` quando nenhum item tem notas.

#### Scenario: Crédito
- **WHEN** algum modelo tem notas
- **THEN** a resposta tem `scores_info` com Artificial Analysis e OpenRouter, com os links

### Requirement: Modelos de áudio curados
`GET /models/audio` SHALL devolver os modelos de transcrição e de voz da lista curada, cada um com `id`, `recommended` e `note`, os recomendados primeiro.

#### Scenario: Lista de áudio
- **WHEN** o cliente pede os modelos de áudio
- **THEN** recebe `transcription` e `speech`, cada lista com os recomendados primeiro
