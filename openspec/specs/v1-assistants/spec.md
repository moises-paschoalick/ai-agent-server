# v1-assistants Specification

## Purpose

Cadastro de assistants compatível com a OpenAI Assistants API: configuração reutilizável (modelo, instruções, tools e parâmetros) que as runs do /v1 usam, aceitando o JSON exportado da OpenAI.

## Requirements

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

### Requirement: Modelo do assistant
O campo `model` SHALL ser obrigatório e resolvido pelas regras de modelo dos provedores; ausente → 400; provedor declarado sem chave → 400 com a mensagem `Provider '<id>' is not configured.`

#### Scenario: Sem model
- **WHEN** o cliente cria um assistant sem `model`
- **THEN** a resposta é 400 com `param` `model`

#### Scenario: Provedor inativo
- **WHEN** o cliente cria um assistant com `model` `offline:x` e o provedor `offline` está sem chave
- **THEN** a resposta é 400

### Requirement: Tools do assistant
`tools` SHALL aceitar itens `function` (`name`, `description`, `parameters`, `strict`), validados com as regras do catálogo `/tools` (erro → 400 citando o problema), `file_search` e `mcp`. Uma `function` com nome de system tool declara essa system tool, e a definição do servidor prevalece. Outros tipos → 400 `Tool type '<tipo>' is not supported.`; `retrieval` é descartado. O assistant usa só as próprias tools, nunca o catálogo global.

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

### Requirement: Validação de campos do assistant
O sistema SHALL responder 400 quando `temperature` estiver fora de 0 a 2, `top_p` fora de 0 a 1, ou `metadata` tiver mais de 16 chaves, chave com mais de 64 caracteres ou valor com mais de 512 caracteres. `response_format` diferente de `"auto"` ou `{"type":"text"}` é aceito, guardado e ignorado.

#### Scenario: Temperatura inválida
- **WHEN** o cliente cria um assistant com `temperature` 3
- **THEN** a resposta é 400 com `param` `temperature`

#### Scenario: response_format JSON
- **WHEN** o cliente cria um assistant com `response_format` `{"type":"json_object"}`
- **THEN** a resposta é 200 e o valor é devolvido como enviado

### Requirement: Consulta e listagem de assistants
O sistema SHALL responder `GET /v1/assistants/{id}` com o assistant ou 404 `No assistant found with id '<id>'.`, e `GET /v1/assistants` com a lista paginada no formato de lista do /v1, do mais novo para o mais antigo por padrão.

#### Scenario: Assistant inexistente
- **WHEN** o cliente envia `GET /v1/assistants/asst_nao_existe`
- **THEN** a resposta é 404 com a mensagem `No assistant found with id 'asst_nao_existe'.`

### Requirement: Atualização parcial de assistant
`POST /v1/assistants/{id}` SHALL alterar só os campos presentes no corpo, com as mesmas validações da criação, e responder 200 com o assistant atualizado; `id`, `object` e `created_at` não mudam.

#### Scenario: Trocar só as instruções
- **WHEN** o cliente envia `POST /v1/assistants/{id}` com `{"instructions":"Seja breve."}`
- **THEN** a resposta é 200 com as novas instruções e os demais campos inalterados

### Requirement: Remoção de assistant
`DELETE /v1/assistants/{id}` SHALL remover o assistant e responder `{"id":"<id>","object":"assistant.deleted","deleted":true}`; inexistente → 404.

#### Scenario: Remover
- **WHEN** o cliente remove um assistant existente
- **THEN** a resposta é 200 com `deleted` `true` e `GET /v1/assistants/{id}` passa a responder 404

### Requirement: Persistência de assistants
Com `agent.assistants.persist` verdadeiro (padrão), o sistema SHALL gravar os assistants em `<agent.data-dir>/assistants.json` a cada mudança, sem nunca deixar o arquivo truncado, e recarregá-los na subida; com `false`, os assistants ficam só em memória e nenhum arquivo é escrito.

#### Scenario: Reinício preserva
- **WHEN** um assistant é criado com persistência ligada e a aplicação reinicia
- **THEN** `GET /v1/assistants/{id}` ainda devolve o assistant

#### Scenario: Reinício preserva todos os campos
- **WHEN** um assistant é criado com nome, descrição, modelo, instructions, uma tool function com `parameters` aninhados, `metadata` com 16 chaves, `temperature`, `top_p` e `response_format` objeto, e a aplicação reinicia
- **THEN** `GET /v1/assistants/{id}` devolve exatamente os mesmos valores, inclusive `created_at`

#### Scenario: Reinício preserva a ordem
- **WHEN** três assistants são criados, a aplicação reinicia e o cliente envia `GET /v1/assistants`
- **THEN** a lista vem na mesma ordem de antes do reinício

#### Scenario: Persistência desligada
- **WHEN** um assistant é criado com `agent.assistants.persist=false`
- **THEN** nenhum `assistants.json` é criado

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

### Requirement: Chamadas paralelas de tools do assistant
O assistant SHALL ter o campo `parallel_tool_calls` (booleano), aceito em `POST /v1/assistants` e na atualização parcial e devolvido em todas as respostas do assistant. Ausente na criação, ou `null`, vale `true`. Um valor que não é booleano responde 400 com `param` `parallel_tool_calls`. O campo é uma extensão ao objeto da OpenAI, que o tem só na run; é o padrão das runs do assistant e vale para o `/chat` e para os canais.

#### Scenario: Padrão ligado
- **WHEN** o cliente cria um assistant sem `parallel_tool_calls`
- **THEN** a resposta traz `parallel_tool_calls` `true`

#### Scenario: Desligar
- **WHEN** o cliente envia `POST /v1/assistants/{id}` com `{"parallel_tool_calls": false}`
- **THEN** a resposta e o `GET` seguinte trazem `false`, e os outros campos não mudam

#### Scenario: Valor inválido
- **WHEN** o cliente envia `parallel_tool_calls` `"sim"`
- **THEN** a resposta é 400 com `param` `parallel_tool_calls`

### Requirement: Declaração de fluxo no assistant
Com fluxos ligados, uma `function` cujo nome é a tool publicada de um fluxo, ou o gatilho de um fluxo ainda não publicado, SHALL ser uma declaração desse fluxo. Ao criar ou atualizar o assistant, o servidor SHALL gravar a descrição e os argumentos do fluxo (do gatilho publicado, ou do rascunho quando nunca publicado) no lugar dos enviados, e a resposta SHALL trazer o que foi gravado.

#### Scenario: Declarar só pelo nome
- **WHEN** o cliente atualiza o assistant com `{"type":"function","function":{"name":"consultar_pedido"}}`, nome de um fluxo publicado
- **THEN** a resposta é 200 e a function volta com a descrição e os `parameters` do gatilho publicado

#### Scenario: Definição diferente da do fluxo
- **WHEN** o cliente envia `consultar_pedido` com outra descrição
- **THEN** a resposta traz a descrição do fluxo, e não a enviada

#### Scenario: Fluxos desligados
- **WHEN** `AGENT_FLOWS_ENABLED=false` e o cliente envia uma function com o nome de um fluxo
- **THEN** a function é gravada como enviada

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

### Requirement: Item mcp no assistant
Um item `mcp` SHALL ter `server_label` (`a-z`, `0-9` e `-`, até 24 caracteres, único no assistant), `server_id` de um servidor MCP existente e `allowed_tools`, uma lista de nomes das tools dele. O item SHALL voltar como enviado, sem URL nem credencial. Uma lista vazia ou ausente não oferece nenhuma tool.

#### Scenario: Ida e volta
- **WHEN** o cliente cria um assistant com um item `mcp` válido e reenvia as `tools` lidas
- **THEN** as duas respostas são 200, com o item igual

#### Scenario: Servidor inexistente
- **WHEN** `server_id` não existe
- **THEN** a resposta é 400 com `param` `tools[0].server_id`

#### Scenario: Credencial no item
- **WHEN** o item traz `server_url`, `headers` ou `authorization`
- **THEN** a resposta é 400, com a indicação de cadastrar o servidor em `/mcp-servers`

#### Scenario: allowed_tools ausente
- **WHEN** o item não traz `allowed_tools`
- **THEN** a resposta é 200, e o modelo não recebe nenhuma tool desse servidor

### Requirement: Nome das tools MCP
O modelo SHALL ver cada tool como `<server_label>__<tool>`. Salvar um assistant SHALL ser recusado com 400 quando uma tool marcada não existe no servidor e não estava marcada antes, está indisponível, passa de 64 caracteres com o rótulo ou tem o nome completo igual ao de outra tool do assistant.

#### Scenario: Mesma tool em dois servidores
- **WHEN** dois servidores publicam `search` e o assistant os usa com rótulos diferentes
- **THEN** o modelo recebe as duas, com nomes diferentes

#### Scenario: Tool que sumiu do serviço
- **WHEN** uma tool marcada deixou de existir na lista guardada e o cliente reenvia as `tools` do assistant
- **THEN** a resposta é 200, e a tool continua na configuração
