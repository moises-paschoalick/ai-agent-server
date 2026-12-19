# 024 — Visualizador de tabelas e conexão Supabase

**Depende de:** 023 · **Change OpenSpec:** [`table-viewer`](../../openspec/changes/table-viewer/proposal.md) · **Status:** na `main`; backend e telas prontos. Com um projeto Supabase real, a conexão e uma tool publicada funcionaram pelo Session pooler (19/12/2026). Falta testar o Transaction pooler, conferir as telas no navegador e arquivar

## Objetivo

Ver as tabelas dos bancos Postgres ligados aos fluxos sem sair do Agent Server, no estilo do TablePro: navegar por schemas e tabelas, ver colunas e linhas, filtrar e rodar um SELECT. Serve para montar a consulta de um nó Postgres e para conferir o que uma tool leu. Junto, facilitar a conexão com um banco do Supabase.

É o item 3 do [roadmap](roadmap.md) ("Editor de tabelas"), na versão **só de leitura** que ele mesmo aponta como suficiente, mais o caso Supabase do item 2.

## Como fica

Uma aba **Databases** no espaço de trabalho da run (acionar o nó **2. Run** do canal abre esse espaço direto, com uma aba por fluxo, a aba **Assistant & threads** e a aba **Databases**), porque é ao configurar a run que se escreve o SQL dos nós:

| Área | O que mostra |
| --- | --- |
| Conexões (esquerda) | As conexões Postgres dos fluxos; ao abrir uma, a árvore de schemas → tabelas e views |
| Estrutura | Colunas com tipo, nulo, padrão, chave primária e estrangeiras; índices |
| Dados | Linhas paginadas (50 por página), ordenação por coluna, filtros simples (`=`, `≠`, `>`, `<`, contém, é nulo) e contagem estimada |
| SQL | Editor de um SELECT, com o resultado em grade, a duração e o aviso quando o limite de linhas cortou o resultado |

Atalhos entre as telas:

- No nó Postgres do editor de fluxos, um link **Ver tabelas** abre o visualizador na conexão do nó.
- No visualizador, **Copiar como consulta** gera o SELECT da tabela e dos filtros atuais, com parâmetros nomeados (`:status`) no lugar dos valores, pronto para colar no nó.

## Conexão Supabase

O Supabase é Postgres, então continua sendo uma conexão do tipo `postgres`. Muda só o formulário:

- Um botão **Supabase** preenche os campos para o *session pooler*: host `aws-N-<região>.pooler.supabase.com`, porta 5432, usuário `postgres.<ref do projeto>` e `sslmode=require`.
- Um campo **Colar connection string** aceita a URI que o painel do Supabase mostra (`postgresql://user:senha@host:porta/db`) e a divide nos campos. A senha vai direto para o segredo cifrado e não fica no texto.
- A conexão guarda `provider: supabase` só para mostrar o ícone e as dicas, e o backend a trata como qualquer Postgres.

Dicas mostradas no formulário:

- A conexão direta (`db.<ref>.supabase.co`) só tem IPv6, a menos que o projeto compre o add-on de IPv4. Por isso o padrão é o session pooler, que funciona em IPv4.
- O *transaction pooler* (porta 6543) não aceita prepared statements. A conexão ganha a opção `transaction_pooler`, marcada sozinha na porta 6543, que faz o driver usar `prepareThreshold=0`. A opção serve também para um PgBouncer em modo transação.
- O recomendado é criar um usuário só de leitura para o Agent Server, em vez de usar o `postgres`.

## Decisões

- **Só leitura.** Toda consulta roda em transação read-only, com `statement_timeout` e limite de linhas, exatamente como o nó Postgres com `read_only`. Não há edição de linhas nem DDL. Quem precisa editar usa o painel do Supabase ou um cliente SQL.
- **As mesmas conexões dos fluxos.** O visualizador não tem cadastro próprio: as credenciais ficam num lugar só, cifradas com `AGENT_SECRETS_KEY`.
- **O banco do próprio servidor continua bloqueado.** Ele guarda segredos cifrados, a auditoria e as conversas. Mostrar esse banco vira um vazamento fácil, e o bloqueio já existe para os nós.
- **Nomes de tabelas e colunas vêm do catálogo.** A navegação e os filtros só aceitam schemas, tabelas e colunas que existem em `information_schema` e `pg_catalog`, sempre citados com aspas. Os valores dos filtros vão como parâmetros. Só o editor SQL recebe texto livre, e mesmo assim dentro da transação read-only.
- **Um comando de leitura por vez.** O editor recusa mais de um comando e só aceita os que começam por `SELECT`, `WITH`, `TABLE`, `VALUES`, `EXPLAIN` ou `SHOW`. Essa lista é uma camada a mais: quem garante a leitura é a transação read-only, que barra também uma escrita escondida numa CTE ou numa função.
- **Paginação por `LIMIT`/`OFFSET`, ordenada pela chave primária** quando a tabela tem uma. A contagem usa a estimativa de `pg_class.reltuples`. O `count(*)` exato fica num botão, porque é lento em tabela grande.
- **Auditoria sem dados.** Cada leitura de dados grava um evento `db_query` com a conexão, a tabela, a duração e o número de linhas. O evento não guarda o conteúdo das linhas, os valores dos filtros nem o texto do SQL, que podem trazer dados pessoais.
- **O editor não contamina os fluxos.** O visualizador usa um pool de conexões separado do pool dos nós e roda `DISCARD ALL` depois de cada comando do editor. Assim, um `set_config` ou uma troca de papel não vale para a próxima consulta.
- **Liga junto com os fluxos.** O visualizador fica disponível quando `AGENT_FLOWS_ENABLED` está ligado, porque depende das conexões dos fluxos. Uma flag própria só entra se aparecer a necessidade de separar os dois.

## Fora desta feature

- Editar linhas, criar ou alterar tabelas.
- Diagrama de relacionamentos (ER).
- Exportar CSV (candidato para a próxima, porque é pequeno).
- API REST do Supabase (PostgREST), Storage e Auth.
- Outros bancos (MySQL, SQL Server).
- Várias abas de consulta e histórico de SQL.

## Requisitos

| ID | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-V01 | Navegar | Abrir uma conexão lista os schemas e, dentro deles, as tabelas e views |
| RF-V02 | Estrutura | A tabela mostra colunas com tipo, nulo, padrão, chave primária, estrangeiras e índices |
| RF-V03 | Dados | As linhas aparecem em páginas de 50, com ordenação por coluna e filtros simples |
| RF-V04 | SQL | Um SELECT mostra o resultado e a duração; o corte pelo limite de linhas aparece com um aviso |
| RF-V05 | Só leitura | `UPDATE`, `DELETE`, `INSERT` e DDL no editor são recusados, inclusive escondidos numa CTE, e a mensagem aparece na tela |
| RF-V06 | Mais de um comando | `SELECT 1; SELECT 2` é recusado antes de ir ao banco (o driver separaria o texto no `;`, e um `COMMIT` no meio encerraria a transação só de leitura); `SELECT 'a;b'` e um `;` só no final são aceitos |
| RF-V07 | Banco do servidor | Uma conexão que aponta para o banco do próprio Agent Server é recusada, com o motivo |
| RF-V08 | Nomes inválidos | Uma tabela ou coluna que não existe no catálogo é recusada, sem montar SQL |
| RF-V09 | Supabase | O botão Supabase e a connection string colada geram uma conexão que passa no **Testar** contra um projeto real pelo session pooler |
| RF-V10 | Pooler de transação | Uma conexão com `transaction_pooler` executa a mesma consulta várias vezes sem erro de prepared statement: o driver roda com `prepareThreshold=0` e nada fica preparado no servidor. Vale para o teste da conexão, os nós e o visualizador. Colar uma URI na porta 6543 marca a opção |
| RF-V11 | Atalhos | **Ver tabelas** no nó Postgres abre a conexão do nó; **Copiar como consulta** gera um SELECT parametrizado que funciona no nó |
| RF-V12 | Auditoria | Cada consulta grava conexão, alvo, duração e número de linhas, sem o conteúdo |
| RF-V13 | Fluxos desligados | Com `AGENT_FLOWS_ENABLED=false`, o botão Databases some e a API responde 404 |

## Questões em aberto

- O tamanho de página (50) e o limite do editor (`AGENT_FLOWS_POSTGRES_MAX_ROWS`, padrão 1000) servem, ou o visualizador precisa de um limite próprio?
- Vale mostrar o `EXPLAIN` do SELECT do editor já nesta feature?
