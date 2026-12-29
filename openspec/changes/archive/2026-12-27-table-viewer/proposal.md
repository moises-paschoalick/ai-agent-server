# Proposal

## Why

Para montar a consulta de um nó Postgres, hoje o usuário precisa abrir outro programa (TablePro, DBeaver, o painel do Supabase) só para ver o nome das tabelas, das colunas e alguns dados. Depois de uma resposta estranha do assistant, conferir o que a tool leu também exige sair do Agent Server. As conexões Postgres dos fluxos já existem, cifradas e com proteções. Esta change usa essas conexões para mostrar as tabelas na própria tela, só para leitura, e facilita conectar um banco do Supabase. Ela entrega a feature 024 ([`docs/features/024-visualizador-de-tabelas.md`](../../../docs/features/024-visualizador-de-tabelas.md)).

## What Changes

- **API de navegação, só leitura**, pendurada nas conexões Postgres dos fluxos (`/flow-connections/{id}/...`):
  - **Catálogo:** listar schemas, as tabelas e views de cada schema (com a contagem estimada) e a estrutura de uma tabela (colunas com tipo, nulo, padrão, chave primária, estrangeiras e índices).
  - **Linhas:** linhas de uma tabela em páginas, com ordenação por coluna e filtros simples (`eq`, `neq`, `lt`, `lte`, `gt`, `gte`, `contains`, `is_null`, `not_null`). Há também a contagem exata, pedida à parte.
  - **SQL:** um único comando de leitura (`SELECT`, `WITH`, `TABLE`, `VALUES`, `EXPLAIN`, `SHOW`), com o resultado, a duração e a marca de corte pelo limite de linhas.
- **Proteções:**
  - Tudo roda em transação só de leitura, com `statement_timeout` e limite de linhas, como o nó Postgres.
  - Nomes de schema, tabela e coluna só são aceitos se existirem no catálogo, e os valores dos filtros vão como parâmetros.
  - A conexão para o banco do próprio Agent Server continua recusada.
  - O estado de sessão que um SELECT altere, como `set_config`, não passa para os nós dos fluxos.
- **Auditoria:** cada leitura de dados (linhas, contagem e SQL) grava um evento `db_query` com a conexão, o alvo, a duração e o número de linhas. O evento não guarda o conteúdo das linhas nem o texto do SQL.
- **Conexão Postgres:**
  - Ganha `provider` (`postgres` ou `supabase`), usado só para mostrar o ícone e as dicas.
  - Ganha `transaction_pooler`. Ligado, o driver passa a usar `prepareThreshold=0`, para funcionar atrás do transaction pooler do Supabase (porta 6543) ou de um PgBouncer em modo transação.
- **Tela:**
  - **Espaço de trabalho da run**: acionar o nó **2. Run** do canal abre direto um espaço com abas (**Assistant & threads**, uma aba por fluxo e **Databases**), em vez do modal com a lista de fluxos. O nó Run ganha destaque como a etapa que executa a lógica, com o nome dos fluxos.
  - **Aba Databases**, dentro desse espaço, perto dos fluxos que consultam os bancos. À esquerda, as conexões Postgres com a árvore de schemas e tabelas. À direita, as abas **Structure**, **Data** e **SQL**.
  - **Formulário de conexão:**
    - O botão **Supabase** preenche os campos para o session pooler (porta 5432, usuário `postgres.<ref>`, `sslmode=require`).
    - O campo **Paste connection string** divide a URI do Supabase nos campos. A senha vai direto para o campo de segredo.
    - O formulário mostra as dicas de IPv6, do pooler e do usuário só de leitura.
  - **Atalhos:**
    - **View tables**, no nó Postgres do editor de fluxos, abre a tela na conexão do nó.
    - **Copy as query** gera o SELECT da tabela e dos filtros atuais, com parâmetros nomeados (`:status`), no formato do nó.
- **Desligar:** com `AGENT_FLOWS_ENABLED=false`, as rotas novas respondem 404 e o botão Databases some.

Fora desta change:
- edição de linhas, criação ou alteração de tabelas;
- diagrama de relacionamentos;
- exportar CSV;
- API REST, Storage e Auth do Supabase;
- outros bancos;
- várias abas de consulta e histórico de SQL.

## Capabilities

### New Capabilities

- `table-viewer`: navegação só de leitura nas tabelas de uma conexão Postgres dos fluxos. Cobre o catálogo, as linhas paginadas com filtros, a contagem, o editor de um comando de leitura e as proteções (transação só de leitura, nomes vindos do catálogo, banco do servidor recusado, isolamento do estado de sessão, limites).

### Modified Capabilities

- `tool-flows`: a conexão Postgres ganha `provider` e `transaction_pooler`, este último com `prepareThreshold=0` no driver. A regra de desligar com `AGENT_FLOWS_ENABLED=false` passa a cobrir as rotas do visualizador.
- `audit-log`: novo evento `db_query`, sem dados das linhas nem texto do SQL.
- `web-frontend`: a tela Databases, o formulário de conexão com o botão Supabase e a connection string colada, e os atalhos **View tables** e **Copy as query**.

## Impact

- **Backend:**
  - Pacote `ai.agent.flows`: um controller e um serviço novos para o visualizador, e um leitor de catálogo.
  - O guarda de um comando só reaproveita o parser de SQL do nó Postgres, se servir.
  - Mudam `FlowConnection.Postgres` (os dois campos novos), `PostgresPools` (`prepareThreshold=0` e um pool separado para o visualizador) e as views e a validação das conexões.
  - Sem migração: a conexão é gravada como JSON (`flow_connections.body`), e os campos novos têm padrão.
- **Auditoria:** a constante e o registro do `db_query`.
- **Frontend:** a tela `DatabasesView` e seus componentes, o botão no `ChatContainer`, o formulário de conexão em `flows/ConnectionField.tsx`, o link no painel do nó Postgres e as funções da API em `services/`.
- **Documentação:**
  - Guia novo, ou uma seção nova em `docs/guide/tool-flows*.md`.
  - `docs/security.md`: a seção de fluxos ganha o visualizador.
  - A collection e o OpenAPI (`docs/collection/generate.py`).
- **Dependências:** nenhuma nova. O driver do Postgres e o Hikari já estão no projeto.
