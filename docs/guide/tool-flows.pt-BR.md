<p align="right"><a href="tool-flows.md">ENG</a> | <strong>PT</strong></p>

# Fluxos de tools

[← Voltar ao README](../../README.pt-BR.md)

## TL;DR

- **O que é:** uma tool que o próprio servidor executa (chama uma API, consulta o PostgreSQL), sem `requires_action`.
- **Como:** **Channels** → **2. Run** → **New flow** → ligue os nós → **Test** → **Publish**.
- **Seguro por padrão:** SQL com parâmetros e só leitura, endereços internos bloqueados, segredos cifrados.
- **O modelo usa a versão publicada**, não o rascunho.

---

Um fluxo de tool é uma tool que o próprio servidor executa. Quando o modelo a chama, o servidor roda os nós do fluxo (chamar uma API, consultar um banco, escolher um caminho, montar a resposta) e devolve o resultado ao modelo na mesma run. Ninguém preenche resultados: não há `requires_action`, nem no canal, nem no chat, nem no `/v1`.

Os fluxos são montados na tela do canal: abra **Channels**, clique em **2. Run** no diagrama e use a lista **Flows**. Eles também são JSON puro na API (`/flows` e `/flow-connections`), e os dois caminhos editam a mesma coisa.

## Nós

| Nó | O que faz | Saída |
| --- | --- | --- |
| **Tool (input)** (gatilho) | A function que o modelo vê: nome, descrição e argumentos. Todo fluxo tem um | `msg.payload` = os argumentos, já conferidos pelo schema |
| **HTTP request** | `GET`, `POST`, `PUT` ou `DELETE` numa URL ou no caminho de uma conexão, com headers, corpo e timeout | `msg.statusCode`, `msg.headers`, `msg.payload` (JSON quando a resposta é JSON). Um 4xx ou 5xx não é erro |
| **Postgres** | Executa um SQL com parâmetros nomeados (`:id`) numa conexão. Somente leitura por padrão | `msg.payload` = lista de linhas, `msg.rowCount`, `msg.truncated` |
| **Switch** | Compara uma propriedade com regras em ordem, uma saída por regra: `eq`, `neq`, `lt`, `lte`, `gt`, `gte`, `between`, `in`, `contains`, `regex`, `isEmpty`, `isNotEmpty`, `isType` e `else` (a última). A primeira que casar ou todas | o mesmo `msg`, na saída da regra |
| **Set** | Atribui campos do `msg` (valor fixo ou expressão) e remove campos | o `msg` alterado |
| **Tool (output)** | Encerra o fluxo. O valor do seu caminho (padrão `msg.payload`) é o que o modelo recebe | — |

**Expressões:** campos de texto aceitam `{{msg.payload.id}}`, `{{msg.payload.itens[0].nome}}` e `{{env.NOME}}` (só as variáveis listadas em `AGENT_FLOWS_ENV`). Um campo que é só a expressão mantém o tipo: um número continua número. Dentro de um texto maior, vira texto. Um caminho que não existe fica vazio.

**Porta de erro:** todo nó, menos o gatilho e o Tool output, pode ligar **Error output**. Quando o nó falha (timeout, rede, erro de SQL, endereço bloqueado), o `msg` sai por ela com `msg.error.message` e `msg.error.node`. Sem ela, o fluxo para e o modelo recebe `{"error": "..."}`, e a run continua, para o modelo dizer que não conseguiu consultar.

## Exemplo: consultar um pedido numa API

O assistente responde "cadê meu pedido?" chamando a API da loja.

1. **Conexão.** Em **2. Run**, clique em **New flow**, adicione um nó **HTTP request** e, em **Connection**, clique em **+**. Nome `API da loja`, base URL `https://api.exemplo.com`, autenticação **Bearer** com o token. **Test** chama um caminho com `GET` e mostra o status. O token fica cifrado no servidor e nunca mais aparece, nem no fluxo, nem nas execuções.
2. **Gatilho.** Clique em **Tool (input)**: nome `consultar_pedido`, descrição "Consulta um pedido pelo código e devolve status, total e data. Use quando o cliente perguntar sobre um pedido.", um argumento `pedido_id`, tipo `string`, obrigatório.
3. **HTTP request:** método `GET`, conexão `API da loja`, caminho `/pedidos/{{msg.payload.pedido_id}}`. Ligue **Error output**.
4. **Switch:** propriedade `msg.statusCode`, regras `between 200 299` e `else`.
5. **Set** na saída `else`: `msg.payload` = `{"encontrado": false, "mensagem": "Pedido não encontrado"}`. Um segundo **Set** na porta de erro do HTTP: `msg.payload` = `{"encontrado": false, "mensagem": "Não consegui falar com a loja: {{msg.error.message}}"}`.
6. **Tool (output)** depois da primeira regra do Switch e depois dos dois Set.
7. **Test** (salva o rascunho; não há Save separado, e o primeiro salvamento declara `consultar_pedido` no assistant do canal, fora das runs até a publicação): o formulário pede o `pedido_id`, os nós ficam verdes ou vermelhos, o caminho percorrido é destacado, e clicar num nó mostra o que entrou e o que saiu. A aba **Debug** lista o `msg.payload` de cada nó.
8. **Publish.** Salva e publica o fluxo, e a cópia da function no assistant recebe a descrição e os argumentos do gatilho. A partir daí, uma mensagem no canal como "cadê o pedido A1002?" faz o modelo chamar `consultar_pedido`, e a resposta já vem com os dados. Com **Parallel tool calls** ligado no assistant (o padrão), uma mensagem como "teste 500 e busque o pedido A1002" pode chamar dois fluxos numa resposta: eles rodam um depois do outro, e o modelo responde com os dois resultados. Para conferir sem o Telegram, mande a mensagem no chat com esse assistant e abra **Channels** › **Playground**: a linha mostra se `consultar_pedido` foi chamada e como foi, e o log da run mostra os nós.

O mesmo fluxo em JSON, para o `POST /flows`:

```json
{
  "name": "Consulta de pedido",
  "trigger": {
    "name": "consultar_pedido",
    "description": "Consulta um pedido pelo código e devolve status, total e data.",
    "parameters": { "type": "object", "properties": { "pedido_id": { "type": "string" } }, "required": ["pedido_id"] }
  },
  "nodes": [
    { "id": "http_1", "type": "http-request", "error_port": true,
      "config": { "method": "GET", "connection": "fconn_...", "path": "/pedidos/{{msg.payload.pedido_id}}", "timeout_seconds": 10 } },
    { "id": "switch_1", "type": "switch",
      "config": { "property": "msg.statusCode", "mode": "first", "rules": [ { "op": "between", "value": 200, "value2": 299 }, { "op": "else" } ] } },
    { "id": "set_404", "type": "set",
      "config": { "operations": [ { "op": "set", "path": "msg.payload", "value": { "encontrado": false, "mensagem": "Pedido não encontrado" } } ] } },
    { "id": "set_erro", "type": "set",
      "config": { "operations": [ { "op": "set", "path": "msg.payload", "value": { "encontrado": false, "mensagem": "Não consegui falar com a loja: {{msg.error.message}}" } } ] } },
    { "id": "output_1", "type": "tool-output", "config": { "path": "msg.payload" } }
  ],
  "edges": [
    { "source": "trigger", "source_port": "0", "target": "http_1" },
    { "source": "http_1", "source_port": "0", "target": "switch_1" },
    { "source": "http_1", "source_port": "error", "target": "set_erro" },
    { "source": "switch_1", "source_port": "0", "target": "output_1" },
    { "source": "switch_1", "source_port": "1", "target": "set_404" },
    { "source": "set_404", "source_port": "0", "target": "output_1" },
    { "source": "set_erro", "source_port": "0", "target": "output_1" }
  ]
}
```

Depois, `POST /flows/{id}/publish`, e declare a function no assistant só pelo nome, `{"type":"function","function":{"name":"consultar_pedido"}}` (a tela faz isso por você): o servidor completa a descrição e os argumentos do fluxo.

### Variação: a mesma consulta no Postgres

Troque o nó HTTP por um nó **Postgres** numa conexão Postgres (host, porta, banco, usuário, senha e SSL; use um usuário que só pode fazer `SELECT`):

```sql
select id, status, total, criado_em
from pedidos
where id = upper(:pedido_id)
```

com o parâmetro `pedido_id` ← `{{msg.payload.pedido_id}}`. O valor vai ao banco como parâmetro, nunca colado no SQL, e um SQL com `{{` é recusado ao salvar. O Switch olha `msg.rowCount` (`eq 0` → "não encontrado", `else` → Tool output com o caminho `msg.payload[0]`).

Números vêm como números JSON, datas como texto ISO 8601, `json` e `jsonb` como objetos. **Read only** vem ligado: a consulta roda numa transação somente leitura, e um `insert`, `update` ou `delete` falha e vai para a porta de erro. Desligue só nos nós que precisam gravar.

Para ver as tabelas e testar o SELECT antes de escrever o nó, use o [visualizador de tabelas](#visualizador-de-tabelas).

## Visualizador de tabelas

Clicar em **2. Run** num canal abre o espaço de trabalho da run: uma aba **Assistant & threads**, uma aba por fluxo do assistant (trocar de aba mantém as alterações não salvas, marcadas com um ponto) e uma aba **Databases** com as tabelas das conexões Postgres que os fluxos usam, para escrever o SQL de um nó sem outra ferramenta. Databases é só leitura e aparece só com os fluxos ligados.

- **A árvore:** cada conexão abre nos seus schemas e tabelas (tabelas, views, views materializadas e tabelas externas), só as que o usuário da conexão pode ler. **New connection** cria uma aqui; os fluxos também a veem.
- **Structure:** colunas com tipo, null, default e chave primária, chaves estrangeiras e índices.
- **Data:** páginas de 50 linhas, ordenadas por um clique no cabeçalho (a chave primária desempata), com filtros por coluna (`=`, `≠`, `<`, `≤`, `>`, `≥`, `contains`, `is null`, `is not null`). A contagem de linhas é a estimativa do planner; **Exact count** roda um `count(*)` sob o statement timeout. Uma célula com mais de 10 000 caracteres vem cortada, marcada com `…`; um clique mostra o que chegou, com o JSON formatado.
- **Copy as query:** copia o SELECT do que está na tela no formato do nó, com cada valor de filtro como `:parâmetro`, pronto para colar num nó Postgres.
- **SQL:** ao lado da conexão, um editor para um `SELECT`, `WITH`, `TABLE`, `VALUES`, `EXPLAIN` ou `SHOW` (Ctrl/⌘+Enter roda). Qualquer outra coisa, ou dois comandos, é recusado antes de chegar ao banco, e a consulta roda numa transação somente leitura de todo jeito, com o mesmo timeout e limite de linhas do nó.
- **A partir do nó:** **View tables**, abaixo da conexão de um nó Postgres, mostra a aba Databases nessa conexão; o fluxo continua aberto na aba dele.

O visualizador tem um pool próprio (uma conexão por conexão de banco) e limpa a sessão depois de cada SQL do editor, então um `SET` ali nunca chega aos fluxos. Cada leitura é um evento `db_query` em `GET /audit/events`, com a conexão, a tabela e o número de linhas, nunca o SQL, os valores dos filtros ou os dados.

## Conectar ao Supabase

1. No painel do Supabase, abra **Connect** e copie a URI do **Session pooler** (`postgresql://postgres.<ref>:[PASSWORD]@aws-0-<região>.pooler.supabase.com:5432/postgres`). O host direto `db.<ref>.supabase.co` é só IPv6, a não ser que o projeto tenha o add-on de IPv4, e muitos servidores não têm IPv6.
2. No formulário da conexão, clique em **Supabase** (preenche o pooler, a porta 5432 e o SSL `require`) ou cole a URI em **Paste connection string**: ela é separada nos campos, a senha vai para o campo de senha e a URI não é guardada.
3. **Test** e salve.

**Transaction pooler (6543):** ele divide as conexões entre os clientes, então quebra os prepared statements no servidor. Colar uma URI na porta 6543 marca **Transaction pooler** (`transaction_pooler: true`), e o driver passa a mandar cada consulta sem prepará-la. Marque à mão para um PgBouncer em modo transação em outro lugar.

**Um papel só de leitura:** em vez de `postgres`, dê aos fluxos um papel que só lê o que eles precisam. No SQL editor do Supabase:

```sql
create role agent_reader login password 'uma-senha-longa-e-aleatoria';
grant usage on schema public to agent_reader;
grant select on public.pedidos, public.clientes to agent_reader;
alter role agent_reader set default_transaction_read_only = on;
```

O usuário no pooler fica `agent_reader.<ref>`. O Row Level Security vale para esse papel como para qualquer outro: dê políticas a ele, ou `bypassrls` só se ele precisar ver todas as linhas.

## Publicação, versões e o assistant

- **Rascunho e versões:** salvar muda o rascunho. **Publish** congela o rascunho como versão 1, 2, 3…, e o modelo sempre roda a última versão publicada. Editar um fluxo publicado não muda o que o modelo roda até publicar de novo.
- **O assistant:** um fluxo roda para um assistant que declara uma `function` com o nome da tool do fluxo. O primeiro salvamento de um fluxo novo (pelo **Test** ou pelo **Publish**) a acrescenta ao assistant do canal, e todo fluxo publicado e declarado funciona. Cada fluxo tem o seu nome de tool: um nome que outro fluxo usa, publicado ou não, é recusado, e um arquivo importado com o nome de um fluxo daqui entra como `<nome>_2`. O **Publish** fica vermelho enquanto há alterações que as runs ainda não usam. Na sidebar do playground, uma tool de fluxo tem um botão de editar que abre o fluxo no espaço de trabalho da run de um canal desse assistant. Vale para todo uso do assistant: este canal, outros canais, o chat e o `/v1`.
- **Uma definição, a do fluxo:** nome, descrição e argumentos da tool se editam só no gatilho. O servidor mantém igual a cópia em todo assistant que declara o fluxo: publicar atualiza as cópias (e as renomeia quando o gatilho mudou de nome, na mesma posição da lista), apagar o fluxo as tira, e gravar um assistant com uma function de mesmo nome de um fluxo grava a definição do fluxo no lugar da enviada. Um rascunho nunca publicado vale pelo próprio gatilho; depois de publicado, as cópias seguem a versão publicada. Na sidebar e no editor de assistant, as tools de fluxo aparecem com a etiqueta `flow`, só leitura.
- **Declarada e não publicada:** uma function que nomeia um fluxo não publicado (rascunho novo ou despublicado) fica fora da run: o modelo não a recebe, e a run nunca espera em `requires_action` por ela.
- **O catálogo:** um fluxo publicado aparece em `GET /tools` com `kind: "flow"`, e o nome fica reservado: uma tool ou outro fluxo com o mesmo nome é recusado com 409. **Unpublish** libera o nome.
- **Turno misto:** quando o modelo chama um fluxo e uma tool do cliente no mesmo turno, o fluxo roda no servidor e só a tool do cliente vai para `requires_action`.

## Execuções e depuração

- **Executions** (no editor) lista as execuções, da mais nova para a mais velha: testes do rascunho e chamadas de conversas, com a versão, a duração, o status (success, error, limit) e o link para a thread. **Only errors** filtra as falhas. Abrir uma pinta o caminho que ela fez.
- **Debug:** o botão de inseto num nó escolhe quais nós aparecem na aba **Debug** (nenhum escolhido = todos). Ela lista o `msg.payload`, ou o `msg` inteiro, que saiu de cada nó, em ordem.
- Cada passo guarda entrada e saída, cortadas em 64 KB, com os segredos das conexões trocados por `***`. As execuções são apagadas depois de `AGENT_FLOWS_EXECUTION_RETENTION` (30 dias) e junto com a thread.
- Cada chamada de fluxo é um evento `tool_call` com `outcome: "flow"` e a duração em `latency_ms`, em `GET /audit/events`.

## Exportar e importar

**Export**, no menu do canto superior direito do espaço de trabalho da run, baixa o fluxo da aba aberta como `<tool>.flow.json` com o fluxo como está na tela e, para cada conexão que ele usa, o que a recria: Postgres com host, porta, banco, usuário, SSL, provedor e pooler; HTTP com URL base, tipo de autenticação, usuário ou nome do header, e headers. Senhas, tokens e o valor do header de autenticação nunca vão no arquivo. **Import**, no mesmo menu, cria um rascunho novo a partir desse arquivo (ou de um corpo do `POST /flows`), ligando cada nó à conexão local de mesmo nome e tipo. Quando uma conexão não existe aqui, abre antes o passo **Connections to set up**: para cada uma, escolha uma conexão existente do mesmo tipo, ou **Create** com o formulário preenchido pelo arquivo, digitando só o segredo. O fluxo é criado quando todas estão resolvidas; arquivos exportados antes só nomeiam a conexão, e o formulário abre com o nome e o tipo.

**Delete**, no mesmo menu, apaga do servidor o fluxo da aba aberta depois de uma confirmação, publicado ou não, e a tool sai dos assistants que a declaravam. Serve para rascunhos que você não quer mais: um rascunho declarado continua aparecendo como aba até ser apagado.

## Limites

| Variável | Padrão | Limite |
| --- | --- | --- |
| `AGENT_FLOWS_TIMEOUT` | `30s` | uma execução, incluindo a espera por uma vaga |
| `AGENT_FLOWS_MAX_STEPS` | `200` | nós executados numa execução (para ciclos) |
| `AGENT_FLOWS_MAX_MSG_BYTES` | `1MB` | o `msg` passado entre os nós |
| `AGENT_FLOWS_MAX_CONCURRENT` | `20` | execuções ao mesmo tempo; as próximas esperam |
| `AGENT_FLOWS_HTTP_TIMEOUT` | `10s` | uma chamada HTTP, quando o nó não define |
| `AGENT_FLOWS_HTTP_MAX_BYTES` | `1MB` | a resposta lida pelo nó HTTP |
| `AGENT_FLOWS_POSTGRES_STATEMENT_TIMEOUT` | `5s` | um comando SQL |
| `AGENT_FLOWS_POSTGRES_MAX_ROWS` | `1000` | linhas devolvidas (`msg.truncated` quando há mais) |

Passar de um limite encerra a execução com um erro que o modelo recebe (status `limit`). Os nós rodam um por vez, numa única thread; não há ramos em paralelo. A mesma tool call nunca roda duas vezes.

## Segurança

- **Endereços bloqueados (SSRF):** o nó HTTP resolve o host, recusa loopback, redes privadas, link-local (inclusive `169.254.169.254`, os metadados da nuvem) e outros endereços não roteáveis, e conecta no endereço que conferiu. Os redirecionamentos (até 5, só em `GET` e `HEAD`) passam pela mesma checagem. Para chamar uma API da sua rede, liste o host em `AGENT_FLOWS_ALLOWED_HOSTS` (nomes ou IPs exatos).
- **O banco do servidor:** uma conexão Postgres com o mesmo host, porta e banco do `DATABASE_URL` do servidor é recusada. Outro banco no mesmo servidor é permitido.
- **Segredos:** tokens e senhas são cifrados com a mesma chave dos tokens dos bots (`AGENT_SECRETS_KEY` ou `secrets.key`). A API só responde `secret_set: true`.
- **Quem cria fluxos:** qualquer chave da API. Um fluxo alcança o que o servidor alcança, então deixe a rede do servidor limitada ao que os fluxos devem chamar, ou desligue os fluxos com `AGENT_FLOWS_ENABLED=false` (as rotas respondem 404 e nenhum fluxo é oferecido ao modelo). Mais em [Segurança](../security.pt-BR.md).
- **`POST` repetido:** um fluxo roda uma vez por tool call, mas um **Retry** do canal ou uma run nova é outra chamada. Um fluxo que cria algo (um pedido, um pagamento) pode criar duas vezes: envie uma chave de idempotência que a API entenda, como o código do pedido.
- **O que o modelo vê:** o que chega ao Tool output vai para o provedor do modelo. Monte o resultado com Set e devolva só os campos de que a resposta precisa.

## Vindo do Node-RED

| Node-RED | Fluxo de tool |
| --- | --- |
| `http in` + `http response`, chamados pelo `requires_action` da run | gatilho **Tool** e **Tool output**, chamados pelo modelo, sem ida e volta |
| `http request` | **HTTP request**, com o segredo da conexão fora do fluxo |
| `switch`, `change` | **Switch**, **Set** (a mesma ideia de `msg.payload` e propriedades) |
| `postgresql` / `function` com SQL | **Postgres** com `:parâmetros` (o nó **Function** está planejado) |
| barra de debug | aba **Debug** e **Executions** |
| export do `flows.json` | **Export** / **Import** |

Diferenças: ainda não há JavaScript (`function`), nem contexto de fluxo ou global, e as expressões são só caminhos (`{{msg.a.b}}`), não JSONata. Um fluxo roda um nó por vez. Um flow do Node-RED que responde runs pelo `/v1` continua funcionando; passar para um fluxo de tool tira a ida e volta e a espera em `requires_action`.
