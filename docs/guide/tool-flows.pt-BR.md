<p align="right"><a href="tool-flows.md">ENG</a> | <strong>PT</strong></p>

# Fluxos de tools

[← Voltar ao README](../../README.pt-BR.md)

Um fluxo de tool é uma tool que o próprio servidor executa. Quando o modelo a chama, o servidor roda os nós do fluxo (chamar uma API, consultar um banco, escolher um caminho, montar a resposta) e devolve o resultado ao modelo na mesma run. Ninguém preenche resultados: não há `requires_action`, nem no canal, nem no chat, nem no `/v1`.

Os fluxos são montados na tela do canal: abra **Channels**, clique em **2. Run** no diagrama e use a lista **Flows**. Eles também são JSON puro na API (`/flows` e `/flow-connections`), e os dois caminhos editam a mesma coisa.

## Nós

| Nó | O que faz | Saída |
| --- | --- | --- |
| **Tool** (gatilho) | A function que o modelo vê: nome, descrição e argumentos. Todo fluxo tem um | `msg.payload` = os argumentos, já conferidos pelo schema |
| **HTTP request** | `GET`, `POST`, `PUT` ou `DELETE` numa URL ou no caminho de uma conexão, com headers, corpo e timeout | `msg.statusCode`, `msg.headers`, `msg.payload` (JSON quando a resposta é JSON). Um 4xx ou 5xx não é erro |
| **Postgres** | Executa um SQL com parâmetros nomeados (`:id`) numa conexão. Somente leitura por padrão | `msg.payload` = lista de linhas, `msg.rowCount`, `msg.truncated` |
| **Switch** | Compara uma propriedade com regras em ordem, uma saída por regra: `eq`, `neq`, `lt`, `lte`, `gt`, `gte`, `between`, `in`, `contains`, `regex`, `isEmpty`, `isNotEmpty`, `isType` e `else` (a última). A primeira que casar ou todas | o mesmo `msg`, na saída da regra |
| **Set** | Atribui campos do `msg` (valor fixo ou expressão) e remove campos | o `msg` alterado |
| **Tool output** | Encerra o fluxo. O valor do seu caminho (padrão `msg.payload`) é o que o modelo recebe | — |

**Expressões:** campos de texto aceitam `{{msg.payload.id}}`, `{{msg.payload.itens[0].nome}}` e `{{env.NOME}}` (só as variáveis listadas em `AGENT_FLOWS_ENV`). Um campo que é só a expressão mantém o tipo: um número continua número. Dentro de um texto maior, vira texto. Um caminho que não existe fica vazio.

**Porta de erro:** todo nó, menos o gatilho e o Tool output, pode ligar **Error output**. Quando o nó falha (timeout, rede, erro de SQL, endereço bloqueado), o `msg` sai por ela com `msg.error.message` e `msg.error.node`. Sem ela, o fluxo para e o modelo recebe `{"error": "..."}`, e a run continua, para o modelo dizer que não conseguiu consultar.

## Exemplo: consultar um pedido numa API

O assistente responde "cadê meu pedido?" chamando a API da loja.

1. **Conexão.** Em **2. Run**, clique em **Add flow**, adicione um nó **HTTP request** e, em **Connection**, clique em **+**. Nome `API da loja`, base URL `https://api.exemplo.com`, autenticação **Bearer** com o token. **Test** chama um caminho com `GET` e mostra o status. O token fica cifrado no servidor e nunca mais aparece, nem no fluxo, nem nas execuções.
2. **Gatilho.** Clique em **Tool**: nome `consultar_pedido`, descrição "Consulta um pedido pelo código e devolve status, total e data. Use quando o cliente perguntar sobre um pedido.", um argumento `pedido_id`, tipo `string`, obrigatório.
3. **HTTP request:** método `GET`, conexão `API da loja`, caminho `/pedidos/{{msg.payload.pedido_id}}`. Ligue **Error output**.
4. **Switch:** propriedade `msg.statusCode`, regras `between 200 299` e `else`.
5. **Set** na saída `else`: `msg.payload` = `{"encontrado": false, "mensagem": "Pedido não encontrado"}`. Um segundo **Set** na porta de erro do HTTP: `msg.payload` = `{"encontrado": false, "mensagem": "Não consegui falar com a loja: {{msg.error.message}}"}`.
6. **Tool output** depois da primeira regra do Switch e depois dos dois Set.
7. **Save** e **Test**: o formulário pede o `pedido_id`, os nós ficam verdes ou vermelhos, o caminho percorrido é destacado, e clicar num nó mostra o que entrou e o que saiu. A aba **Debug** lista o `msg.payload` de cada nó.
8. **Publish.** O fluxo é publicado e a function entra nas tools do assistant do canal. A partir daí, uma mensagem no canal como "cadê o pedido A1002?" faz o modelo chamar `consultar_pedido`, e a resposta já vem com os dados.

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

Depois, `POST /flows/{id}/publish`, e declare uma `function` com o mesmo nome no assistant (a tela faz isso por você).

### Variação: a mesma consulta no Postgres

Troque o nó HTTP por um nó **Postgres** numa conexão Postgres (host, porta, banco, usuário, senha e SSL; use um usuário que só pode fazer `SELECT`):

```sql
select id, status, total, criado_em
from pedidos
where id = upper(:pedido_id)
```

com o parâmetro `pedido_id` ← `{{msg.payload.pedido_id}}`. O valor vai ao banco como parâmetro, nunca colado no SQL, e um SQL com `{{` é recusado ao salvar. O Switch olha `msg.rowCount` (`eq 0` → "não encontrado", `else` → Tool output com o caminho `msg.payload[0]`).

Números vêm como números JSON, datas como texto ISO 8601, `json` e `jsonb` como objetos. **Read only** vem ligado: a consulta roda numa transação somente leitura, e um `insert`, `update` ou `delete` falha e vai para a porta de erro. Desligue só nos nós que precisam gravar.

## Publicação, versões e o assistant

- **Rascunho e versões:** salvar muda o rascunho. **Publish** congela o rascunho como versão 1, 2, 3…, e o modelo sempre roda a última versão publicada. Editar um fluxo publicado não muda o que o modelo roda até publicar de novo.
- **O assistant:** um fluxo roda para um assistant que declara uma `function` com o nome da tool do fluxo. O **Publish** da tela a acrescenta ao assistant do canal; **Remove from assistant** a tira e mantém o fluxo publicado para outros assistants. Vale para todo uso do assistant: este canal, outros canais, o chat e o `/v1`.
- **O catálogo:** um fluxo publicado aparece em `GET /tools` com `kind: "flow"`, e o nome fica reservado: uma tool ou outro fluxo com o mesmo nome é recusado com 409. **Unpublish** libera o nome, e uma function declarada com ele volta a ser tool do cliente.
- **Turno misto:** quando o modelo chama um fluxo e uma tool do cliente no mesmo turno, o fluxo roda no servidor e só a tool do cliente vai para `requires_action`.

## Execuções e depuração

- **Executions** (no editor) lista as execuções, da mais nova para a mais velha: testes do rascunho e chamadas de conversas, com a versão, a duração, o status (success, error, limit) e o link para a thread. **Only errors** filtra as falhas. Abrir uma pinta o caminho que ela fez.
- **Debug:** o botão de inseto num nó escolhe quais nós aparecem na aba **Debug** (nenhum escolhido = todos). Ela lista o `msg.payload`, ou o `msg` inteiro, que saiu de cada nó, em ordem.
- Cada passo guarda entrada e saída, cortadas em 64 KB, com os segredos das conexões trocados por `***`. As execuções são apagadas depois de `AGENT_FLOWS_EXECUTION_RETENTION` (30 dias) e junto com a thread.
- Cada chamada de fluxo é um evento `tool_call` com `outcome: "flow"` e a duração em `latency_ms`, em `GET /audit/events`.

## Exportar e importar

**Export** baixa `<tool>.flow.json` com o fluxo como está na tela e as conexões que ele usa como referência (id, nome e tipo: sem host, usuário nem segredo). **Import**, ao lado de **Add flow**, cria um rascunho novo a partir desse arquivo (ou de um corpo do `POST /flows`), ligando cada nó à conexão local de mesmo nome e tipo. Se uma conexão não existir aqui, a importação é recusada e lista as que precisam ser criadas antes.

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
- **Quem cria fluxos:** qualquer chave da API. Um fluxo alcança o que o servidor alcança, então deixe a rede do servidor limitada ao que os fluxos devem chamar, ou desligue os fluxos com `AGENT_FLOWS_ENABLED=false` (as rotas respondem 404 e nenhum fluxo é oferecido ao modelo). Mais em [Segurança](../security.md).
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
