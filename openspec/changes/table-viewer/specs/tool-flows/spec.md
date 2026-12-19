## ADDED Requirements

### Requirement: Provedor da conexão Postgres
Uma conexão `postgres` SHALL aceitar `provider`, `postgres` (padrão) ou `supabase`, devolvido na leitura e usado só pela tela, sem mudar como o servidor conecta. Conexões gravadas antes do campo são lidas como `postgres`. Outro valor responde 400.

#### Scenario: Conexão Supabase
- **WHEN** o cliente cria uma conexão `postgres` com `provider` `supabase`
- **THEN** `GET /flow-connections/{id}` devolve `provider` `supabase`, e o nó Postgres a usa como qualquer outra

#### Scenario: Conexão antiga
- **WHEN** o cliente lê uma conexão gravada antes desta change
- **THEN** a resposta traz `provider` `postgres` e `transaction_pooler` falso

### Requirement: Conexão atrás de pooler em modo transação
Uma conexão `postgres` SHALL aceitar `transaction_pooler` (padrão falso). Ligado, o servidor SHALL conectar sem prepared statements no servidor do banco, para que consultas repetidas funcionem atrás do transaction pooler do Supabase (porta 6543) ou de um PgBouncer em modo transação. Vale para o teste da conexão, os nós Postgres e o visualizador de tabelas.

#### Scenario: Consulta repetida no pooler
- **WHEN** um nó Postgres com uma conexão `transaction_pooler` executa a mesma consulta 10 vezes seguidas
- **THEN** todas as execuções terminam com sucesso, sem erro de prepared statement inexistente
