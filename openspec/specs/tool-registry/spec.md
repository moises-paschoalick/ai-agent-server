# tool-registry Specification

## Purpose

Mantém o catálogo de tools que o modelo de linguagem pode chamar: tools dinâmicas, que o cliente cadastra e executa, e system tools, que o servidor executa. O catálogo é persistido e entrega ao modelo o schema completo de cada tool.

## Requirements

### Requirement: Listagem do catálogo
O sistema SHALL responder a `GET /tools` com 200 e a lista de todas as tools, dinâmicas e de sistema, cada uma com `name`, `description`, `parameters`, `strict` e `kind` (`dynamic` ou `system`).

#### Scenario: Catálogo inicial
- **WHEN** a aplicação sobe pela primeira vez, sem catálogo salvo, e o cliente envia `GET /tools`
- **THEN** a resposta contém `get_weather`, `get_order_status` e `list_orders` com `kind` `dynamic`
- **AND** contém `get_current_datetime` com `kind` `system`

### Requirement: Consulta de uma tool
O sistema SHALL responder a `GET /tools/{name}` com 200 e a tool, ou 404 `not_found` quando o nome não existir.

#### Scenario: Tool inexistente
- **WHEN** o cliente envia `GET /tools/nao_existe`
- **THEN** a resposta é 404 com `code` `not_found`

### Requirement: Criação de tool dinâmica
O sistema SHALL criar uma tool dinâmica em `POST /tools` com `name`, `description` opcional, `parameters` opcional (JSON Schema de objeto; ausente equivale a objeto sem propriedades) e `strict` opcional (padrão `false`), respondendo 201 com a tool criada e `kind` `dynamic`.

#### Scenario: Tool com enum, aninhamento e nulo
- **WHEN** o cliente cria uma tool cujo `parameters` tem uma propriedade com `enum`, um objeto aninhado, um array de objetos e uma propriedade com tipo `["string","null"]`
- **THEN** a resposta é 201
- **AND** `GET /tools/{name}` devolve `parameters` idêntico ao enviado

#### Scenario: Sem parameters
- **WHEN** o cliente cria `{"name":"ping"}`
- **THEN** a resposta é 201 com `parameters` igual a `{"type":"object","properties":{}}`

### Requirement: Nome de tool
O nome SHALL ter de 1 a 64 caracteres entre letras, dígitos, `_` e `-`, e ser único no catálogo. Nome inválido responde 400 `invalid_request`; nome já usado por outra tool, dinâmica ou de sistema, responde 409 `conflict`.

#### Scenario: Nome repetido
- **WHEN** o cliente cria `get_weather` já existindo `get_weather`
- **THEN** a resposta é 409 com `code` `conflict`

#### Scenario: Nome de system tool
- **WHEN** o cliente cria `get_current_datetime`
- **THEN** a resposta é 409 com `code` `conflict`

#### Scenario: Nome inválido
- **WHEN** o cliente cria uma tool com nome `get weather!`
- **THEN** a resposta é 400 com `code` `invalid_request`

### Requirement: Validação do schema
O sistema SHALL recusar com 400 `invalid_request`, citando o caminho do problema, um `parameters` cujo tipo raiz não seja `object`, que use um `type` fora de `string`, `integer`, `number`, `boolean`, `array`, `object` e `null`, que tenha `properties` que não seja objeto, `enum` que não seja lista não vazia, ou `required` citando propriedade inexistente. Palavras-chave desconhecidas são aceitas e preservadas.

#### Scenario: Tipo desconhecido
- **WHEN** o cliente cria uma tool com uma propriedade `{"type":"date"}`
- **THEN** a resposta é 400 com `code` `invalid_request` e a mensagem cita a propriedade

#### Scenario: Required inexistente
- **WHEN** o cliente cria uma tool com `required: ["city"]` sem a propriedade `city`
- **THEN** a resposta é 400 com `code` `invalid_request`

#### Scenario: Palavra-chave desconhecida
- **WHEN** o cliente cria uma tool com uma propriedade `{"type":"string","format":"date-time"}`
- **THEN** a resposta é 201 e `format` é preservado

### Requirement: Atualização de tool dinâmica
O sistema SHALL substituir a definição em `PUT /tools/{name}` com as mesmas validações da criação, respondendo 200; o `name` do corpo, se presente, MUST ser igual ao da URL (senão 400). Tool inexistente responde 404; system tool responde 409.

#### Scenario: Atualizar descrição e schema
- **WHEN** o cliente envia `PUT /tools/get_weather` com nova descrição e novo `parameters`
- **THEN** a resposta é 200 e `GET /tools/get_weather` devolve a nova definição

#### Scenario: Renomear pelo corpo
- **WHEN** o cliente envia `PUT /tools/get_weather` com `name` `get_clima`
- **THEN** a resposta é 400 com `code` `invalid_request`

#### Scenario: Atualizar system tool
- **WHEN** o cliente envia `PUT /tools/get_current_datetime`
- **THEN** a resposta é 409 com `code` `conflict`

### Requirement: Remoção de tool dinâmica
O sistema SHALL remover a tool em `DELETE /tools/{name}` respondendo 200 `{"message":"Tool deleted"}`; tool inexistente responde 404 e system tool responde 409.

#### Scenario: Remover
- **WHEN** o cliente envia `DELETE /tools/list_orders`
- **THEN** a resposta é 200 e `GET /tools/list_orders` passa a responder 404

#### Scenario: Remover system tool
- **WHEN** o cliente envia `DELETE /tools/get_current_datetime`
- **THEN** a resposta é 409 com `code` `conflict`

### Requirement: Persistência do catálogo
O sistema SHALL persistir as tools dinâmicas em `<agent.data-dir>/tools.json` a cada criação, atualização ou remoção, de forma que um processo interrompido no meio da escrita nunca deixe o arquivo truncado. Na subida, carrega o arquivo; se ele não existir, cria a partir do catálogo inicial.

#### Scenario: Reinício preserva as tools
- **WHEN** o cliente cria uma tool e a aplicação é reiniciada
- **THEN** `GET /tools` ainda contém a tool criada

#### Scenario: Remoção do seed persiste
- **WHEN** o cliente remove `get_weather` e a aplicação é reiniciada
- **THEN** `get_weather` não volta a aparecer

### Requirement: Arquivo de catálogo inválido
Se `tools.json` estiver ilegível na subida, o sistema SHALL registrar erro, iniciar com o catálogo dinâmico vazio e, antes da primeira escrita, preservar o arquivo original renomeando-o para `tools.json.invalid-<epoch>`.

#### Scenario: Arquivo corrompido
- **WHEN** a aplicação sobe com `tools.json` contendo JSON inválido
- **THEN** a aplicação sobe e `GET /tools` lista só as system tools
- **AND** após a primeira criação de tool, o conteúdo original existe em `tools.json.invalid-<epoch>`

### Requirement: System tool de data e hora
O sistema SHALL oferecer a system tool `get_current_datetime`, sem parâmetros, que devolve a data e hora atuais no fuso `agent.timezone` (padrão `America/Sao_Paulo`) no formato ISO 8601 com offset, por exemplo `2026-10-25T14:05:00-03:00`.

#### Scenario: Execução no fuso configurado
- **WHEN** a system tool é executada às 17:05 UTC de 25/10/2026 com o fuso `America/Sao_Paulo`
- **THEN** o resultado é `2026-10-25T14:05:00-03:00`

### Requirement: Schema completo entregue ao modelo
A especificação de tool enviada ao modelo SHALL preservar, em todos os níveis, tipos, descrições, `enum`, `required`, `items` de arrays, objetos aninhados, `additionalProperties` e tipos que aceitam nulo; construções não reconhecidas são enviadas como o fragmento original.

#### Scenario: list_orders
- **WHEN** o catálogo é convertido para envio ao modelo
- **THEN** `list_orders` chega com `start_time` e `end_time` obrigatórios e `status` aceitando string do enum ou nulo
