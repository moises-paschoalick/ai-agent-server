# tool-registry Specification

## Purpose

Mantém o catálogo de tools que o modelo de linguagem pode chamar: tools dinâmicas, que o cliente cadastra e executa, e system tools, que o servidor executa. O catálogo é persistido e entrega ao modelo o schema completo de cada tool.

## Requirements

### Requirement: Listagem do catálogo
O sistema SHALL responder a `GET /tools` com 200 e a lista de todas as tools, dinâmicas, de sistema, internas ativas e de fluxos publicados, cada uma com `name`, `description`, `parameters`, `strict` e `kind` (`dynamic`, `system`, `internal` ou `flow`). Uma tool de fluxo traz também `flow_id` e `flow_version`, com a descrição e os parâmetros do gatilho publicado.

#### Scenario: Catálogo inicial
- **WHEN** a aplicação sobe pela primeira vez, sem catálogo salvo, e o cliente envia `GET /tools`
- **THEN** a resposta contém `get_weather`, `get_order_status` e `list_orders` com `kind` `dynamic`
- **AND** contém `get_current_datetime`, `calculate`, `date_calc` e `convert_timezone` com `kind` `system`

#### Scenario: Ferramenta interna ativa
- **WHEN** `AGENT_IMAGE_MODEL` está preenchido e o cliente envia `GET /tools`
- **THEN** a resposta contém `generate_image` com `kind` `internal`

#### Scenario: Ferramenta interna inativa
- **WHEN** `AGENT_IMAGE_MODEL` está vazio e o cliente envia `GET /tools`
- **THEN** a resposta não contém `generate_image`

#### Scenario: Fluxo publicado
- **WHEN** o fluxo da tool `consultar_pedido` está publicado na versão 2 e o cliente envia `GET /tools`
- **THEN** a resposta contém `consultar_pedido` com `kind` `flow`, o `flow_id` do fluxo e `flow_version` 2

#### Scenario: Fluxo só em rascunho
- **WHEN** um fluxo nunca foi publicado ou foi despublicado
- **THEN** a tool do gatilho dele não aparece em `GET /tools`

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
O nome SHALL ter de 1 a 64 caracteres entre letras, dígitos, `_` e `-`, e ser único no catálogo. Nome inválido responde 400 `invalid_request`; nome já usado por outra tool, dinâmica, de sistema ou de fluxo publicado, ou reservado para uma ferramenta interna (mesmo inativa), responde 409 `conflict`.

#### Scenario: Nome repetido
- **WHEN** o cliente cria `get_weather` já existindo `get_weather`
- **THEN** a resposta é 409 com `code` `conflict`

#### Scenario: Nome de system tool
- **WHEN** o cliente cria `get_current_datetime`
- **THEN** a resposta é 409 com `code` `conflict`

#### Scenario: Nome de ferramenta interna
- **WHEN** o cliente cria `generate_image`, com `AGENT_IMAGE_MODEL` preenchido ou vazio
- **THEN** a resposta é 409 com `code` `conflict`

#### Scenario: Nome de fluxo publicado
- **WHEN** o cliente cria a tool dinâmica `consultar_pedido` e existe um fluxo publicado com esse nome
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

### Requirement: System tool de cálculo
O sistema SHALL oferecer a system tool `calculate` com o parâmetro obrigatório `expression`, que avalia só aritmética: `+ - * / ^` (`^` associativo à direita), parênteses, sinal, decimais com ponto e as funções `round(x[, n])`, `floor`, `ceil`, `abs`, `sqrt`, `min` e `max`. O resultado é texto decimal sem notação científica, com até 16 dígitos significativos. Sintaxe inválida, divisão por zero, raiz de negativo ou mais de 500 caracteres viram `Error: <motivo>`.

#### Scenario: Conta com função
- **WHEN** a tool é executada com `round((1250*0.15)+32, 2)`
- **THEN** o resultado é `219.5`

#### Scenario: Precedência
- **WHEN** a tool é executada com `2+3*2^3^2`
- **THEN** o resultado é `1538`

#### Scenario: Divisão por zero
- **WHEN** a tool é executada com `1/0`
- **THEN** o resultado começa com `Error:`

#### Scenario: Texto que não é aritmética
- **WHEN** a tool é executada com `java.lang.System.exit(0)`
- **THEN** o resultado começa com `Error:` e nada é executado

### Requirement: System tool de datas
O sistema SHALL oferecer a system tool `date_calc`, que devolve `{"result", "weekday"}`:
- `add`: `date` (vazio = hoje em `agent.timezone`) + `amount` em `days`, `weeks`, `months`, `years` ou `business_days` → data ISO e dia da semana em inglês minúsculo;
- `diff`: de `start` a `end` em `days`, `weeks`, `months` ou `business_days` → inteiro (negativo se `end` vem antes), `weekday` null;
- `holidays` `BR` (padrão) ou `none` decide se os feriados nacionais contam como dia não útil.

#### Scenario: Dias úteis com Natal
- **WHEN** a tool executa `add` de 5 `business_days` a partir de `2026-12-18`
- **THEN** o resultado é `{"result":"2026-12-28","weekday":"monday"}`

#### Scenario: Diferença em dias
- **WHEN** a tool executa `diff` em `days` de `2026-10-27` a `2026-12-25`
- **THEN** o resultado é `{"result":59,"weekday":null}`

#### Scenario: Sexta-feira Santa
- **WHEN** a tool executa `add` de 1 `business_days` a partir de `2027-03-25` (quinta-feira)
- **THEN** o resultado é `2027-03-29`, pulando a Sexta-feira Santa de 26/03/2027 e o fim de semana

#### Scenario: Fim de mês
- **WHEN** a tool executa `add` de 1 `months` a partir de `2027-01-31`
- **THEN** o resultado é `2027-02-28`

#### Scenario: Data inválida
- **WHEN** `date` é `31/12/2026`
- **THEN** o resultado começa com `Error:` e cita o formato esperado `YYYY-MM-DD`

### Requirement: System tool de fuso horário
O sistema SHALL oferecer a system tool `convert_timezone` com `to` obrigatório (fuso IANA) e `datetime` e `from` opcionais. `datetime` vazio é o instante atual. Sem offset, `datetime` é interpretado em `from` (padrão `agent.timezone`); com offset, `from` é ignorado. O resultado é o instante no fuso `to` em ISO 8601 com offset, sem frações de segundo. Fuso ou data inválidos viram `Error: <motivo>`.

#### Scenario: São Paulo para Lisboa
- **WHEN** a tool converte `2026-10-27T15:00:00` de `America/Sao_Paulo` para `Europe/Lisbon`
- **THEN** o resultado é `2026-10-27T18:00:00Z`

#### Scenario: Com offset
- **WHEN** `datetime` é `2026-07-01T12:00:00+02:00`, `from` é `Asia/Tokyo` e `to` é `America/Sao_Paulo`
- **THEN** o resultado é `2026-07-01T07:00:00-03:00`

#### Scenario: Fuso inválido
- **WHEN** `to` é `Mars/Base`
- **THEN** o resultado começa com `Error:` e cita `Mars/Base`

### Requirement: System tools habilitadas por execução
Com `agent.tools.system-mode` `all` (padrão), toda execução SHALL receber todas as system tools. Com `declared`, uma execução com assistant (run do `/v1` ou `POST /chat` com `assistant_id`) recebe só as system tools que o assistant (ou a run, quando ela traz `tools`) declara; uma execução sem assistant recebe todas. Outro valor impede a aplicação de subir, com mensagem que cita a propriedade.

#### Scenario: Modo all
- **WHEN** o modo é `all` e um assistant sem declarações é usado numa run
- **THEN** o modelo recebe as quatro system tools

#### Scenario: Modo declared
- **WHEN** o modo é `declared` e o assistant declara só `calculate`
- **THEN** o modelo recebe `calculate` e as tools `function` do assistant, e não recebe `get_current_datetime`, `date_calc` nem `convert_timezone`

#### Scenario: Sync sem assistant
- **WHEN** o modo é `declared` e o cliente envia `POST /chat` sem `assistant_id`
- **THEN** o modelo recebe as quatro system tools

#### Scenario: Valor inválido
- **WHEN** a aplicação sobe com `agent.tools.system-mode=some`
- **THEN** a subida falha com mensagem que cita `agent.tools.system-mode`

### Requirement: Geração de tool pelo modelo
O sistema SHALL responder a `POST /tools/generate` com `description` (obrigatória, até 2.000 caracteres) e `model` opcional com 200 e `{name, description, parameters}`, gerados pelo modelo a partir da descrição. A geração não grava nada no catálogo nem cria conversa. `model` vazio ou ausente usa o modelo global do chat (`GET /model`).

#### Scenario: Tool gerada
- **WHEN** o cliente envia `POST /tools/generate {"description":"consulta o status de um pedido pelo número"}` e o modelo responde um objeto JSON com `name` `get_order_status` e `parameters` com `order_id` obrigatório
- **THEN** a resposta é 200 com esse `name`, a `description` e os `parameters`
- **AND** `GET /tools` continua igual ao de antes da chamada

#### Scenario: Modelo informado
- **WHEN** o cliente envia `model` com um modelo configurado
- **THEN** a chamada ao LLM usa esse modelo

#### Scenario: Sem modelo
- **WHEN** o cliente não envia `model`
- **THEN** a chamada ao LLM usa o modelo global do chat

#### Scenario: Resposta com cerca de código
- **WHEN** o modelo responde o objeto JSON dentro de ` ```json ... ``` `
- **THEN** a resposta é 200 com a tool extraída

### Requirement: Entrada da geração de tool
O sistema SHALL responder 400 `invalid_request` em `POST /tools/generate`, sem chamar o LLM, quando `description` estiver ausente, vazia ou com mais de 2.000 caracteres, ou quando `model` não resolver para um provedor ativo.

#### Scenario: Sem descrição
- **WHEN** o cliente envia `POST /tools/generate {"description":"  "}`
- **THEN** a resposta é 400 com `code` `invalid_request`
- **AND** o LLM não é chamado

#### Scenario: Provedor inativo
- **WHEN** o cliente envia `model` de um provedor declarado sem chave configurada, como `offline:x`
- **THEN** a resposta é 400
- **AND** o LLM não é chamado

### Requirement: Validação da tool gerada
O sistema SHALL validar a resposta do modelo com as regras do catálogo: objeto JSON, nome válido, nome diferente do de uma system tool e `parameters` aceito pela validação de schema, com `type` `object` na raiz. Se a resposta não for válida, o sistema SHALL chamar o modelo mais uma vez com o motivo; se a segunda resposta também não for válida, SHALL responder 502 `server_error` com o motivo. Falhas do LLM seguem o mapeamento do `/chat` (502, 504 `timeout`, 429 `rate_limit_exceeded`).

#### Scenario: Segunda tentativa corrige
- **WHEN** o modelo responde primeiro um texto sem JSON e depois um objeto válido
- **THEN** a resposta é 200 com a tool da segunda resposta
- **AND** a segunda chamada ao modelo inclui o motivo da falha

#### Scenario: Duas respostas inválidas
- **WHEN** o modelo responde duas vezes um `parameters` com `type` `banana`
- **THEN** a resposta é 502 com `code` `server_error` e o motivo na mensagem
- **AND** o modelo foi chamado exatamente duas vezes

#### Scenario: Nome de system tool
- **WHEN** o modelo responde duas vezes uma tool chamada `calculate`
- **THEN** a resposta é 502 com `code` `server_error`

### Requirement: Ferramenta interna não é editável
`PUT /tools/{name}` e `DELETE /tools/{name}` de uma ferramenta interna SHALL responder 409 `conflict`, como para as system tools.

#### Scenario: Remover generate_image
- **WHEN** `AGENT_IMAGE_MODEL` está preenchido e o cliente envia `DELETE /tools/generate_image`
- **THEN** a resposta é 409 com `code` `conflict` e `generate_image` continua no catálogo

### Requirement: Tool de fluxo não é editável pelo catálogo
`PUT /tools/{name}` e `DELETE /tools/{name}` de uma tool de fluxo SHALL responder 409 `conflict`, com uma mensagem que indica editar ou despublicar o fluxo em `/flows`.

#### Scenario: Apagar pelo catálogo
- **WHEN** o cliente envia `DELETE /tools/consultar_pedido` e essa tool é de um fluxo publicado
- **THEN** a resposta é 409 `conflict` e o fluxo continua publicado
