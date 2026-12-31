# Como usar a API com streaming (SSE)

## TL;DR

- **Como:** acrescente `"stream": true` ao `POST /chat` ou ao `POST /tools/result`.
- **O que chega:** vários `delta` com pedaços do texto e, no fim, um `message`, `tool_call` ou `error`.
- **O `/v1` não faz streaming.**

---

Com streaming, o texto da resposta chega em pedaços enquanto o modelo escreve, em vez de chegar inteiro no fim. O tempo total é o mesmo, mas as primeiras palavras aparecem em poucas centenas de milissegundos.

Vale para o contrato síncrono: `POST /chat` e `POST /tools/result`. O `/v1` (compatível com a OpenAI) não faz streaming: `stream: true` numa run responde 400.

## 1. Pedido

É o mesmo pedido de sempre, com `"stream": true` no corpo e a mesma autenticação (`Authorization: Bearer <chave>`):

```http
POST /chat
Content-Type: application/json
Authorization: Bearer <chave>

{"conversation_id": "thread_abc", "prompt": "conte uma história curta", "assistant_id": "asst_123", "stream": true}
```

```http
POST /tools/result
Content-Type: application/json
Authorization: Bearer <chave>

{"conversation_id": "thread_abc", "tool_name": "get_order_status", "tool_output": "shipped", "tool_call_id": "call_1", "stream": true}
```

Sem `stream`, ou com `false`, a resposta é o JSON de sempre.

## 2. Resposta

A resposta é `200`, com `Content-Type: text/event-stream`. Cada evento tem uma linha `event:`, uma linha `data:` com JSON e termina com uma linha em branco:

```
event: delta
data: {"content":"Era uma "}

event: delta
data: {"content":"vez um gato"}

event: message
data: {"type":"message","content":"Era uma vez um gato...","metadata":{"latency_ms":1830,"ttft_ms":410,"total_tokens":512,"model":"gpt-5.4-mini"}}

```

| Evento | Quando | `data` |
| --- | --- | --- |
| `delta` | a cada pedaço de texto, em ordem | `{"content": "..."}` |
| `message` | fim: resposta em texto | o mesmo objeto da resposta sem streaming |
| `tool_call` | fim: o modelo pediu uma tool do cliente | o mesmo objeto da resposta sem streaming |
| `error` | fim: o modelo falhou depois de o stream começar | `{"code": "...", "message": "..."}` |

**O que é garantido:**
- Todo stream termina com **exatamente um** `message`, `tool_call` ou `error`.
- A soma dos `delta` é igual ao `content` do `message`.
- Quando o modelo usa uma system tool no meio (como `calculate`), o texto da chamada seguinte continua no mesmo stream.
- `metadata.ttft_ms` é o tempo até o primeiro pedaço; `latency_ms`, o tempo total. Sem streaming, os dois são iguais.

## 3. Erros

| Momento | Como chega |
| --- | --- |
| Antes do primeiro evento | JSON comum com o status HTTP, como sem streaming: corpo inválido (400), thread ou assistant inexistente (404), run ativa na thread (400), erro do modelo antes de qualquer texto (429, 502, 504) |
| Depois do primeiro evento | evento `error` com `code` `timeout`, `rate_limit_exceeded` ou `server_error`, e o stream termina |

Por isso o cliente deve olhar o status e o `Content-Type` antes de ler o stream. Se não vier `200 text/event-stream`, leia o corpo como JSON de erro.

## 4. Gravação e desconexão

- A resposta é gravada na thread de uma vez, no fim. Os pedaços não são gravados um a um.
- **Parar:** `POST /threads/{id}/stop` para a resposta em andamento. O stream termina com um `message` normal, com o texto recebido até ali e `incomplete_reason` `run_cancelled`.
- **Desconexão:** se o cliente fecha a conexão no meio, o servidor também para a geração, grava o texto recebido e libera a thread para a próxima mensagem.
- Um texto interrompido aparece no histórico com `incomplete_reason` `run_cancelled`, mas não é enviado ao modelo nas mensagens seguintes.

## 5. Exemplos

### curl

O `-N` desliga o buffer do curl, para os eventos aparecerem conforme chegam:

```bash
curl -N -X POST http://localhost:8947/chat \
  -H "Authorization: Bearer $KEY" -H "Content-Type: application/json" \
  -d '{"conversation_id":"'"$ID"'","prompt":"conte uma história curta","stream":true}'
```

### JavaScript (navegador ou Node 18+)

O `EventSource` do navegador só faz `GET` e não manda corpo, então a leitura é feita com `fetch`:

```js
// base: '/api' no front (o proxy põe a chave) ou 'http://localhost:8947' fora dele, com
// headers = { Authorization: `Bearer ${KEY}` }. Nunca ponha a chave em código que roda no navegador.
async function chatStream(base, headers, conversationId, prompt, onDelta, signal) {
  const res = await fetch(`${base}/chat`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', ...headers },
    body: JSON.stringify({ conversation_id: conversationId, prompt, stream: true }),
    signal, // AbortController: abortar cancela a geração no servidor
  });
  if (!res.ok || !res.headers.get('content-type')?.startsWith('text/event-stream')) {
    const body = await res.json().catch(() => ({}));
    throw new Error(body?.error?.message ?? `HTTP ${res.status}`); // erro antes do stream
  }

  const reader = res.body.getReader();
  const decoder = new TextDecoder();
  let buffer = '';
  let final;
  for (;;) {
    const { value, done } = await reader.read();
    if (done) break;
    buffer += decoder.decode(value, { stream: true });
    let end;
    while ((end = buffer.indexOf('\n\n')) >= 0) { // um evento termina na linha em branco
      const block = buffer.slice(0, end);
      buffer = buffer.slice(end + 2);
      const event = /^event: (.*)$/m.exec(block)?.[1];
      const data = JSON.parse(/^data: (.*)$/m.exec(block)?.[1] ?? 'null');
      if (event === 'delta') onDelta(data.content);
      else final = { event, data };
    }
  }
  if (final?.event === 'error') throw new Error(final.data.message);
  return final.data; // {type: "message", ...} ou {type: "tool_call", ...}
}

// uso no Node 18+
const reply = await chatStream('http://localhost:8947', { Authorization: `Bearer ${process.env.KEY}` },
  'thread_abc', 'conte uma história', text => process.stdout.write(text));
```

Guarde o texto entre leituras (`buffer`): um pedaço de rede pode cortar um evento no meio, ou trazer vários de uma vez. O front do projeto usa a mesma lógica, em `frontend/services/sse.ts`.

### Python (requests)

```python
import json, requests

def chat_stream(base, key, conversation_id, prompt, on_delta):
    with requests.post(f"{base}/chat", stream=True, timeout=(5, 300),
                       headers={"Authorization": f"Bearer {key}"},
                       json={"conversation_id": conversation_id, "prompt": prompt, "stream": True}) as res:
        if res.status_code != 200 or not res.headers.get("Content-Type", "").startswith("text/event-stream"):
            raise RuntimeError(res.json()["error"]["message"])  # erro antes do stream
        event = None
        for line in res.iter_lines(decode_unicode=True):
            if line.startswith("event: "):
                event = line[7:]
            elif line.startswith("data: "):
                data = json.loads(line[6:])
                if event == "delta":
                    on_delta(data["content"])
                elif event == "error":
                    raise RuntimeError(data["message"])
                else:
                    return data  # message ou tool_call
```

## 6. Ciclo com tool do cliente

Funciona igual ao modo sem streaming:
1. `POST /chat` com `stream: true` termina com um evento `tool_call`.
2. O cliente executa a tool.
3. `POST /tools/result` com `stream: true` devolve a continuação da resposta, também em pedaços.

## 7. Proxies

Proxies que guardam a resposta em buffer seguram os eventos, e o texto volta a aparecer só no fim.
- O servidor manda `X-Accel-Buffering: no` e `Cache-Control: no-cache`.
- O nginx do front do projeto já tem `proxy_buffering off` e `proxy_read_timeout 300s` em `/api/`.
- Em outro proxy, desligue o buffer nessas rotas e use um tempo limite de leitura maior que o do modelo (`AGENT_LLM_TIMEOUT`, padrão 60 s, por chamada).

## 8. Medir

`GET /audit/events?thread_id=<id>&type=llm_call` mostra, para cada chamada ao modelo, `ttft_ms` (até o primeiro pedaço) e `latency_ms` (total). É o jeito de comparar modelos e prompts pelo que o usuário sente.
