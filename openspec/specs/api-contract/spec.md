# api-contract Specification

## Purpose

Garantir que as respostas do `/v1` têm o mesmo formato da OpenAI Assistants API, campo a campo, para que clientes escritos para a OpenAI funcionem trocando só base URL, chave e `assistant_id`. O contrato fica em fixtures versionadas no repositório e é verificado pelo `./gradlew test`.

## Requirements

### Requirement: Fixtures de contrato versionadas
O repositório SHALL ter uma fixture de contrato para cada objeto do `/v1`: `assistant`, `assistant.deleted`, `thread`, `thread.deleted`, `thread.message`, `thread.run` (nos status `queued`, `requires_action`, `completed`, `failed`, `incomplete`, `cancelled` e `expired`), `list` e erro. Cada fixture declara os campos do objeto e, para cada campo, o tipo esperado, se pode ser `null` e, para ids, o prefixo.

#### Scenario: Fixture para cada objeto
- **WHEN** os testes de contrato rodam
- **THEN** cada objeto e cada status de run listados têm uma fixture usada por pelo menos um teste

### Requirement: Resposta conforme a fixture
Toda resposta do `/v1` coberta por fixture SHALL ter exatamente o conjunto de campos da fixture, sem campo faltando nem campo extra, com o tipo JSON declarado. Um campo só pode ser `null` quando a fixture permite. Os objetos aninhados (`required_action`, `last_error`, `usage`, `incomplete_details`, `content[].text`, `tools[].function`) são validados da mesma forma.

#### Scenario: Campo faltando
- **WHEN** uma resposta deixa de trazer um campo da fixture
- **THEN** o teste de contrato falha nomeando o caminho do campo

#### Scenario: Tipo errado
- **WHEN** `created_at` vem como string em vez de número
- **THEN** o teste de contrato falha nomeando o campo e os tipos esperado e recebido

### Requirement: Ids no formato da OpenAI
Os ids SHALL ter o prefixo do objeto seguido de 24 caracteres alfanuméricos: `asst_`, `thread_`, `msg_`, `run_`. Os ids de tool call começam com `call_`. `first_id` e `last_id` de uma lista são ids dos itens retornados.

#### Scenario: Id de run
- **WHEN** uma run é criada
- **THEN** o `id` casa `^run_[A-Za-z0-9]{24}$` e o `thread_id` casa `^thread_[A-Za-z0-9]{24}$`

### Requirement: Argumentos de tool como string JSON
Em `required_action.submit_tool_outputs.tool_calls[].function.arguments`, o valor SHALL ser uma string que contém um objeto JSON válido, nunca um objeto.

#### Scenario: Run em requires_action
- **WHEN** a run para em `requires_action` com `get_order_status`
- **THEN** `function.arguments` é uma string e o seu conteúdo é um objeto JSON com `order_id`

### Requirement: Erro no formato da OpenAI
Os erros do `/v1` SHALL ter o formato `{"error":{"message","type","param","code"}}`, com `message`, `type` e `code` como strings e `param` como string ou `null`.

#### Scenario: Recurso inexistente
- **WHEN** o cliente busca uma run que não existe
- **THEN** a resposta 404 confere com a fixture de erro
