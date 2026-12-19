# Tasks

## 1. Conexão Postgres: provider e transaction pooler

- [x] 1.1 Acrescentar `provider` (`postgres` | `supabase`) e `transactionPooler` a `FlowConnection.Postgres`, com padrão no construtor compacto; aceitar e validar os campos em `FlowConnectionViews.PostgresRequest` e devolvê-los na `PostgresView` (design D10). Verificar com testes de API: criar com `provider` `supabase` e ler de volta; `provider` desconhecido responde 400; uma conexão gravada sem os campos (JSON antigo, em memory e em Postgres) é lida como `postgres` e `false`
- [x] 1.2 Em `PostgresPools.config`, acrescentar `prepareThreshold=0` à URL JDBC quando `transactionPooler` está ligado; isso vale para o pool do nó e para o `single` do teste (design D10). Verificar com um teste unitário da URL gerada e com um teste Testcontainers: um nó com a conexão marcada executa a mesma consulta 10 vezes sem erro
- [x] 1.3 Conferir que o Jackson da versão atual ignora campos desconhecidos ao ler `FlowConnection`, para a reversão ser segura (design, Migration Plan). Verificar com um teste que lê um JSON com um campo extra; se falhar, registrar no design como a reversão é feita
- [x] 1.4 Atualizar a collection e o OpenAPI (`docs/collection/generate.py`: os campos novos no `FlowConnectionRequest` e no `FlowConnection`) e regenerar. Verificar que o script roda e que todos os `$ref` resolvem

## 2. Execução read-only compartilhada e pool do visualizador

- [x] 2.1 Extrair do `PostgresNode` a classe `PostgresQuery`: transação read-only, `SET LOCAL statement_timeout`, `setMaxRows(max + 1)`, conversão `row`/`value`/`array` e `message(SQLException, timeout)`. O nó passa a usá-la (design D3). Verificar com `PostgresNodeTest` passando sem mudança
- [x] 2.2 Na conversão, cortar texto e `bytea` acima de 10 000 caracteres e registrar `{row, column}` em `truncated_cells`, numa opção que só o visualizador liga; cortar também as linhas quando a resposta passar de `AGENT_FLOWS_MAX_MSG_BYTES` (design D8). Verificar com testes unitários: célula de 50 000 caracteres, `bytea` em base64, `jsonb` como objeto, e o nó sem corte de célula
- [x] 2.3 Pool do visualizador em `PostgresPools` (`viewer-<id>`, 1 conexão, `maxLifetime` curto), fechado junto com o do nó ao editar ou apagar a conexão (design D2). Verificar com testes: os dois pools são criados separados, e editar a conexão fecha os dois

## 3. Catálogo e estrutura

- [x] 3.1 `TableViewerService` e `TableViewerController` em `/flow-connections/{id}`, com 404 para conexão inexistente, 400 para conexão `http`, 400 para o banco do servidor (`refuseServerDatabase`) e erros sem a senha (design D1). Verificar com testes de API para cada caso, incluindo `AGENT_FLOWS_ENABLED=false` respondendo 404 em `/schemas`
- [x] 3.2 `GET .../schemas` e `GET .../schemas/{schema}/tables` por `pg_catalog`, com `has_table_privilege`, `kind` (`table`, `view`, `materialized_view`) e `estimated_rows` (`reltuples`, ou `null` quando vale -1) (design D4). Verificar com testes Testcontainers: `pg_catalog` e `information_schema` ficam de fora; aparecem uma tabela, uma view e uma view materializada; uma tabela sem privilégio não aparece
- [x] 3.3 `GET .../schemas/{schema}/tables/{table}`: colunas na ordem, com tipo (`format_type`), nulo, padrão e chave primária; chaves estrangeiras; índices com unicidade. Schema ou tabela desconhecidos respondem 404 (design D4). Verificar com testes Testcontainers sobre `clientes` e `pedidos` com FK e índice único, e com uma tabela `"Pedidos"` com maiúscula

## 4. Linhas, filtros e contagem

- [x] 4.1 `POST .../rows`: validar `limit` (padrão 50, máximo 200), `offset`, `order_by` e `direction` contra o catálogo; montar o SQL com `quoteIdent` sobre os nomes do catálogo; ordenar pela chave primária por padrão; usar `limit + 1` para `has_more`; executar pelo pool do visualizador com `PostgresQuery` (design D4, D7). Verificar com testes Testcontainers: segunda página de 120 linhas, `limit` 500 recusado, `order_by` `id; DROP TABLE pedidos` responde 404 sem consultar e a tabela continua existindo
- [x] 4.2 Filtros `eq`, `neq`, `lt`, `lte`, `gt`, `gte` com `setObject(..., Types.OTHER)`, `contains` com `::text ILIKE` e escape de `%`, `_` e `\`, e `is_null`/`not_null` (design D5). Verificar com testes: `status eq pago`; o valor `x' OR '1'='1` não devolve outras linhas; `contains` com `50%` casa só o texto literal; `id eq abc` responde 400 com a mensagem do banco
- [x] 4.3 `POST .../count` com os mesmos filtros e o `statement_timeout`. Verificar com testes: a contagem com filtro bate com o número de linhas; uma contagem com o timeout em 1 ms responde erro de tempo esgotado

## 5. Editor SQL

- [x] 5.1 `SqlStatementGuard`: pula strings `'...'` e `E'...'`, identificadores `"..."`, dollar quotes e comentários `--` e `/* */` aninhados; recusa um `;` no meio; aceita só `SELECT`, `WITH`, `TABLE`, `VALUES`, `EXPLAIN` e `SHOW` como primeira palavra (design D6). Verificar com testes unitários, com uma tabela de casos: `SELECT 1; SELECT 2`, `SELECT 'a;b'`, `SELECT 1;`, `$$;$$`, `/* ; */ SELECT`, `-- x\nDELETE`, `delete` em minúsculas, `EXPLAIN SELECT`
- [x] 5.2 `POST /flow-connections/{id}/query`: guarda, execução pelo pool do visualizador com `PostgresQuery`, resposta com `columns`, `rows`, `duration_ms`, `truncated` e `truncated_cells`, e `DISCARD ALL` com autocommit depois de cada comando, mesmo quando ele falha (design D2). Verificar com testes Testcontainers dos cenários do spec: join, corte em 1 000 de 5 000, `WITH x AS (DELETE ...)` recusado pelo banco sem apagar linhas, `pg_sleep` interrompido pelo timeout
- [x] 5.3 Isolamento do estado de sessão. Verificar com testes Testcontainers: depois de `SELECT set_config('search_path','outro',false)` no editor, a próxima consulta do editor e um nó Postgres que lê `pedidos` sem schema continuam em `public`; o mesmo com `SET ROLE` via `set_config('role', ...)`, quando o papel existir

## 6. Auditoria

- [x] 6.1 Constante `db_query` em `AuditEvent`, gravada pelo serviço em `rows`, `count` e `query`, com `latency_ms`, `outcome` e `detail` (`connection_id`, `kind`, `schema`, `table`, `rows`), sem o SQL nem os valores dos filtros (design D9). Verificar com testes: uma página gera o evento com 50 linhas; um erro gera `outcome` `error`; nenhum evento contém o CPF usado num filtro e num WHERE; listar schemas não gera evento
- [x] 6.2 Documentar o `db_query` na collection (exemplo de evento em `GET /audit/events`) e no `api-reference.md` regenerado; acrescentar as rotas do visualizador à pasta "Flow connections" do `generate.py`, com os schemas de resposta. Verificar que o script roda e que os `$ref` resolvem

## 7. Front: tela Databases

- [x] 7.1 Funções da API em `services/` e tipos em `types.ts` para schemas, tabelas, estrutura, linhas, contagem e query. Verificar com testes Vitest do serviço: corpo de `rows` com filtros e ordenação, e erros com `error.message`
- [ ] 7.2 `RunWorkspace` aberto direto pelo nó **2. Run** (abas **Assistant & threads**, uma por fluxo, **New flow**, importar, abrir outro e **Databases**; abas montadas e escondidas, ponto de não salvo, confirmação só ao sair ou fechar com alterações), nó Run destacado com os nomes dos fluxos, e `DatabasesView` como aba com `ConnectionTree`, o estado vazio e **New connection** (design D11). Verificar com `npm run typecheck`, `npm test` (inclui `runTabs.test.ts`) e no navegador: abrir a run, trocar de aba com alterações, abrir uma tabela
- [ ] 7.3 Aba **Structure** e aba **Data**: grade paginada de 50, ordenação pelo cabeçalho, filtros por coluna e operador, contagem estimada e **Exact count**, células cortadas marcadas e o valor inteiro (JSON formatado) ao clicar; aviso quando a tabela não tem chave primária. Verificar no navegador com a tabela de teste e com um teste Vitest do gerador de filtros
- [ ] 7.4 **Copy as query**, que gera o SELECT com os nomes citados, os filtros como `:coluna` (com sufixo quando a coluna se repete), a ordenação e o limite. Verificar com testes Vitest do gerador e, no navegador, colando a consulta num nó Postgres e conferindo pelo **Test** que vêm as mesmas linhas
- [ ] 7.5 Aba **SQL**: editor monoespaçado, **Run** e Ctrl/Cmd+Enter, grade, duração, aviso de corte, erro no lugar do resultado sem perder o texto. Verificar no navegador com um join, um `DELETE` recusado e um SELECT de 5 000 linhas
- [ ] 7.6 **View tables** no painel do nó Postgres, ativo com uma conexão escolhida, mostrando a aba **Databases** com a conexão aberta, sem sair do fluxo. Verificar no navegador com alterações não salvas: elas continuam ao voltar à aba do fluxo

- [ ] 7.7 **Run** no painel do nó Postgres (`SqlRun`): executa o SQL na conexão, só leitura, com a caixa de parâmetros quando há `:nome`; `POST /query` aceita `params`. Verificar com `TableViewerServiceTest` (parâmetros, aspas como dado, parâmetro faltando), `databases.test.ts` (nomes dos parâmetros, valor de teste, corpo) e no navegador

## 8. Front: formulário Supabase

- [ ] 8.1 Em `ConnectionField`: botão **Supabase** (provider, porta 5432, `require` e os modelos de host e usuário do session pooler), campo **Paste connection string** (parse com `new URL`, `decodeURIComponent`, senha para o segredo, URI não guardada), **Transaction pooler** marcado sozinho na porta 6543, e as dicas de IPv6 e de usuário só de leitura (design D11). Verificar com testes Vitest do parser (a URI do cenário do spec, senha com `@` codificado, texto inválido) e no navegador criando a conexão pelo formulário
- [ ] 8.2 Teste com um projeto Supabase real, pelo session pooler (5432) e pelo transaction pooler (6543): **Test** da conexão, navegação na tela e um nó Postgres publicado respondendo pela run. Verificar com o resultado anotado no checklist da feature. É o RF-V09/RF-V10, e depende de um projeto do usuário

## 9. Documentação e verificação final

- [x] 9.1 Guia: uma seção "Visualizador de tabelas" e "Conectar ao Supabase" em `docs/guide/tool-flows.md` e `.pt-BR.md`, com o passo a passo do pooler, o `transaction_pooler` e o SQL de exemplo para criar um papel só de leitura. Verificar que os links e os nomes de campos batem com a API
- [x] 9.2 `docs/security.md`: o visualizador na seção de fluxos (transação read-only, nomes do catálogo, pool separado com `DISCARD ALL`, banco do servidor recusado, sem SSRF para Postgres, o `db_query` sem dados) e o item no checklist. Verificar com a leitura da seção contra o design
- [x] 9.3 Atualizar `docs/features/024-visualizador-de-tabelas.md` (status, RF-V06 e RF-V10 conforme o spec) e `docs/features/check-list.md`. Verificar que os links para a change resolvem
- [ ] 9.4 Rodar a suíte completa do backend, `npm test`, `npm run typecheck`, `npm run build` e `openspec validate table-viewer --strict`. Verificar que tudo passa
