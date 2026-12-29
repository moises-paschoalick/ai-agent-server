# table-viewer Specification

## Purpose

Visualizador de tabelas só de leitura sobre as conexões Postgres dos fluxos, para o usuário ver schemas, estrutura e dados de um banco e testar um SELECT sem sair do Agent Server.

## Requirements

### Requirement: Catálogo da conexão
Para uma conexão `postgres`, o sistema SHALL responder:
- `GET /flow-connections/{id}/schemas` com os schemas visíveis ao usuário da conexão, sem `pg_catalog`, `information_schema` e os schemas `pg_toast` e `pg_temp_*`;
- `GET /flow-connections/{id}/schemas/{schema}/tables` com as tabelas, views e views materializadas, cada uma com `name`, `kind` e `estimated_rows`.

Conexão inexistente responde 404, e uma conexão `http` responde 400.

#### Scenario: Listar tabelas
- **WHEN** o cliente pede as tabelas do schema `public` de um banco com a tabela `pedidos` e a view `pedidos_abertos`
- **THEN** a resposta traz as duas, com `kind` `table` e `view` e a contagem estimada da tabela

#### Scenario: Conexão HTTP
- **WHEN** o cliente pede os schemas de uma conexão `http`
- **THEN** a resposta é 400 `invalid_request`, dizendo que só conexões Postgres têm tabelas

### Requirement: Estrutura da tabela
`GET /flow-connections/{id}/schemas/{schema}/tables/{table}` SHALL devolver:
- as colunas na ordem da tabela, com nome, tipo, se aceita nulo, valor padrão e se faz parte da chave primária;
- as chaves estrangeiras, com as colunas e a tabela e as colunas de destino;
- os índices, com nome, colunas e se são únicos.

#### Scenario: Chave estrangeira
- **WHEN** o cliente pede a estrutura de `pedidos`, cuja coluna `cliente_id` referencia `clientes.id`
- **THEN** a resposta lista essa chave estrangeira com a coluna de origem e o destino

### Requirement: Linhas da tabela
`POST /flow-connections/{id}/schemas/{schema}/tables/{table}/rows` SHALL devolver `columns` e `rows` de uma página, com `limit` (padrão 50, máximo 200), `offset`, `order_by`, `direction` (`asc` ou `desc`) e `has_more`. Sem `order_by`, a ordem é pela chave primária, quando a tabela tem uma.

#### Scenario: Segunda página
- **WHEN** o cliente pede `limit` 50 e `offset` 50 numa tabela com 120 linhas e chave primária `id`
- **THEN** a resposta traz as linhas 51 a 100 pela ordem de `id`, e `has_more` é verdadeiro

#### Scenario: Limite acima do máximo
- **WHEN** o cliente pede `limit` 500
- **THEN** a resposta é 400, citando o máximo de 200

### Requirement: Filtros das linhas
O corpo de `rows` SHALL aceitar `filters`, uma lista de `{column, op, value}` combinada com E. Os operadores são `eq`, `neq`, `lt`, `lte`, `gt`, `gte`, `contains` (trecho do valor como texto, sem diferenciar maiúsculas), `is_null` e `not_null`. O valor é enviado ao banco como parâmetro e tipado pelo tipo da coluna.

#### Scenario: Filtro por igualdade
- **WHEN** o cliente filtra `status` `eq` `pago`
- **THEN** só vêm as linhas com `status` igual a `pago`

#### Scenario: Valor com aspas
- **WHEN** o cliente filtra `nome` `eq` `x' OR '1'='1`
- **THEN** a consulta procura exatamente esse texto e não devolve as outras linhas

#### Scenario: Valor incompatível com a coluna
- **WHEN** o cliente filtra a coluna inteira `id` `eq` `abc`
- **THEN** a resposta é 400 com a mensagem do banco, sem a senha nem a URL de conexão

### Requirement: Nomes vindos do catálogo
Os schemas, tabelas e colunas usados na estrutura, nas linhas, nos filtros, na ordenação e na contagem SHALL existir no catálogo da conexão. Um nome desconhecido SHALL ser recusado antes de qualquer consulta aos dados, e os nomes aceitos vão citados com aspas duplas.

#### Scenario: Coluna inexistente
- **WHEN** o cliente ordena por `id; DROP TABLE pedidos`
- **THEN** a resposta é 404 `not_found` citando a coluna, e nenhuma consulta aos dados é feita

#### Scenario: Nome com maiúsculas
- **WHEN** a tabela se chama `Pedidos`, com maiúscula, e o cliente pede suas linhas
- **THEN** a consulta usa `"Pedidos"` e devolve as linhas dela

### Requirement: Contagem exata
`POST /flow-connections/{id}/schemas/{schema}/tables/{table}/count`, com os mesmos `filters` das linhas, SHALL devolver `count`, o número exato de linhas, sujeito ao mesmo `statement_timeout`.

#### Scenario: Contagem com filtro
- **WHEN** o cliente pede a contagem de `pedidos` com `status` `eq` `pago`
- **THEN** a resposta traz o número exato de pedidos pagos

#### Scenario: Contagem lenta
- **WHEN** a contagem passa do `statement_timeout`
- **THEN** a resposta é um erro que diz que o tempo acabou, e a tela continua com a estimativa

### Requirement: Editor de um comando
`POST /flow-connections/{id}/query` com `sql` SHALL executar um único comando que comece por `SELECT`, `WITH`, `TABLE`, `VALUES`, `EXPLAIN` ou `SHOW`. A resposta traz `columns`, `rows`, `duration_ms` e `truncated`, verdadeiro quando o resultado passou de `AGENT_FLOWS_POSTGRES_MAX_ROWS` e foi cortado. Comentários e espaços antes do comando são ignorados.

#### Scenario: SELECT com join
- **WHEN** o cliente envia um SELECT que junta `pedidos` e `clientes`
- **THEN** a resposta traz as colunas, as linhas e a duração

#### Scenario: Resultado cortado
- **WHEN** o SELECT devolveria 5 000 linhas com o limite em 1 000
- **THEN** a resposta traz 1 000 linhas e `truncated` verdadeiro

#### Scenario: Colunas com o mesmo nome
- **WHEN** o SELECT devolve duas colunas `id`, uma de `pedidos` e outra de `clientes`
- **THEN** a segunda vem como `id_2` em `columns` e nas linhas, sem sobrescrever a primeira

#### Scenario: Mais de um comando
- **WHEN** o cliente envia `SELECT 1; SELECT 2`
- **THEN** a resposta é 400 dizendo que só um comando é aceito, e nada vai ao banco

#### Scenario: Ponto e vírgula dentro de texto
- **WHEN** o cliente envia `SELECT 'a;b'` ou `SELECT 1;` com o ponto e vírgula só no final
- **THEN** o comando é aceito e executado

#### Scenario: Comando de escrita
- **WHEN** o cliente envia `DELETE FROM pedidos`
- **THEN** a resposta é 400 dizendo que só comandos de leitura são aceitos

### Requirement: Parâmetros no editor
Com `params`, um objeto nome → valor, os `:nome` do SQL do `POST /flow-connections/{id}/query` SHALL ir ao banco como parâmetros, como no nó Postgres. Um `:nome` sem valor é recusado com 400 antes de ir ao banco. Sem `params`, o SQL vai como está.

#### Scenario: SQL do nó com parâmetros
- **WHEN** o cliente envia `select id from pedidos where status = :status` com `params` `{"status": "x' OR '1'='1"}`
- **THEN** a resposta traz só os pedidos com esse status exato, porque o valor foi como parâmetro

#### Scenario: Parâmetro sem valor
- **WHEN** o SQL cita `:id` e `:status` e `params` só tem `id`
- **THEN** a resposta é 400 citando `:status`, e nada vai ao banco

### Requirement: Somente leitura
Toda consulta do visualizador SHALL rodar numa transação só de leitura, com o `statement_timeout` de `AGENT_FLOWS_POSTGRES_STATEMENT_TIMEOUT`, e falhar se tentar escrever, mesmo por uma CTE ou por uma função chamada no SELECT.

#### Scenario: Escrita escondida numa CTE
- **WHEN** o cliente envia `WITH x AS (DELETE FROM pedidos RETURNING *) SELECT * FROM x`
- **THEN** o banco recusa a escrita, a resposta é 400 com a mensagem do banco e nenhuma linha é apagada

#### Scenario: Consulta lenta
- **WHEN** o cliente envia `SELECT pg_sleep(60)` com o timeout de 5 s
- **THEN** a resposta é um erro de tempo esgotado em cerca de 5 s

### Requirement: Estado de sessão isolado
Uma configuração de sessão alterada por uma consulta do visualizador, como `set_config`, `search_path` ou o papel, SHALL NOT valer para as consultas seguintes do visualizador nem para os nós Postgres dos fluxos.

#### Scenario: set_config no editor
- **WHEN** o cliente executa `SELECT set_config('search_path', 'outro', false)` e depois um nó Postgres consulta `pedidos` sem schema
- **THEN** o nó continua lendo `public.pedidos`

### Requirement: Banco do servidor recusado
O visualizador SHALL recusar com 400, com o motivo, uma conexão que aponte para o banco do próprio Agent Server, como os nós fazem.

#### Scenario: Conexão para o banco do servidor
- **WHEN** o cliente pede os schemas de uma conexão com o host, a porta e o banco do `DATABASE_URL` do servidor
- **THEN** a resposta é 400, dizendo que o banco do Agent Server não pode ser usado

### Requirement: Valores nas linhas
As linhas SHALL vir como objetos JSON com o nome da coluna, no mesmo formato do nó Postgres: números, textos, booleanos, nulos, JSON e arrays nos tipos JSON correspondentes; datas, UUID e os demais tipos como texto. Um valor de texto ou binário acima de 10 000 caracteres SHALL vir cortado, com a coluna marcada em `truncated_cells`.

#### Scenario: Coluna jsonb
- **WHEN** uma linha tem a coluna `dados` do tipo `jsonb` com `{"a":1}`
- **THEN** a resposta traz `dados` como objeto JSON, não como texto

#### Scenario: Texto muito longo
- **WHEN** uma célula tem 50 000 caracteres
- **THEN** a resposta traz os primeiros 10 000, e `truncated_cells` cita a linha e a coluna

### Requirement: Segredos fora das respostas
As respostas e as mensagens de erro do visualizador SHALL NOT conter a senha da conexão nem a URL JDBC com credenciais.

#### Scenario: Senha errada
- **WHEN** a senha da conexão está errada e o cliente pede os schemas
- **THEN** a resposta diz que a autenticação falhou, sem a senha

### Requirement: Visualizador desligado com os fluxos
Com `AGENT_FLOWS_ENABLED=false`, as rotas do visualizador SHALL responder 404, como as demais de `/flow-connections`.

#### Scenario: Fluxos desligados
- **WHEN** `AGENT_FLOWS_ENABLED=false` e o cliente pede `GET /flow-connections/{id}/schemas`
- **THEN** a resposta é 404
