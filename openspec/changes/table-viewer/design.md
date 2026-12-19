# Design

## Context

- **Conexões e pools.** As conexões Postgres dos fluxos já existem: `FlowConnection.Postgres` é gravado como JSON em `flow_connections.body`, com a senha cifrada pelo `SecretCipher`. `PostgresPools` mantém um Hikari por conexão (2 conexões, `stringtype=unspecified`), recriado quando a conexão muda.
- **O que o nó Postgres já faz:**
  - roda em transação read-only (`setReadOnly` mais `SET TRANSACTION READ ONLY`), com `SET LOCAL statement_timeout`;
  - corta em `AGENT_FLOWS_POSTGRES_MAX_ROWS` usando `setMaxRows(max + 1)`;
  - converte o `ResultSet` em JSON (`row`, `value`, `array`);
  - recusa o banco do servidor por `FlowConnectionService.refuseServerDatabase`;
  - limpa as mensagens de erro (`message(SQLException, timeout)`).
- **Rotas e auditoria.** As rotas `/flow-connections` só existem com `AGENT_FLOWS_ENABLED=true` (`FlowsConfiguration`). A auditoria usa `AuditLog.record(AuditEvent.of(type)...)`.
- **Front.** As telas fora do chat (Channels, Costs) são estados de `view` em `App.tsx`, abertos por botões em `ChatContainer`. O formulário de conexão fica em `frontend/components/flows/ConnectionField.tsx`.

Requisitos: ver `specs/`.

## Goals / Non-Goals

**Goals:**
- Reaproveitar o caminho de execução do nó Postgres (transação, timeout, conversão de valores e erros), em vez de criar um segundo.
- Nenhum SQL montado com texto vindo do cliente, a não ser o do editor, que roda isolado.
- Uma consulta do editor não pode afetar os fluxos em produção, nem pelo estado de sessão nem pelo consumo de conexões.

**Non-Goals:**
- Cursor ou paginação por chave (keyset). `OFFSET` basta para navegar; páginas muito fundas ficam lentas, e isso está aceito.
- Autocompletar SQL no editor.
- Cache do catálogo no servidor. Cada abertura consulta o banco, que responde rápido.

## Decisions

### 1. Rotas debaixo de `/flow-connections/{id}`
O visualizador é um recurso da conexão. Ficar no mesmo prefixo herda o 404 com os fluxos desligados, a autenticação e o tratamento de "conexão inexistente".
- *Alternativa:* `/databases/{id}/...`, que exigiria repetir o liga e desliga e criaria um segundo nome para a mesma coisa.

Um controller novo (`TableViewerController`) e um serviço (`TableViewerService`), no pacote `ai.agent.flows`.

### 2. Pool próprio do visualizador
`PostgresPools` ganha um segundo mapa, `viewer-<id>`, com 1 conexão e `maxLifetime` curto, evitado junto com o do nó quando a conexão muda.
- **Por que separar:** um `SELECT` pesado no editor não ocupa as 2 conexões que atendem as runs, e o estado de sessão do editor nunca chega a uma conexão usada por nó.
- **Limpeza:** depois de cada comando do editor, com autocommit, roda `DISCARD ALL`. Ele desfaz `set_config(..., false)`, `SET ROLE`, `search_path`, tabelas temporárias e prepared statements. O pgjdbc reconhece o `DISCARD ALL` executado no nível de cima e limpa o próprio cache.
- *Alternativa:* conexão nova por consulta, que é a mais isolada, mas paga o TLS a cada clique, o que pesa no Supabase.
- *Alternativa:* `RESET ALL`, que não desfaz `SET ROLE` nem tabelas temporárias.

### 3. Uma função de execução compartilhada com o nó
O trecho do `PostgresNode` que abre a transação read-only, aplica o timeout, executa, corta pelas linhas e converte os valores passa para uma classe comum (`PostgresQuery`). O nó e o visualizador chamam essa classe. As funções `row`, `value` e `message` saem do nó para ela. O nome é `PostgresQuery`, e não "read-only", porque o nó com `read_only` desligado também passa por ela. Os testes do nó continuam valendo e cobrem a refatoração.

### 4. Nomes resolvidos no catálogo, nunca citados à mão a partir do pedido
- Para linhas, contagem e estrutura, o serviço lê as colunas da tabela em `pg_catalog` (`pg_namespace`, `pg_class`, `pg_attribute`), por parâmetros (`nspname = ?`, `relname = ?`).
- Schema, tabela e colunas do pedido só seguem se estiverem nessa lista. O SQL é montado com os nomes **do catálogo**, citados por uma função `quoteIdent` (aspas duplas, com as aspas internas dobradas).
- O tipo da coluna também vem do catálogo, por `format_type`, e serve só para mostrar.
- *Alternativa:* `information_schema`, que é mais portátil e mais lento, e esconde colunas de tabelas sem privilégio direto. Fica `pg_catalog`, com `has_table_privilege` para listar só o que o usuário lê.

### 5. Filtros como parâmetros tipados pelo servidor
`col = ?` com `setObject(i, valor, Types.OTHER)`: o servidor infere o tipo pela coluna, e o `stringtype=unspecified` do pool já trabalha assim.
- `contains` vira `col::text ILIKE ?`, com `%`, `_` e `\` escapados no valor.
- `is_null` e `not_null` não têm valor.
- Um valor que não converte, como `abc` numa coluna inteira, falha no banco e volta como 400 com a mensagem limpa.

### 6. Guarda do editor: um comando, de leitura
O `NamedParameterUtils` do Spring, usado pelo nó, não separa comandos. O pgjdbc divide um texto com `;` em vários comandos, mesmo num `PreparedStatement`. Por isso entra um scanner pequeno (`SqlStatementGuard`) que:
- percorre o texto pulando strings `'...'` (com `''`), `E'...'` (com `\'`), identificadores `"..."`, dollar quotes `$tag$...$tag$` e comentários `--` e `/* */` (que podem ser aninhados);
- recusa um `;` fora desses trechos que não seja o último caractere útil;
- lê a primeira palavra fora dos comentários e aceita só `SELECT`, `WITH`, `TABLE`, `VALUES`, `EXPLAIN` e `SHOW`.

A transação read-only barra `WITH ... DELETE`, as funções que escrevem e o `EXPLAIN ANALYZE` de um comando de escrita. **Mas o guarda não é só uma camada a mais:** como o driver divide o texto em comandos, `SELECT 1; COMMIT; DELETE ...` encerraria a transação read-only no meio. Por isso:
- o guarda recusa qualquer coisa depois de um `;`, e `COMMIT` não está na lista de palavras;
- o pool do visualizador abre cada conexão com `SET default_transaction_read_only = on`, e repete esse comando depois de cada `DISCARD ALL`. Assim, até uma transação nova, aberta por um erro no guarda, começaria só de leitura.

O editor executa por um `Statement` simples, e não por `PreparedStatement`. Num `PreparedStatement`, o driver toma o operador `?` do jsonb (`dados ? 'n'`) como parâmetro.

### 7. Paginação e contagem
- `rows`: `SELECT * FROM "s"."t" WHERE ... ORDER BY ... LIMIT ? OFFSET ?`, com `limit + 1` para calcular `has_more`.
- Sem `order_by`, a ordem é pelas colunas da chave primária. Sem chave primária, não há `ORDER BY`, e a tela avisa que a ordem entre páginas pode variar.
- A contagem estimada é `pg_class.reltuples`. Quando vale `-1` (tabela nunca analisada), a tela mostra "unknown".
- `count` é um `SELECT count(*)` com os mesmos filtros, sujeito ao `statement_timeout`.

### 8. Células grandes
A conversão corta texto e `bytea` (em base64, como no nó) acima de 10 000 caracteres e registra `{row, column}` em `truncated_cells`. A resposta inteira também fica abaixo de `AGENT_FLOWS_MAX_MSG_BYTES`; se passar, as linhas que sobram são cortadas e `truncated` fica verdadeiro.

### 9. Auditoria `db_query`
Uma constante nova em `AuditEvent`, gravada pelo serviço com:
- `latency_ms` e `outcome`;
- no `detail`: `connection_id`, `kind`, `schema`, `table` e `rows`.

O texto do SQL e os valores dos filtros nunca entram (ver o spec de `audit-log`).

### 10. `provider` e `transaction_pooler` na conexão
- **Campos novos:** `FlowConnection.Postgres` ganha `provider` (enum `POSTGRES`, `SUPABASE`) e `transactionPooler` (boolean), com padrão no construtor compacto. As conexões já gravadas são lidas sem migração.
- **Pool:** com `transactionPooler`, `PostgresPools.config` acrescenta `prepareThreshold=0` à URL JDBC. Vale para o pool do nó, o do visualizador e o `single` do teste.
- **Por que um campo explícito:** é genérico e serve também para PgBouncer.
  - *Alternativa:* deduzir pela porta 6543, que é mágico e falha num PgBouncer em outra porta.
  - O front marca o campo sozinho quando a porta é 6543.

### 11. Front
- **Espaço de trabalho da run (`RunWorkspace`):** acionar o nó **2. Run** troca a tela do canal por ele, sem o modal intermediário que listava os fluxos. A ideia é que o banco é consultado enquanto se monta a run, então fica no mesmo lugar.
  - Abas: **Assistant & threads** (assistant, lista de fluxos e `ContactThreads`, que saem do `ChannelEditor`), uma aba por fluxo declarado, **New flow**, importar, abrir outro fluxo, e **Databases**.
  - Cada aba é montada na primeira vez que aparece e depois só fica escondida, então trocar de aba não perde o canvas nem as alterações. O `FlowEditor` avisa o pai (`onStatus`) do nome, do id depois de salvo e se há alteração; a aba mostra um ponto, e voltar ao canal ou fechar a aba pede confirmação só quando há algo não salvo.
  - A lógica das abas (acrescentar os fluxos declarados, não reabrir os fechados, um fluxo novo que ganhou id) fica em `services/runTabs.ts`, testada.
  - Trocar o assistant recria o espaço (`key` com o assistant), porque os fluxos são outros.
  - O nó Run do diagrama ganha destaque (selo "Runs the logic", nome de até três fluxos, **Open editor**), para ficar claro que é ali que a lógica roda.
- **Databases:** uma aba, `DatabasesView` sem cabeçalho próprio, com:
  - `ConnectionTree`, com carregamento preguiçoso de schemas e tabelas;
  - `TableStructure`;
  - `TableData`, com grade, filtros, paginação e **Copy as query**;
  - `SqlEditor`, um `textarea` monoespaçado com Ctrl/Cmd+Enter, sem biblioteca nova.
  Não há mais botão no cabeçalho do chat nem `view` `'databases'`.
- **Ir do nó para a tabela:** **View tables** no `NodePanel` do Postgres só mostra a aba **Databases** com a conexão aberta (`focus`). O fluxo continua montado na aba dele, então não há confirmação. Ao voltar à aba do fluxo, o editor relê as conexões, para ver uma criada em Databases.
- **Formulário Supabase:** fica em `ConnectionField`.
  - O parse da URI usa `new URL()` com o esquema trocado para `http:`, para o navegador aceitar.
  - Usuário e senha passam por `decodeURIComponent`.
  - A URI colada não é guardada em nenhum estado depois de dividida.
- **Copy as query:** gerado no front a partir do estado da grade, com os nomes citados e os filtros como `:coluna` (com sufixo `_2` quando a coluna se repete).

## Risks / Trade-offs

- **[Usuário com privilégio de escrita]** A transação read-only barra a escrita, mas não a leitura de dados sensíveis que o usuário do banco alcança. → Dica no formulário, e o guia recomenda um papel só de leitura limitado às tabelas que os fluxos usam.
- **[Funções perigosas acessíveis por SELECT]** `pg_read_file`, `dblink` e `lo_export` dependem dos privilégios do usuário no banco **dele**, e não afetam o Agent Server. → Mesma recomendação; o `statement_timeout` limita abusos de tempo.
- **[Sem checagem de SSRF para Postgres]** O host da conexão pode ser interno. É como nos nós hoje, e o visualizador não abre caminho novo: quem cria conexões já pode consultar por um fluxo. → Fica registrado em `docs/security.md`.
- **[`OFFSET` lento em tabelas enormes]** → Aceito. Limite de 200 por página e o `statement_timeout`.
- **[`DISCARD ALL` atrás do transaction pooler]** No Supavisor em modo transação, o comando pode cair em outra conexão do servidor e não ter efeito. Nesse modo a sessão não persiste entre transações, então não há estado a limpar. → Sem ação.
- **[Refatoração do nó Postgres]** Mexe em código que atende runs. → Os testes do nó (`PostgresNodeTest`) rodam antes e depois, sem mudança de comportamento.

## Migration Plan

- Sem migração de banco: os campos novos têm padrão, e o JSON antigo é lido como `provider=postgres` e `transaction_pooler=false`.
- Para desfazer, basta voltar a versão. Os campos novos gravados são ignorados por uma versão antiga do Jackson se a desserialização aceitar campos desconhecidos. Isso precisa ser conferido nas tarefas: se a versão antiga recusar, a reversão exige limpar os dois campos.

## Open Questions

- Mostrar o `EXPLAIN` com um botão próprio no editor ou deixar o usuário escrever `EXPLAIN`. Começa só com o texto, porque a lista de comandos já aceita `EXPLAIN`.
- Se 1 conexão no pool do visualizador ficar apertado com várias pessoas usando a tela ao mesmo tempo, subir para 2.
