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
- **WHEN** o cliente envia um assistant exportado com `id` `asst_original`, `object`, `created_at`, `tool_resources` preenchido e campos desconhecidos
- **THEN** a resposta é 200 com um `id` novo, diferente de `asst_original`, e `created_at` do servidor
- **AND** os campos conhecidos (nome, instruções, tools, metadata, temperatura) vêm como enviados

### Requirement: Modelo do assistant
O campo `model` SHALL ser obrigatório e resolvido pelas regras de modelo dos provedores; ausente → 400; provedor declarado sem chave → 400 com a mensagem `Provider '<id>' is not configured.`

#### Scenario: Sem model
- **WHEN** o cliente cria um assistant sem `model`
- **THEN** a resposta é 400 com `param` `model`

#### Scenario: Provedor inativo
- **WHEN** o cliente cria um assistant com `model` `offline:x` e o provedor `offline` está sem chave
- **THEN** a resposta é 400

### Requirement: Tools do assistant
`tools` SHALL aceitar itens `function` (`name`, `description`, `parameters`, `strict`) validados com as regras de nome e schema do catálogo `/tools` (erro → 400 citando o problema). Uma `function` com nome de system tool é uma declaração dessa system tool, e a definição do servidor prevalece. Tipos `code_interpreter`, `file_search` ou desconhecidos → 400 `Tool type '<tipo>' is not supported.`; `retrieval` é descartado. O assistant usa só as próprias tools, nunca o catálogo global.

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
O campo `tool_resources` do assistant SHALL ser sempre `{}`, porque `code_interpreter` e `file_search` não são suportados; valores enviados pelo cliente são ignorados.

#### Scenario: tool_resources enviado
- **WHEN** o cliente cria um assistant com `tool_resources` `{"code_interpreter":{"file_ids":[]}}`
- **THEN** a resposta traz `tool_resources` `{}`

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
