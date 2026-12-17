# 12. Visualizador de tabelas e conexão Supabase

- **Mudança:** [`table-viewer`](../../openspec/changes/table-viewer/proposal.md)
- **Feature:** [024](../features/024-visualizador-de-tabelas.md)
- **Origem:** itens 2 e 3 do [roadmap](../features/roadmap.md) (conector Postgres/Supabase e editor de tabelas, na versão só de leitura)
- **Branch:** `feat/table-viewer`
- **Depende de:** [`tool-flows`](../../openspec/changes/archive/2026-12-15-tool-flows/proposal.md) (conexões Postgres dos fluxos)

## História

Como quem monta os fluxos de tools de um assistant, quero ver as tabelas do banco ligado ao fluxo sem sair do Agent Server, para escrever a consulta do nó Postgres e conferir o que uma tool leu, sem abrir o DBeaver, o TablePro ou o painel do Supabase.

## Andamento

- [x] Proposta
- [x] Specs, design e tasks (`/opsx:propose table-viewer`)
- [x] Implementação (`/opsx:apply table-viewer`): backend, telas e testes automáticos
- [ ] Conferência dos itens abaixo no navegador
- [ ] Teste com um projeto Supabase real (session pooler 5432 e transaction pooler 6543)
- [ ] Arquivamento (`/opsx:archive table-viewer`)

## Itens do PRD

- [x] Aba **Databases** no espaço de trabalho da run (nó **2. Run** do canal), com a árvore conexões → schemas → tabelas e views
- [x] Estrutura da tabela: colunas, tipo, nulo, padrão, chave primária, estrangeiras e índices
- [x] Dados: 50 linhas por página, ordenação, filtros simples, contagem estimada e **Exact count**
- [x] Aba **SQL**: um comando de leitura, com grade, duração e aviso de corte
- [x] **Copy as query**: o SELECT da tabela e dos filtros, com `:coluna`, pronto para o nó Postgres
- [x] **View tables** e **Run** no painel do nó Postgres
- [x] Conexão Supabase: botão **Supabase**, **Paste connection string** e **Transaction pooler** (`prepareThreshold=0`)
- [x] Espaço de trabalho da run com abas (**Assistant & threads**, uma por fluxo, **Databases**) no lugar do modal

## Decisões

- [x] Só leitura: transação read-only, `statement_timeout`, limite de linhas e um pool próprio para o visualizador
- [x] Nomes de schema, tabela e coluna só valem se existirem no catálogo; valores de filtro vão como parâmetros
- [x] A conexão para o banco do próprio Agent Server continua recusada
- [x] Cada leitura grava um evento `db_query` na auditoria, sem as linhas e sem o texto do SQL
- [x] `provider` (`postgres`/`supabase`) serve só para o ícone e as dicas; sem migração (a conexão é JSON)
- [x] Fora desta mudança: editar dados, criar tabelas, outros bancos além de Postgres

## Como conferir

- [ ] Abrir **Channels → 2. Run → Databases**, abrir uma conexão e navegar até uma tabela
- [ ] Filtrar, ordenar, pedir **Exact count** e abrir uma célula JSON
- [ ] Rodar um join na aba SQL; um `DELETE` é recusado; um SELECT de 5 000 linhas mostra o aviso de corte
- [ ] **Copy as query** colado num nó Postgres devolve as mesmas linhas no **Test**
- [ ] **View tables** a partir do nó Postgres, com alterações não salvas no fluxo, volta ao fluxo sem perder nada
- [ ] Projeto Supabase real pelos dois poolers: **Test** da conexão, navegação e um nó publicado respondendo pela run
