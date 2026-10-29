# Spec Delta

## ADDED Requirements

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

## MODIFIED Requirements

### Requirement: Listagem do catálogo
O sistema SHALL responder a `GET /tools` com 200 e a lista de todas as tools, dinâmicas e de sistema, cada uma com `name`, `description`, `parameters`, `strict` e `kind` (`dynamic` ou `system`).

#### Scenario: Catálogo inicial
- **WHEN** a aplicação sobe pela primeira vez, sem catálogo salvo, e o cliente envia `GET /tools`
- **THEN** a resposta contém `get_weather`, `get_order_status` e `list_orders` com `kind` `dynamic`
- **AND** contém `get_current_datetime`, `calculate`, `date_calc` e `convert_timezone` com `kind` `system`
