# tool-flows Specification

## Purpose

Fluxos de tool: grafos de nós, no estilo do Node-RED, que o servidor executa quando o modelo pede a tool do fluxo, para que um assistant chame APIs e decida pelo resultado sem código no cliente.

## Requirements

### Requirement: Cadastro de fluxos
O sistema SHALL oferecer `POST /flows`, `GET /flows`, `GET /flows/{id}`, `PUT /flows/{id}` e `DELETE /flows/{id}`. O corpo tem `name` (rótulo), `trigger`, `nodes` e `edges`. Criar e editar alteram só o rascunho. Fluxo inexistente responde 404 `not_found`.

#### Scenario: Criar e ler
- **WHEN** o cliente cria um fluxo válido e depois faz `GET /flows/{id}`
- **THEN** a resposta tem o id `flow_...`, o rascunho igual ao enviado, `published_version` nulo e `status` `draft`

#### Scenario: Editar um fluxo publicado
- **WHEN** o cliente altera o rascunho de um fluxo publicado
- **THEN** a versão publicada continua atendendo as runs sem mudança, e a resposta indica que o rascunho difere da versão publicada

### Requirement: Validação do grafo
Ao salvar, o sistema SHALL recusar com 400 `invalid_request`, citando o nó ou o fio, um grafo com tipo de nó desconhecido, id de nó repetido, fio para um nó ou porta inexistente, configuração de nó inválida ou gatilho com schema de argumentos inválido pelas regras do catálogo de tools.

#### Scenario: Fio para porta inexistente
- **WHEN** um fio sai da porta 3 de um nó Set, que tem só a porta 0
- **THEN** a resposta é 400 e a mensagem cita o fio e o nó

#### Scenario: Schema inválido no gatilho
- **WHEN** o gatilho declara `parameters` com tipo raiz `array`
- **THEN** a resposta é 400 com a mesma mensagem que `POST /tools` daria

### Requirement: Publicação
`POST /flows/{id}/publish` SHALL copiar o rascunho para uma nova versão numerada e torná-la a publicada. O sistema SHALL recusar com 400 um rascunho sem nó Tool output alcançável a partir do gatilho, e com 409 `conflict` um nome de tool já usado por tool dinâmica, de sistema, interna ou por outro fluxo publicado. Depois de publicar, todo assistant que declara o fluxo SHALL ter a function igual ao gatilho publicado.

#### Scenario: Primeira publicação
- **WHEN** o cliente publica um fluxo válido pela primeira vez
- **THEN** `published_version` passa a 1 e a tool do gatilho passa a existir no catálogo

#### Scenario: Sem saída alcançável
- **WHEN** o rascunho não tem caminho do gatilho até um Tool output
- **THEN** a publicação responde 400 e nada muda

#### Scenario: Nome repetido
- **WHEN** o gatilho usa o nome `calculate`
- **THEN** a publicação responde 409 `conflict`

#### Scenario: Descrição nova chega ao assistant
- **WHEN** o assistant "Loja" declara `consultar_pedido` e o cliente publica uma versão com outra descrição e um argumento a mais
- **THEN** `GET /v1/assistants/{id}` de "Loja" traz a function com a descrição e os argumentos novos

### Requirement: Despublicação e remoção
`POST /flows/{id}/unpublish` SHALL tirar a tool do fluxo de uso a partir da próxima chamada. `DELETE /flows/{id}` SHALL apagar o fluxo, suas versões e suas execuções, e tirar a function do fluxo das tools de todo assistant que a declara.

#### Scenario: Despublicar
- **WHEN** o cliente despublica um fluxo e um assistant que declara a tool roda depois
- **THEN** o modelo não recebe essa tool, e a run não fica esperando em `requires_action` por ela

#### Scenario: Apagar
- **WHEN** o cliente apaga o fluxo `consultar_pedido`, declarado pelo assistant "Loja"
- **THEN** as tools de "Loja" não têm mais `consultar_pedido`, e as outras tools dele não mudam

### Requirement: Mensagem entre nós
Cada execução SHALL começar com `msg.payload` igual aos argumentos da tool, já validados pelo schema do gatilho. Cada nó recebe uma cópia do `msg`; um nó com várias saídas ligadas entrega uma cópia a cada uma. O `msg` é JSON.

#### Scenario: Argumentos inválidos
- **WHEN** o modelo chama a tool sem um argumento obrigatório do schema
- **THEN** o fluxo não executa nenhum nó e o resultado da tool é `{"error": ...}` citando o argumento

### Requirement: Expressões
Campos de texto dos nós SHALL aceitar `{{msg.caminho}}`, com campos e índices, e `{{env.NOME}}`, restrito às variáveis liberadas em `AGENT_FLOWS_ENV`. Quando a expressão ocupa o campo inteiro, o tipo do valor é mantido; dentro de um texto maior, o valor vira texto. Caminho inexistente resulta em vazio.

#### Scenario: Tipo mantido
- **WHEN** um Set atribui `{{msg.payload.quantidade}}` sozinho num campo e o valor é o número 3
- **THEN** o campo recebe o número 3, não o texto "3"

#### Scenario: Variável não liberada
- **WHEN** uma expressão usa `{{env.DATABASE_URL}}` e essa variável não está em `AGENT_FLOWS_ENV`
- **THEN** o fluxo não é salvo, com 400 citando a variável

### Requirement: Nó Set
O nó Set SHALL aplicar, em ordem, uma lista de atribuições (`caminho` recebe um valor fixo ou uma expressão) e de remoções de caminhos do `msg`, e sair pela porta 0.

#### Scenario: Atribuir e remover
- **WHEN** um Set atribui `msg.payload.status = "ok"` e remove `msg.headers`
- **THEN** o próximo nó recebe `msg.payload.status` igual a "ok" e sem `msg.headers`

### Requirement: Nó Switch
O nó Switch SHALL comparar uma propriedade do `msg` com regras em ordem, com uma saída por regra, nos modos "primeira que casar" (padrão) ou "todas". Operadores: `eq`, `neq`, `lt`, `lte`, `gt`, `gte`, `between`, `in`, `contains`, `regex`, `isEmpty`, `isNotEmpty`, `isType` e `else`, que só pode ser a última regra.

#### Scenario: Faixa de status
- **WHEN** as regras são `between 200 299` e `else`, e `msg.statusCode` é 200 numa execução e 500 em outra
- **THEN** a primeira sai pela saída 0 e a segunda pela saída 1

#### Scenario: Nenhuma regra casa
- **WHEN** nenhuma regra casa e não há `else`
- **THEN** aquele caminho termina sem erro

### Requirement: Nó HTTP request
O nó HTTP request SHALL fazer `GET`, `POST`, `PUT` ou `DELETE` numa URL ou no caminho de uma conexão, com headers, corpo e timeout configuráveis, e sair pela porta 0 com `msg.statusCode`, `msg.headers` e `msg.payload` (JSON quando o content-type for JSON, senão texto). Um status 4xx ou 5xx não é erro.

#### Scenario: Recurso não encontrado
- **WHEN** a API responde 404
- **THEN** o nó sai pela porta 0 com `msg.statusCode` 404

#### Scenario: Falha de rede
- **WHEN** a API não responde dentro do timeout do nó
- **THEN** o nó sai pela porta de erro, com o motivo em `msg.error`

### Requirement: Proteção contra SSRF
O nó HTTP SHALL resolver o host antes da chamada, conectar no mesmo IP conferido e bloquear destinos de loopback, redes privadas, link-local (incluindo `169.254.169.254`) e endereços não roteáveis, também a cada redirecionamento, inclusive quando a URL traz o IP direto. Hosts em `AGENT_FLOWS_ALLOWED_HOSTS` são liberados. Só `http` e `https` são aceitos.

#### Scenario: Metadados da nuvem
- **WHEN** um nó chama `http://169.254.169.254/latest/meta-data`
- **THEN** a chamada não sai do servidor e o nó vai para a porta de erro com o motivo "destino bloqueado"

#### Scenario: Redirecionamento para a rede interna
- **WHEN** uma API pública responde 302 para `http://127.0.0.1:8080/audit/events`
- **THEN** o redirecionamento não é seguido e o nó vai para a porta de erro

#### Scenario: Host liberado
- **WHEN** `AGENT_FLOWS_ALLOWED_HOSTS` tem `api-loja` e um nó chama `http://api-loja:3000/pedidos/1`, que resolve para um IP privado
- **THEN** a chamada é feita

### Requirement: Nó Postgres
O nó Postgres SHALL executar o SQL configurado numa conexão Postgres, com parâmetros nomeados (`:nome`) preenchidos por expressões e enviados como parâmetros, nunca como texto. Uma consulta sai pela porta 0 com `msg.payload` igual à lista de linhas (cada linha um objeto) e `msg.rowCount`; um comando sem linhas sai com `msg.rowCount`. Um erro do banco vai para a porta de erro.

#### Scenario: Consulta com parâmetro
- **WHEN** o SQL é `select status from pedidos where id = :id` com `id ← {{msg.payload.id}}` e o modelo envia `1' or '1'='1`
- **THEN** o banco recebe o valor como parâmetro, e o resultado é uma lista vazia

#### Scenario: SQL montado com expressão
- **WHEN** o cliente salva um nó Postgres cujo SQL contém `{{`
- **THEN** a resposta é 400 citando o nó

#### Scenario: Tipos das colunas
- **WHEN** a consulta devolve uma coluna `numeric`, uma `timestamptz` e uma `jsonb`
- **THEN** em `msg.payload` elas aparecem como número, texto ISO 8601 e objeto JSON

### Requirement: Postgres somente leitura por padrão
O nó Postgres SHALL vir em modo somente leitura e executar nesse modo numa transação somente leitura, em que qualquer escrita falha. Com o modo desligado no nó, a escrita é permitida. Todo comando tem `statement_timeout` (padrão 5 s) e a consulta devolve no máximo `max-rows` linhas (padrão 1000), com `msg.truncated` `true` quando houver mais.

#### Scenario: Escrita em modo somente leitura
- **WHEN** um nó em modo somente leitura executa `delete from pedidos`
- **THEN** o nó vai para a porta de erro e nenhuma linha é apagada

#### Scenario: Consulta lenta
- **WHEN** a consulta passa do `statement_timeout`
- **THEN** o banco a cancela e o nó vai para a porta de erro citando o limite

### Requirement: Banco do servidor protegido
O sistema SHALL recusar com 400 uma conexão Postgres cujo host, porta e banco sejam os do `DATABASE_URL` do próprio Agent Server, ao salvar e ao executar.

#### Scenario: Apontar para o banco do servidor
- **WHEN** o servidor usa `AGENT_STORE=postgres` e o cliente cria uma conexão para o mesmo host, porta e banco do `DATABASE_URL`
- **THEN** a resposta é 400 e a conexão não é criada

### Requirement: Nó Tool output
O nó Tool output SHALL encerrar a execução e devolver como resultado da tool o valor do caminho configurado (padrão `msg.payload`), serializado como JSON. O primeiro Tool output alcançado vence; os outros caminhos em andamento são encerrados.

#### Scenario: Resultado devolvido
- **WHEN** a execução chega a um Tool output com `msg.payload = {"status": "enviado"}`
- **THEN** o modelo recebe `{"status":"enviado"}` como resultado da tool

### Requirement: Porta de erro
Todo nó, exceto o gatilho e o Tool output, SHALL poder ligar uma porta de erro. Quando o nó falha e a porta está ligada, o `msg` segue por ela com `msg.error` (mensagem e id do nó). Sem a porta ligada, a execução termina e o resultado da tool é `{"error": "<mensagem>"}`.

#### Scenario: Erro sem porta ligada
- **WHEN** um nó HTTP falha por timeout e não tem porta de erro ligada
- **THEN** o modelo recebe `{"error": ...}` como resultado da tool e a run continua

#### Scenario: Execução sem saída
- **WHEN** todos os caminhos terminam sem alcançar um Tool output
- **THEN** o resultado da tool é `{"error": "The flow ended without a result."}`

### Requirement: Conexões
O sistema SHALL oferecer `/flow-connections` (criar, listar, ler, editar, apagar e `POST /flow-connections/{id}/test`) com `name` único e `type` `http` ou `postgres`. Uma conexão HTTP tem `baseUrl`, autenticação (`none`, `bearer`, `basic` ou `header`) e headers fixos. Uma conexão Postgres tem host, porta, banco, usuário, senha e modo SSL (`disable`, `require` ou `verify-full`). Apagar uma conexão usada por um fluxo responde 409.

#### Scenario: Teste de conexão HTTP
- **WHEN** o cliente testa uma conexão HTTP com um caminho
- **THEN** a resposta tem o status HTTP e a duração, sem o corpo nem os segredos

#### Scenario: Teste de conexão Postgres
- **WHEN** o cliente testa uma conexão Postgres com a senha errada
- **THEN** a resposta diz que a autenticação falhou, sem mostrar a senha

#### Scenario: Conexão em uso
- **WHEN** o cliente apaga uma conexão usada pelo rascunho ou pela versão publicada de um fluxo
- **THEN** a resposta é 409 e lista esses fluxos

#### Scenario: Conexão HTTP no nó
- **WHEN** um nó HTTP usa uma conexão com `baseUrl` `https://api.loja.com` e o caminho `/pedidos/{{msg.payload.id}}`
- **THEN** a chamada vai para `https://api.loja.com/pedidos/<id>` com a autenticação da conexão

### Requirement: Segredos das conexões
Os segredos de uma conexão (token, senha, valor de header de autenticação, senha do banco) SHALL ser gravados cifrados e SHALL NOT aparecer nas respostas da API, nos logs, no `msg`, no detalhe das execuções nem em mensagens de erro. A API mostra só se o segredo está definido.

#### Scenario: Leitura da conexão
- **WHEN** o cliente lê uma conexão com token Bearer
- **THEN** a resposta tem `auth.type` `bearer` e `auth.secret_set` `true`, sem o token

#### Scenario: Header refletido
- **WHEN** a API chamada devolve no corpo o header `Authorization` que recebeu
- **THEN** o detalhe da execução e o resultado mostram o valor mascarado

### Requirement: Limites da execução
O sistema SHALL aplicar a cada execução: tempo total (padrão 30 s), passos (padrão 200, contra ciclos), tamanho do `msg` (padrão 1 MB), resposta HTTP (1 MB e timeout padrão de 10 s) e execuções simultâneas (padrão 20; o excedente espera). Estourar um limite encerra a execução com erro que cita o limite.

#### Scenario: Ciclo
- **WHEN** um fluxo tem um ciclo entre dois nós Set
- **THEN** a execução termina ao passar de 200 passos, e o resultado da tool cita o limite de passos

#### Scenario: Resposta grande
- **WHEN** a API devolve 5 MB
- **THEN** o nó HTTP vai para a porta de erro sem guardar a resposta

### Requirement: Teste do rascunho
`POST /flows/{id}/test` com `arguments` SHALL executar o rascunho com os mesmos nós e limites, sem gravar resultado em nenhuma thread, e devolver o resultado da tool e a lista de passos. O último `arguments` testado SHALL ficar salvo no fluxo.

#### Scenario: Teste com erro
- **WHEN** o cliente testa um rascunho cujo nó HTTP falha
- **THEN** a resposta mostra o passo do HTTP com o erro e o resultado `{"error": ...}`, e nenhuma run muda

### Requirement: Registro das execuções
Cada execução SHALL ser registrada com id, fluxo, versão (ou `draft` no teste), thread, run e tool call (quando houver), início, duração, resultado (`success`, `error` ou `limit`) e, por passo, o nó, a porta de saída, a entrada, a saída, a duração e o erro. `GET /flows/{id}/executions` lista as execuções, com o filtro `status=error`, e `GET /flows/{id}/executions/{execution_id}` devolve o detalhe.

#### Scenario: Caminho percorrido
- **WHEN** uma execução passa por Tool, HTTP, Switch (saída 1) e Set
- **THEN** o detalhe lista esses quatro passos em ordem, com a saída 1 no Switch

### Requirement: Retenção das execuções
O sistema SHALL apagar as execuções mais velhas que `AGENT_FLOWS_EXECUTION_RETENTION` (padrão 30 dias), numa limpeza diária, e as execuções de uma thread quando ela for apagada.

#### Scenario: Thread apagada
- **WHEN** o cliente apaga uma thread em que um fluxo foi executado
- **THEN** as execuções dessa thread somem de `GET /flows/{id}/executions`

### Requirement: Fluxos desligados
Com `AGENT_FLOWS_ENABLED=false`, as rotas `/flows` e `/flow-connections` SHALL responder 404, nenhuma tool de fluxo SHALL ser oferecida ou executada, e uma function declarada com o nome de um fluxo é tratada como tool do cliente.

#### Scenario: Rota desligada
- **WHEN** `AGENT_FLOWS_ENABLED=false` e o cliente chama `GET /flows`
- **THEN** a resposta é 404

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

### Requirement: Troca do nome da tool
Quando uma publicação muda o nome da tool, cada assistant que declarava o nome anterior SHALL passar a declarar o novo, na mesma posição da lista e sem duplicar.

#### Scenario: Renomear e publicar
- **WHEN** o fluxo publicado como `buscar_pedido` é publicado de novo com o gatilho `consultar_pedido`
- **THEN** os assistants que declaravam `buscar_pedido` passam a declarar `consultar_pedido`, e nenhum declara os dois

### Requirement: Fluxo declarado e não publicado
Uma function de um assistant com o nome do gatilho de um fluxo que existe mas não está publicado SHALL ficar fora da run: o modelo não a recebe e ela não é tratada como tool do cliente.

#### Scenario: Rascunho declarado
- **WHEN** o assistant declara `consultar_pedido`, cujo fluxo ainda é só rascunho, e um contato manda uma mensagem
- **THEN** a run roda sem essa tool e termina sem `requires_action`

### Requirement: Nome de tool único entre fluxos
`POST /flows` e `PUT /flows/{id}` SHALL recusar com 409 `conflict` um gatilho com o nome de tool de outro fluxo, publicado ou não: o do rascunho, o da versão publicada ou o nome pelo qual os assistants o declaram. Assistants acham um fluxo pelo nome, e dois fluxos com o mesmo nome se confundiriam.

#### Scenario: Rascunho com nome de outro fluxo
- **WHEN** existe o fluxo `consultar_pedido`, publicado ou não, e o cliente cria outro com esse nome
- **THEN** a resposta é 409 e a mensagem cita o fluxo que usa o nome

#### Scenario: Renomear para um nome em uso
- **WHEN** o cliente salva um fluxo com o gatilho renomeado para o nome de outro fluxo
- **THEN** a resposta é 409 e o rascunho não muda
