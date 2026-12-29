# Spec Delta

## MODIFIED Requirements

### Requirement: Criação de assistant
O sistema SHALL criar um assistant em `POST /v1/assistants` e responder 200 com o objeto `{"id","object":"assistant","created_at","name","description","model","instructions","tools","tool_resources","metadata","temperature","top_p","response_format"}`, em que `id` é `asst_` seguido de 24 caracteres alfanuméricos gerado pelo servidor e `created_at` é epoch em segundos. Campos opcionais ausentes saem como `null` (ou `[]`/`{}` para `tools`/`metadata`).

#### Scenario: Assistant mínimo
- **WHEN** o cliente envia `POST /v1/assistants` com `{"model":"stub:stub-model"}`
- **THEN** a resposta é 200 com `id` casando `^asst_[A-Za-z0-9]{24}$`, `object` `assistant`, `tools` `[]`, `tool_resources` `{}`, `metadata` `{}` e `name` `null`

#### Scenario: Export da OpenAI
- **WHEN** o cliente envia um assistant exportado com `id` `asst_original`, `object`, `created_at`, `tool_resources` de `code_interpreter` e campos desconhecidos
- **THEN** a resposta é 200 com um `id` novo, diferente de `asst_original`, e `created_at` do servidor
- **AND** os campos conhecidos (nome, instruções, tools, metadata, temperatura) vêm como enviados

#### Scenario: Export com vector store da OpenAI
- **WHEN** o assistant exportado traz `tool_resources.file_search.vector_store_ids` com um id que não existe neste servidor
- **THEN** a resposta é 400 com `param` `tool_resources.file_search.vector_store_ids` e a mensagem cita o id

### Requirement: Tools do assistant
`tools` SHALL aceitar itens `function` (`name`, `description`, `parameters`, `strict`) validados com as regras de nome e schema do catálogo `/tools` (erro → 400 citando o problema). Uma `function` com nome de system tool é uma declaração dessa system tool, e a definição do servidor prevalece. `file_search` é aceito. Tipos `code_interpreter` ou desconhecidos → 400 `Tool type '<tipo>' is not supported.`; `retrieval` é descartado. O assistant usa só as próprias tools, nunca o catálogo global.

#### Scenario: Tool function válida
- **WHEN** o cliente cria um assistant com uma tool `function` `get_order_status` com `parameters` contendo `enum` e `["string","null"]`
- **THEN** a resposta é 200 e a tool volta com o schema idêntico

#### Scenario: Declaração de system tool
- **WHEN** o cliente cria um assistant com `{"type":"function","function":{"name":"calculate"}}`
- **THEN** a resposta é 200, a tool volta como enviada e, numa run, o modelo recebe a definição de `calculate` do servidor

#### Scenario: code_interpreter
- **WHEN** o cliente cria um assistant com `{"type":"code_interpreter"}`
- **THEN** a resposta é 400 com a mensagem `Tool type 'code_interpreter' is not supported.`

#### Scenario: retrieval
- **WHEN** o cliente cria um assistant com `{"type":"retrieval"}` e uma tool `function`
- **THEN** a resposta é 200 e `tools` contém só a tool `function`

#### Scenario: Schema inválido
- **WHEN** a tool `function` tem uma propriedade com `{"type":"date"}`
- **THEN** a resposta é 400 e a mensagem cita a propriedade

#### Scenario: file_search
- **WHEN** o cliente cria um assistant com `{"type":"file_search"}` e uma tool `function`
- **THEN** a resposta é 200 e `tools` contém as duas

#### Scenario: file_search repetido
- **WHEN** o cliente envia dois itens `{"type":"file_search"}`
- **THEN** a resposta é 400 com `param` `tools`

### Requirement: Recursos de tools do assistant
O campo `tool_resources` do assistant SHALL trazer `file_search.vector_store_ids` quando houver bases ligadas, e `{}` nos demais casos. Os ids SHALL existir no servidor, ser no máximo 10 e usar o mesmo modelo de embedding; senão, a resposta é 400 com `param` `tool_resources.file_search.vector_store_ids`. Valores de `code_interpreter` são ignorados, porque ele não é suportado.

#### Scenario: tool_resources enviado
- **WHEN** o cliente cria um assistant com `tool_resources` `{"code_interpreter":{"file_ids":[]}}`
- **THEN** a resposta traz `tool_resources` `{}`

#### Scenario: Base ligada
- **WHEN** o cliente cria um assistant com `file_search` e o id de uma base existente
- **THEN** a resposta e o `GET` seguinte trazem o id em `tool_resources.file_search.vector_store_ids`

#### Scenario: Modelos de embedding diferentes
- **WHEN** o cliente liga duas bases criadas com modelos de embedding diferentes
- **THEN** a resposta é 400 e a mensagem cita os dois modelos

#### Scenario: Armazenamento em memória
- **WHEN** o servidor usa `AGENT_STORE=memory` e o cliente envia `vector_store_ids` preenchido
- **THEN** a resposta é 400 com `code` `knowledge_unavailable`

#### Scenario: Desligar as bases
- **WHEN** o cliente atualiza o assistant com `{"tool_resources":{"file_search":{"vector_store_ids":[]}}}`
- **THEN** `tool_resources` volta `{}` e os outros campos não mudam

## ADDED Requirements

### Requirement: Opções do file_search
A tool `file_search` SHALL aceitar `file_search.max_num_results` (1 a 50) e `file_search.ranking_options.score_threshold` (0 a 1), que limitam a busca do assistant e voltam como enviados. Valor fora da faixa SHALL responder 400. `ranking_options.ranker` é aceito e não tem efeito.

#### Scenario: Nota mínima
- **WHEN** o assistant tem `score_threshold` 0.6 e a busca encontra trechos com notas 0.8 e 0.4
- **THEN** o modelo recebe só o trecho de nota 0.8

### Requirement: Limite de trechos ao ligar bases
Ligar uma base SHALL responder 400 com `param` `tool_resources.file_search.vector_store_ids` quando a soma de trechos das bases passa do limite por assistant. Manter ou tirar bases SHALL ser aceito mesmo acima do limite.

#### Scenario: Base acima do limite de trechos
- **WHEN** o assistant usa bases que somam 25.000 trechos e o cliente liga outra de 18.000, com o limite de 40.000
- **THEN** a resposta é 400, a mensagem cita 43.000 e 40.000, e o assistant não muda

#### Scenario: Edição de assistant acima do limite
- **WHEN** as bases do assistant cresceram para 40.300 trechos e o cliente altera só `instructions`
- **THEN** a resposta é 200 e as bases continuam ligadas

### Requirement: file_search na run
Uma run que traz `tools` SHALL buscar nas bases do assistant só quando a lista inclui `file_search`. Sem `tools` na run, vale o do assistant.

#### Scenario: Run sem a busca
- **WHEN** o assistant tem bases e a run envia `tools` só com uma `function`
- **THEN** o modelo não recebe `search_knowledge` nessa run
