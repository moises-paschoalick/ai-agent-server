## ADDED Requirements

### Requirement: Aba Databases
O espaço de trabalho da run SHALL ter a aba **Databases**, depois das abas dos fluxos, com o visualizador de tabelas. À esquerda ficam as conexões `postgres`, cada uma abrindo a árvore de schemas e, dentro deles, as tabelas e views com o ícone do tipo. Com os fluxos desligados, a aba não aparece.

#### Scenario: Abrir uma tabela
- **WHEN** o usuário abre a conexão `loja`, o schema `public` e clica em `pedidos`
- **THEN** a área da direita mostra `pedidos` na aba **Data**

#### Scenario: Sem conexões Postgres
- **WHEN** não há nenhuma conexão `postgres`
- **THEN** a aba explica que as conexões são criadas num nó Postgres ou pelo botão **New connection** da própria aba

### Requirement: Abas Structure e Data
A tabela aberta SHALL ter a aba **Structure**, com colunas, chaves e índices, e a aba **Data**, com as linhas em grade paginada (50 por página). A aba **Data** tem ordenação ao clicar no cabeçalho da coluna, filtros por coluna e operador, a contagem estimada e o botão **Exact count**. Células cortadas pelo servidor aparecem marcadas, e clicar numa célula mostra o valor inteiro que chegou.

#### Scenario: Ordenar e filtrar
- **WHEN** o usuário filtra `status` igual a `pago` e clica no cabeçalho `criado_em`
- **THEN** a grade mostra só os pedidos pagos, ordenados por `criado_em`, a partir da primeira página

#### Scenario: Valor JSON
- **WHEN** o usuário clica numa célula `jsonb`
- **THEN** o valor aparece formatado como JSON

### Requirement: Aba SQL
A tela SHALL ter a aba **SQL**, com um editor de texto, o botão **Run** (também por Ctrl/Cmd+Enter), o resultado em grade, a duração e o aviso quando o resultado foi cortado pelo limite de linhas. Um erro do servidor aparece no lugar do resultado, e o texto do editor é mantido.

#### Scenario: Comando recusado
- **WHEN** o usuário roda `DELETE FROM pedidos`
- **THEN** a tela mostra a mensagem do servidor de que só comandos de leitura são aceitos, e o texto continua no editor

### Requirement: Copiar como consulta
A aba **Data** SHALL ter o botão **Copy as query**, que copia para a área de transferência um SELECT da tabela com as colunas, os filtros atuais como parâmetros nomeados (`:status`), a ordenação e o limite, no formato aceito pelo nó Postgres.

#### Scenario: Consulta copiada
- **WHEN** o usuário filtra `status` igual a `pago` e aciona **Copy as query**
- **THEN** o texto copiado é `SELECT ... FROM "public"."pedidos" WHERE "status" = :status ORDER BY ... LIMIT 50`, e colado num nó Postgres com `status` mapeado traz as mesmas linhas

### Requirement: Ver tabelas a partir do nó Postgres
O painel do nó Postgres no editor de fluxos SHALL ter o link **View tables**, ativo quando há uma conexão escolhida, que mostra a aba **Databases** com essa conexão aberta. O fluxo continua aberto na sua aba, com as alterações não salvas.

#### Scenario: Abrir pela conexão do nó
- **WHEN** o usuário aciona **View tables** num nó Postgres com a conexão `loja`, com alterações não salvas no fluxo
- **THEN** a aba **Databases** aparece com a conexão `loja` expandida, sem pedir confirmação, e voltar à aba do fluxo mostra as alterações

### Requirement: Conexão Supabase no formulário
O formulário de conexão Postgres SHALL ter o botão **Supabase**, que marca o provedor e preenche porta 5432, `sslmode` `require` e o modelo do host e do usuário do session pooler, a completar com a região e a referência do projeto, e a opção **Transaction pooler**, marcada sozinha quando a porta é 6543. O formulário mostra as dicas de IPv6 da conexão direta e de usar um usuário só de leitura.

#### Scenario: Preencher pelo botão
- **WHEN** o usuário aciona **Supabase** num formulário vazio
- **THEN** a porta fica 5432, o `sslmode` fica `require`, o provedor fica `supabase` e os campos de host e usuário mostram o modelo do session pooler

#### Scenario: Porta do transaction pooler
- **WHEN** o usuário troca a porta para 6543
- **THEN** **Transaction pooler** fica marcada

### Requirement: Colar a connection string
O formulário de conexão Postgres SHALL ter o campo **Paste connection string**, que divide uma URI `postgresql://` em host, porta, banco e usuário, põe a senha no campo de segredo e não guarda a URI depois de dividida. Um host do Supabase marca o provedor `supabase`.

#### Scenario: Colar a URI do Supabase
- **WHEN** o usuário cola `postgresql://postgres.abcd:segredo@aws-0-sa-east-1.pooler.supabase.com:6543/postgres`
- **THEN** os campos ficam com o host, a porta 6543, o usuário `postgres.abcd` e o banco `postgres`, a senha vai para o campo de segredo, o provedor fica `supabase` e **Transaction pooler** fica marcada

#### Scenario: URI inválida
- **WHEN** o usuário cola um texto que não é uma URI `postgresql://`
- **THEN** o formulário mostra o motivo e não altera os campos

### Requirement: Espaço de trabalho da run
Acionar o nó **2. Run** SHALL abrir, no lugar da tela do canal e sem passo intermediário, o espaço de trabalho da run. O cabeçalho mostra o canal, com o botão de voltar, e o assistant (nome e modelo). As abas são: **Assistant & threads** (o assistant do canal, os fluxos dele e a thread de cada contato), uma aba por fluxo que o assistant declara, **New flow**, importar e abrir outro fluxo, e **Databases**. Abre na aba do primeiro fluxo, ou em **Assistant & threads** quando não há fluxo.

#### Scenario: Abrir direto no editor
- **WHEN** o usuário aciona o nó **2. Run** de um canal cujo assistant declara `buscar_pedido` e `status_entrega`
- **THEN** o espaço de trabalho abre com as abas `buscar_pedido` e `status_entrega`, mostrando o editor de `buscar_pedido`

#### Scenario: Trocar de aba sem perder alterações
- **WHEN** o usuário altera `buscar_pedido` sem salvar e vai para a aba `status_entrega`
- **THEN** a aba `buscar_pedido` fica marcada como não salva e, ao voltar a ela, as alterações estão lá

#### Scenario: Sair com alterações não salvas
- **WHEN** o usuário volta ao canal com uma aba não salva
- **THEN** o espaço de trabalho pede confirmação citando os fluxos não salvos

#### Scenario: Trocar o assistant
- **WHEN** o usuário escolhe outro assistant em **Assistant & threads** e salva
- **THEN** o cabeçalho mostra o novo assistant e as abas passam a ser os fluxos dele

### Requirement: Executar o SQL do nó Postgres
O painel do nó Postgres SHALL ter o botão **Run** abaixo do SQL, ativo com uma conexão escolhida e um SQL. Ele executa o SQL na conexão do nó, sempre só de leitura, e mostra abaixo o número de linhas, a duração e a grade, ou o erro. Quando o SQL tem `:parâmetros`, **Run** abre uma caixa com um campo por parâmetro, preenchido com o valor do nó quando ele é fixo (uma expressão `{{ }}` fica vazia, com a expressão como dica) ou com o último valor usado; os valores vão como parâmetros.

#### Scenario: SQL sem parâmetros
- **WHEN** o usuário aciona **Run** com `select count(*) from pedidos`
- **THEN** o resultado aparece abaixo do SQL, sem caixa de parâmetros

#### Scenario: SQL com parâmetros
- **WHEN** o SQL tem `:status`, o parâmetro do nó é `{{msg.payload.status}}`, e o usuário aciona **Run**, digita `pago` e confirma
- **THEN** a grade mostra os pedidos pagos

#### Scenario: Nó que grava
- **WHEN** o nó tem **Read only** desligado e o SQL é um `UPDATE`
- **THEN** **Run** mostra o erro de comando recusado, e o painel avisa que a escrita só roda no fluxo

## MODIFIED Requirements

### Requirement: Fluxo visual do canal
A tela do canal SHALL mostrar um fluxo com os nós **1. Message**, **2. Run** e **3. Output**, ligados nessa ordem. A estrutura é fixa: o usuário pode navegar e dar zoom, mas não criar, ligar ou apagar nós. Acionar **1. Message** ou **3. Output**, com o mouse ou o teclado, abre a configuração da etapa; acionar **2. Run** abre o espaço de trabalho da run.

#### Scenario: Configurar a etapa da run
- **WHEN** o usuário aciona o nó **2. Run**, escolhe outro assistant em **Assistant & threads** e salva
- **THEN** ao voltar ao canal, o nó mostra o novo assistant, que responde a próxima mensagem recebida

#### Scenario: Configurar o acesso
- **WHEN** o usuário aciona o nó **1. Message** e informa um grupo exigido
- **THEN** o nó mostra que o acesso é restrito ao grupo

#### Scenario: Uso pelo teclado
- **WHEN** o usuário navega até um nó com Tab e pressiona Enter
- **THEN** a configuração da etapa abre

#### Scenario: Estrutura fixa
- **WHEN** o usuário seleciona um nó e pressiona Delete ou Backspace
- **THEN** o fluxo continua com os três nós e as ligações

### Requirement: Fluxos no nó da run
O nó **2. Run** SHALL se destacar dos outros dois como a etapa que executa a lógica: maior, com o selo "Runs the logic" e a chamada **Open editor**. Com fluxos ligados, ele SHALL mostrar quantos fluxos publicados o assistant declara e o nome de até três fluxos do assistant, marcando os não publicados. A aba **Assistant & threads** SHALL listar os fluxos do assistant, com o nome da tool e o estado (`published`, `draft changes` ou `not published`).

#### Scenario: Assistant com fluxos
- **WHEN** o assistant do canal declara dois fluxos publicados
- **THEN** o nó **2. Run** mostra "2 flows" e o nome dos dois, e a aba **Assistant & threads** lista os dois

#### Scenario: Fluxos desligados
- **WHEN** o backend responde 404 em `/flows`
- **THEN** o nó e o espaço de trabalho não mostram nada de fluxos nem a aba **Databases**

### Requirement: Editor de fluxo
Cada aba de fluxo do espaço de trabalho da run SHALL ser o editor do fluxo, com um canvas em que o usuário arrasta nós da paleta (HTTP request, Postgres, Switch, Set, Tool output), liga uma saída a uma entrada, apaga nós e fios com Delete, e edita o nó selecionado num painel lateral. O gatilho Tool sempre existe e não pode ser apagado. **Save** grava o rascunho.

#### Scenario: Montar um fluxo
- **WHEN** o usuário arrasta um HTTP request e um Tool output, liga Tool → HTTP → Tool output e salva
- **THEN** `GET /flows/{id}` devolve o rascunho com os dois nós e os dois fios

#### Scenario: Switch com mais regras
- **WHEN** o usuário acrescenta uma terceira regra a um Switch
- **THEN** o nó passa a mostrar três saídas, e os fios das duas primeiras continuam ligados

#### Scenario: Erro de validação
- **WHEN** o backend recusa o rascunho citando um nó
- **THEN** o editor mostra a mensagem e destaca esse nó

#### Scenario: Sair sem salvar
- **WHEN** o usuário fecha a aba de um fluxo com alterações não salvas
- **THEN** o espaço de trabalho pede confirmação antes de descartar
