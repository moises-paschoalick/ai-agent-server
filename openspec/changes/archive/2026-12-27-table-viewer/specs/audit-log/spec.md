## ADDED Requirements

### Requirement: Eventos de leitura no visualizador de tabelas
Cada leitura de dados pelo visualizador de tabelas (linhas, contagem e editor SQL) SHALL gerar um evento `db_query` com a data, o hash da chave, a duração em `latency_ms`, o resultado (`success` ou `error`) e, no `detail`, a conexão, o tipo da leitura (`rows`, `count` ou `query`), o schema e a tabela (quando houver) e o número de linhas devolvidas. A navegação pelo catálogo não gera evento.

#### Scenario: Linhas lidas
- **WHEN** o cliente pede uma página de 50 linhas de `public.pedidos`
- **THEN** existe um evento `db_query` com a conexão, o tipo `rows`, o schema `public`, a tabela `pedidos` e 50 linhas

#### Scenario: Consulta com erro
- **WHEN** um SELECT do editor falha por tempo esgotado
- **THEN** existe um evento `db_query` do tipo `query` com o resultado `error`

### Requirement: Dados que o evento db_query não guarda
O evento `db_query` SHALL NOT conter o conteúdo das linhas, os valores dos filtros nem o texto do SQL, que podem trazer dados pessoais.

#### Scenario: Filtro por CPF
- **WHEN** o cliente filtra `cpf` `eq` `123.456.789-00` ou envia um SELECT com esse CPF no WHERE
- **THEN** nenhum evento de auditoria contém `123.456.789-00`
