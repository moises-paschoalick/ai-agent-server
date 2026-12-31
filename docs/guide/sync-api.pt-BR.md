<p align="right"><a href="sync-api.md">ENG</a> | <strong>PT</strong></p>

# API síncrona

[← Voltar ao README](../../README.pt-BR.md)

## TL;DR

- **O que é:** um `POST /chat`, e a resposta vem no retorno, ou em pedaços com `"stream": true`.
- **Como:** `POST /threads` cria a conversa; `POST /chat` envia `conversation_id`, `prompt` e, se quiser, `assistant_id`.
- **Client tools:** quando a resposta é um `tool_call`, envie o resultado para `POST /tools/result`.
- **Use o `/v1`** para reaproveitar código escrito para a OpenAI.

## Por que uma API síncrona

A Assistants API da OpenAI não tem `/chat`: essa é uma API deste servidor. As rotas `/v1` copiam a OpenAI para que um código escrito para ela funcione trocando só o endereço e a chave; o `/chat` existe para todo o resto, que quer uma resposta e não um protocolo.

| | `/chat` (API síncrona) | `/v1` (Assistants API) |
| --- | --- | --- |
| Chamadas por mensagem | 1 (`POST /chat`), ou 2 com uma tool do cliente (`POST /tools/result`) | 3 ou mais: adicionar a mensagem, criar a run, consultar o status até terminar, ler as mensagens |
| A resposta | vem na resposta do pedido | lida depois em `GET /v1/threads/{id}/messages` |
| Espera | o pedido fica aberto até a resposta; `"stream": true` manda o texto enquanto é escrito | consultas repetidas (`create_and_poll` no SDK); sem streaming |
| Tool do cliente | a resposta é um `tool_call`; o resultado vai para `/tools/result` | a run vai para `requires_action`; manda `submit_tool_outputs` e consulta de novo |
| Sem assistant | sim: o prompt, o modelo e o catálogo de tools globais do playground | não: `assistant_id` é obrigatório |
| Arquivos e imagens | no pedido (`images`, e `files` com PDF e áudio) | imagens como partes `image_url` com data URL em base64; arquivos não (`attachments` é recusado) |
| Quem usa | o próprio playground, n8n ou Make com um nó HTTP, um widget de chat, uma integração de WhatsApp ou ERP, `curl` | os SDKs da OpenAI, código e fluxos feitos para a OpenAI |

As duas APIs trabalham sobre as mesmas conversas e assistants: `conversation_id` na API síncrona e `thread_id` no `/v1` são o mesmo id da mesma thread. Uma conversa começada pelo `/chat` pode continuar com uma run do `/v1` e vice-versa, e as duas viram runs no log. Use o `/chat` numa integração nova que só precisa de respostas; use o `/v1` para reaproveitar código ou fluxos feitos para a OpenAI.

## Rotas

Referência completa, com exemplos de pedidos e respostas (em inglês): [`docs/collection/`](../collection/), com um arquivo OpenAPI (`openapi.yaml`, para Theneo, Swagger UI e ferramentas parecidas) e uma coleção do Postman que roda de ponta a ponta.

| Método | Caminho | Descrição |
| --- | --- | --- |
| `GET` | `/health` | verificação aberta de que o servidor está no ar → `{"status":"UP"}` (sem chave) |
| `POST` | `/threads` | cria uma conversa → `{"conversation_id":"thread_..."}` |
| `GET` | `/threads` | lista os ids das conversas |
| `GET` | `/threads/summaries` | todas as conversas, da atividade mais recente à mais antiga: `conversation_id`, `created_at`, `assistant_id` (o último assistant que respondeu), `title` (primeira mensagem do usuário, 80 caracteres), `message_count`, `last_activity_at`, `contact` (o contato do canal que a usa agora: `channel_id`, `id`, `name`; ou null) |
| `GET` | `/threads/{id}/history` | mensagens de uma conversa (404 se não existir) |
| `POST` | `/threads/{id}/stop` | para a resposta em andamento na conversa (veja [Parar uma resposta](#parar-uma-resposta)) |
| `DELETE` | `/threads/{id}` | apaga → `{"message":"Thread deleted"}` (404 se não existir) |
| `POST` | `/chat` | `{"conversation_id","prompt","assistant_id"?,"images"?,"files"?}` ([arquivos](#arquivos-no-chat)) → `message` ou `tool_call` (veja abaixo); 404 se a conversa ou o assistant não existir; 429/502/504 em erros do LLM |
| `POST` | `/tools/result` | `{"conversation_id","tool_name","tool_output","tool_call_id"?}` → o próximo `tool_call` ou a resposta retomada |
| `GET` | `/playground/messages` | as runs do `/chat` feitas com a chave do playground, mais recentes primeiro: input, status, tools chamadas (e quantas falharam), começo da resposta; `assistant_id` (ou `none`), `limit` (padrão 50, até 100), `before` |
| `GET` | `/api-runs` | as runs de programas (`/chat` com uma chave de `AGENT_API_KEYS` e toda run do `/v1`), mais recentes primeiro: os mesmos campos, mais `entry` (`chat` ou `v1`), `caller` (o hash da chave) e `playground_key`; filtros `assistant_id`, `caller`, `limit`, `before` ([guia](telegram.pt-BR.md#api)) |
| `GET` / `PUT` | `/system-prompt` | `{"system_prompt"}` usado pelo `/chat` sem `assistant_id` (na memória; `""` = nenhum) |
| `GET` / `PUT` | `/model` | `{"model"}` usado pelo `/chat` sem `assistant_id` (na memória; `""` = `AGENT_LLM_DEFAULT`) |
| `GET` | `/models` | modelos para escolher: o padrão, os apelidos e depois `AGENT_<PROVIDER>_MODELS` de cada provedor ativo (por exemplo, `["openai:gpt-5.4-mini","fast","openai:gpt-5.4"]`) |
| `GET` | `/tools` | todas as tools que o modelo pode chamar, cada uma com `kind` `dynamic` ou `system` |
| `GET` | `/tools/{name}` | uma tool (404 se não existir) |
| `POST` | `/tools` | cria uma tool dinâmica → 201 |
| `PUT` | `/tools/{name}` | substitui uma tool dinâmica (o nome não pode mudar) |
| `DELETE` | `/tools/{name}` | apaga uma tool dinâmica → `{"message":"Tool deleted"}` |
| `POST` | `/tools/generate` | `{"description","model"?}` → uma tool sugerida pelo modelo, `{"name","description","parameters"}`; nada é salvo |
| `GET` / `POST` | `/channels` | lista ou cria canais: [Telegram](telegram.pt-BR.md), [WhatsApp](whatsapp.pt-BR.md) ou [chat web](web-channel.pt-BR.md) (só o início e o fim dos tokens são devolvidos) |
| `GET` / `POST` / `DELETE` | `/channels/{id}` | lê, altera (só os campos enviados) ou apaga um canal |
| `POST` | `/channels/{id}/activate`, `/channels/{id}/deactivate` | começa ou para de receber; no Telegram, 409 se o bot tiver um webhook, a menos que se envie `{"replace_webhook":true}` |
| `GET` | `/channels/{id}/contacts` | quem escreveu para o canal, do mais recente ao mais antigo, com o `thread_id` de cada um; `limit` e `after` |
| `POST` | `/channels/{id}/contacts/{id}` | `{"thread_id"}`: a thread das próximas mensagens do contato, ou null para começar uma nova; 409 se ela tiver a conversa de outro contato |
| `GET` | `/channels/{id}/messages` | mensagens recebidas, da mais nova à mais antiga, com o estado de `message`, `run` e `output`; `limit` e `after` |
| `POST` | `/channels/{id}/messages/{id}/cancel`, `.../retry` | cancela uma mensagem ou tenta de novo; 409 quando não é possível |
| `GET` | `/audit/events` | auditoria, do evento mais novo ao mais antigo; filtros `thread_id`, `run_id`, `assistant_id`, `type`, `since` (ISO-8601) e `limit` (1–500, padrão 50); veja [Auditoria](configuration.pt-BR.md#auditoria) |

```bash
ID=$(curl -s -H "Authorization: Bearer $KEY" -X POST http://localhost:8947/threads | sed 's/.*"conversation_id":"\([^"]*\)".*/\1/')
curl -s -H "Authorization: Bearer $KEY" -X POST http://localhost:8947/chat \
  -H "Content-Type: application/json" \
  -d "{\"conversation_id\":\"$ID\",\"prompt\":\"hello\"}"
curl -s -H "Authorization: Bearer $KEY" http://localhost:8947/threads/$ID/history
```

Respostas de `/chat` e `/tools/result`:

```json
{"type":"message","content":"...","metadata":{"latency_ms":812,"ttft_ms":812,"total_tokens":143,"model":"gpt-5.4-mini-..."}}
{"type":"tool_call","tool":"get_order_status","tool_input":{"order_id":"A-1001"},"tool_call_id":"call_..."}
```

`ttft_ms` é o tempo até o primeiro pedaço de texto; sem streaming, é igual a `latency_ms`.

#### Streaming

Com `"stream": true` no corpo de `/chat` ou `/tools/result`, a resposta é `text/event-stream` (server-sent events): um `delta` para cada pedaço de texto que o modelo escreve e, depois, exatamente um `message`, `tool_call` ou `error`. `message` e `tool_call` são os mesmos objetos de cima, e os pedaços `delta` somados formam o `content` final. Quando o modelo chama uma tool de sistema no meio, o texto da chamada seguinte continua no mesmo stream.

```bash
curl -N -H "Authorization: Bearer $KEY" -X POST http://localhost:8947/chat -H "Content-Type: application/json" \
  -d "{\"conversation_id\":\"$ID\",\"prompt\":\"tell me a short story\",\"stream\":true}"
# event: delta
# data: {"content":"Once "}
#
# event: delta
# data: {"content":"upon a time"}
# ...
# event: message
# data: {"type":"message","content":"Once upon a time...","metadata":{"latency_ms":1830,"ttft_ms":410,...}}
```

- **Erros antes do primeiro evento** são o JSON de sempre, com o status HTTP: corpo inválido (400), thread ou assistant inexistente (404), run ativa (400) e também um erro do modelo antes de qualquer texto (429, 502, 504). Nada é enviado até o primeiro evento.
- **Erros depois dele** são um evento `error`, `{"code","message"}`, com os códigos acima (`timeout`, `rate_limit_exceeded`, `server_error`), e o stream termina.
- Um cliente que se desconecta para a geração e libera a thread para a próxima mensagem; o texto até ali é salvo como uma resposta parada (veja [abaixo](#parar-uma-resposta)).
- Atrás de um proxy, desligue o buffer de respostas nessas rotas; o servidor envia `X-Accel-Buffering: no` e `Cache-Control: no-cache`, e o nginx do frontend já está configurado.
- As runs do `/v1` não têm streaming (veja a [API `/v1`](assistants-api.pt-BR.md#diferenças-conhecidas-em-relação-à-openai)).
- Exemplos de clientes (curl, JavaScript com `fetch`, Python) e os detalhes: [`docs/streaming-sse.md`](../streaming-sse.md).

### Parar uma resposta

`POST /threads/{id}/stop` para a resposta em andamento de um `/chat` ou `/tools/result`, com ou sem streaming. A rota responde na hora com `{"run_id","stopped"}`; `stopped` é `false` quando não havia o que parar.

- **O pedido parado** termina com 200 e um `message`: o texto escrito até ali em `content` e `incomplete_reason` `run_cancelled`.
- **O texto** fica no histórico com o mesmo `incomplete_reason`, mas o modelo não o recebe nas mensagens seguintes. Um cliente que fecha o stream tem o mesmo efeito.
- **Limite de tokens:** uma resposta que chega a `AGENT_LLM_MAX_TOKENS` termina com `incomplete_reason` `max_completion_tokens`.
- **Custos:** o provedor não informa os tokens de uma chamada parada, então Costs mostra menos do que foi gasto.

Ciclo de uma tool do cliente:

```bash
curl -s -H "Authorization: Bearer $KEY" -X POST http://localhost:8947/chat -H "Content-Type: application/json" \
  -d "{\"conversation_id\":\"$ID\",\"prompt\":\"What is the status of order A-1001?\"}"
# -> {"type":"tool_call","tool":"get_order_status","tool_input":{"order_id":"A-1001"},"tool_call_id":"call_..."}
curl -s -H "Authorization: Bearer $KEY" -X POST http://localhost:8947/tools/result -H "Content-Type: application/json" \
  -d "{\"conversation_id\":\"$ID\",\"tool_name\":\"get_order_status\",\"tool_output\":\"shipped\"}"
# -> {"type":"message","content":"Your order A-1001 has been shipped.", ...}
```

### Arquivos no chat

`files` envia áudio (MP3, M4A, OGG, WAV, WebM ou FLAC) e PDF em uma mensagem do `/chat`, com ou sem `prompt` e streaming. Cada arquivo vira texto antes de o assistant ser chamado, então o assistant não precisa de um modelo especial, e o texto fica na conversa para as próximas perguntas.

```bash
curl -s -H "Authorization: Bearer $KEY" -X POST http://localhost:8947/chat -H "Content-Type: application/json" -d @- <<EOF
{"conversation_id": "$THREAD", "prompt": "What is the total?",
 "files": [{"name": "invoice.pdf", "data": "data:application/pdf;base64,$(base64 -w0 invoice.pdf)"}]}
EOF
```

| Arquivo | Lido por | Limites |
| --- | --- | --- |
| Áudio | `transcription_model`, obrigatório: `openai:...`, por exemplo `openai:gpt-4o-mini-transcribe` | 20 MB |
| Página de PDF com texto | o servidor, sem modelo | 10 MB e 100 páginas por PDF; o texto é cortado em 100.000 caracteres |
| Página de PDF escaneada | `image_model`, qualquer `provedor:modelo` que leia imagens; sem ele, a página é marcada como não lida | 10 páginas escaneadas por PDF, uma chamada paga para cada |

- **Limites de uma mensagem:** 4 arquivos e 20 MB, contando as imagens.
- **Falha:** quando um arquivo não pode ser lido, a resposta é um erro com o nome dele e o motivo, e nada é guardado.
- **Armazenamento:** o original fica guardado com a thread e é apagado com ela. `GET /threads/{id}/history` lista cada arquivo com o caminho `/media/{id}` e o texto extraído dele. No `/v1`, a mensagem tem esse texto como conteúdo.
- **No playground:** anexe, arraste ou grave um arquivo na caixa de mensagem e escolha os modelos em **Files in the chat**, no painel esquerdo. Gravar exige HTTPS ou `localhost`.

### Como o `/chat` funciona

1. Uma chamada de tool do cliente que ficou pendente no turno anterior é encerrada com `Tool call not executed.`
2. A mensagem do usuário é guardada, e o histórico e todas as tools do catálogo vão para o modelo padrão.
3. As tools de sistema (por exemplo, `get_current_datetime` e `calculate`) rodam no servidor, e o modelo é chamado de novo, até `AGENT_MAX_TOOL_ROUNDS` rodadas.
4. Uma resposta em texto volta como `message`. Uma tool do cliente volta como `tool_call`; envie o resultado para `/tools/result` (`tool_output` pode ser `""`; sem `tool_call_id`, vale a chamada pendente mais antiga).
5. Várias tools do cliente em um turno são entregues uma por resposta; o modelo só é chamado de novo quando todas têm resultado.

Regras de `/tools/result`: sem `tool_output` ou `tool_name` → 400; `tool_name` diferente da chamada pendente → 400; nenhuma chamada pendente, ou `tool_call_id` que não está pendente → 409. As rodadas de tools contam desde a última mensagem do usuário, inclusive nos turnos retomados.

`/threads/{id}/history` lista só as mensagens do usuário e as respostas em texto; as chamadas de tools ficam internas.

**Toda mensagem é uma run.** Cada `/chat` aceito é gravado como uma run da thread com `metadata.source` `playground` (e `metadata.user_message_id`, a mensagem que a começou): `completed`, `incomplete`, `failed` (a resposta de erro é a mesma de antes), `cancelled` (o cliente de um streaming saiu) ou `requires_action` (tool do cliente), com o uso das chamadas ao modelo. O `/tools/result` continua a mesma run. Leia como qualquer run: `GET /v1/threads/{id}/runs` e `/v1/threads/{id}/runs/{run_id}/steps` (as tools, com argumentos, resultado, tipo e tempo). Uma run do playground nunca bloqueia a thread e não expira: um `/chat` novo, ou uma mensagem ou run do `/v1`, encerra como `cancelled` a que espera uma tool do cliente. A run grava também o hash da chave que a enviou: a tela de Channels lista as da chave do playground em **Playground** ([guia](telegram.pt-BR.md#playground)) e as de outras chaves em **API** ([guia](telegram.pt-BR.md#api)). Toda run mantém `metadata.source` `playground`, qualquer que seja a chave.

Como na OpenAI, uma thread não pertence a nenhum assistant: ela só guarda a conversa. Um `/chat` com `assistant_id` funciona como uma run do `/v1`: aquela mensagem usa o modelo, as instruções, as tools, a `temperature` e o `top_p` do assistant, lidos a cada chamada, no lugar do prompt global, do modelo global e do catálogo `/tools`, e a resposta é registrada com aquele `assistant_id`. O `/tools/result` continua com o assistant do turno que pediu a tool (404 se ele foi apagado nesse meio-tempo). As tools `function` do assistant são tools do cliente, como em uma run. Assistants diferentes podem responder na mesma thread; o modelo sempre recebe o histórico inteiro.

### Tools

As tools dinâmicas são executadas pelo cliente; as tools de sistema (veja abaixo) rodam no servidor e não podem ser alteradas nem removidas (409). `parameters` é um objeto JSON Schema, guardado exatamente como foi enviado; `enum`, objetos aninhados, arrays e tipos que aceitam null (`["string","null"]`) são suportados.

```bash
curl -s -H "Authorization: Bearer $KEY" -X POST http://localhost:8947/tools -H "Content-Type: application/json" -d '{
  "name": "get_invoice",
  "description": "Get a fictitious invoice",
  "parameters": {
    "type": "object",
    "properties": {
      "invoice_id": {"type": "string"},
      "currency": {"type": ["string", "null"], "enum": ["BRL", "USD", null]}
    },
    "required": ["invoice_id"]
  }
}'
curl -s -H "Authorization: Bearer $KEY" http://localhost:8947/tools/get_invoice
curl -s -H "Authorization: Bearer $KEY" -X DELETE http://localhost:8947/tools/get_invoice
```

Nomes: de 1 a 64 letras, dígitos, `_` ou `-`, sem repetição entre tools dinâmicas e de sistema (senão, 409).

O catálogo é salvo em `data/tools.json` (gravação atômica). Na primeira subida, ele é criado com tools fictícias de exemplo (`get_weather`, `get_order_status`, `list_orders`). Para recomeçar, pare a aplicação e apague `data/tools.json`. Um arquivo ilegível é guardado como `tools.json.invalid-<epoch>` na gravação seguinte.

#### Gerar uma tool com o modelo

`POST /tools/generate` transforma uma descrição comum em uma definição de tool, usando `model` ou, se ele estiver vazio, o [modelo recomendado](configuration.pt-BR.md#modelos-recomendados) do provedor padrão. Nada é salvo: o cliente revisa o resultado e o cria com `POST /tools` ou o coloca em um assistant.

```bash
curl -s -H "Authorization: Bearer $KEY" -X POST http://localhost:8947/tools/generate -H "Content-Type: application/json" \
  -d '{"description":"looks up the status of an order by its number"}'
# {"name":"get_order_status","description":"...","parameters":{"type":"object","properties":{"order_id":{...}},"required":["order_id"]}}
```

A resposta é conferida com as regras do catálogo (nome, não repetir o de uma tool de sistema, schema de `parameters` com raiz `object`). Uma resposta inválida ganha mais uma tentativa, com o motivo; uma segunda resposta inválida devolve 502 `server_error` com esse motivo. Uma `description` em branco ou com mais de 2.000 caracteres, ou um modelo de provedor inativo, devolve 400 sem chamar o modelo. Cada geração custa uma ou duas chamadas ao modelo.

#### Tools de sistema

Elas rodam no servidor, são determinísticas e nunca acessam outros sistemas (o que chama uma API externa continua sendo tool do cliente, por exemplo em um flow do Node-RED). Uma falha volta para o modelo como `Error: <motivo>`, para ele poder corrigir a chamada.

| Tool | Argumentos | Exemplo → resultado |
| --- | --- | --- |
| `get_current_datetime` | nenhum | `2026-10-27T15:00:00-03:00` (em `AGENT_TIMEZONE`) |
| `calculate` | `expression`: `+ - * / ^`, parênteses, `round(x[, n])`, `floor`, `ceil`, `abs`, `sqrt`, `min`, `max` | `round((1250*0.15)+32, 2)` → `219.5`; decimais exatos (`0.1+0.2` → `0.3`), sem `eval` |
| `date_calc` | `operation` `add` (`date`, `amount`, `unit`) ou `diff` (`start`, `end`, `unit`); `unit` days, weeks, months, years (só em `add`), business_days; `holidays` `BR` (padrão) ou `none` | `add` de 5 `business_days` a partir de `2026-12-18` → `{"result":"2026-12-28","weekday":"monday"}` (pula o Natal) |
| `convert_timezone` | `to` (IANA), `datetime` (vazio = agora), `from` (padrão `AGENT_TIMEZONE`, ignorado quando `datetime` traz o fuso) | `2026-10-27T15:00:00` de `America/Sao_Paulo` para `Europe/Lisbon` → `2026-10-27T18:00:00Z` |

Os dias úteis pulam os fins de semana e os feriados nacionais do Brasil (1/1, Sexta-feira Santa, 21/4, 1/5, 7/9, 12/10, 2/11, 15/11, 20/11, 25/12); Carnaval e Corpus Christi são pontos facultativos e contam como dias úteis.

Um assistant declara uma tool de sistema como uma tool `function` com o nome dela, por exemplo `{"type":"function","function":{"name":"calculate"}}` (descrição e parâmetros são opcionais e ignorados: a definição do servidor é a que vai para o modelo, e a chamada nunca vira `requires_action`). Com `AGENT_SYSTEM_TOOLS_MODE=all` (padrão), toda execução recebe todas as tools de sistema, como antes. Com `declared`, uma run ou um `/chat` com `assistant_id` recebe só as declaradas; o `/chat` sem assistant sempre recebe todas. Para passar uma instalação existente para `declared`, primeiro declare as tools de que cada assistant precisa (o editor do frontend tem uma caixa de seleção para cada tool de sistema) e só depois mude a variável, ou esses assistants perdem `get_current_datetime`.

### Erros

Todo erro é JSON, nunca HTML. Rotas síncronas:

```json
{"error":{"message":"No thread found with id 'thread_x'.","code":"not_found"}}
```

As rotas em `/v1/` usam o formato da OpenAI (`type`: `invalid_request_error`, `rate_limit_error` ou `server_error`; `param` diz qual campo causou o erro ou é `null`):

```json
{"error":{"message":"model is required","type":"invalid_request_error","param":"model","code":"invalid_request"}}
```

| Status | `code` |
| --- | --- |
| 400 | `invalid_request` |
| 400 | `tools_not_supported` |
| 401 | `invalid_api_key` |
| 404 | `not_found` |
| 405 | `method_not_allowed` |
| 409 | `conflict` |
| 429 | `rate_limit_exceeded` |
| 500 | `server_error` |
| 502 | `server_error` |
| 504 | `timeout` |
