# 018 — Streaming das respostas

**Fase:** 15 · **Depende de:** 017 · **Change OpenSpec sugerida:** `chat-streaming`
**Fonte:** `docs/prds/agentcore-master-spec.md` §3 (D-29), §4 Fase 15, §11, §16 (CA-20), §18 (R-19)

## Objetivo

A maior parte do tempo de uma resposta é a geração do modelo, e hoje o front só mostra o texto quando ele termina. Com streaming, as primeiras palavras aparecem em poucas centenas de milissegundos e o resto vai chegando enquanto o modelo escreve. O tempo total é o mesmo; o que muda é o tempo até a primeira palavra (TTFT), que é o que o usuário percebe.

A fase também passa a medir o TTFT: ele entra no `metadata` da resposta e nos eventos `llm_call` da auditoria (017). Assim, dá para comparar modelos e prompts com números.

## Situação atual

- **Respostas:** `POST /chat` e `POST /tools/result` respondem só no fim, com `{"type":"message", ...}` ou `{"type":"tool_call", ...}`.
- **Gateway:** o `LlmGateway` usa só `ChatModel` (síncrono). Os três adaptadores (OpenAI-compatible, Anthropic e Gemini) têm a versão `StreamingChatModel` no LangChain4j.
- **`/v1`:** `stream: true` numa run responde 400 `Streaming is not supported.` (spec `v1-runs`).
- **Proxy do front:** o nginx repassa `/api` com o buffering padrão, o que seguraria os eventos até o fim.

## Escopo

**Dentro:**
- **Pedido com streaming:** `POST /chat` e `POST /tools/result` aceitam `"stream": true`.
  - Sem o campo, nada muda.
  - Com ele, a resposta é `text/event-stream` (SSE).
- **Eventos SSE** (`event:` + `data:` em JSON):
  - `delta` `{"content": "<pedaço>"}`: um pedaço do texto, na ordem;
  - `message`: o mesmo objeto da resposta sem streaming (`type`, `content`, `metadata`), com o texto completo;
  - `tool_call`: o mesmo objeto da resposta sem streaming, quando o modelo pede uma tool do cliente;
  - `error` `{"code", "message"}`: falha depois de o stream começar (timeout, rate limit, erro do provedor);
  - todo stream termina com exatamente um `message`, `tool_call` ou `error`.
- **System tools no meio:** quando o modelo chama uma system tool, o backend a executa e segue para a próxima chamada ao modelo. Os `delta` dessa chamada continuam no mesmo stream.
- **Erros antes do stream** respondem como hoje, com status HTTP e JSON: validação (400), thread inexistente (404), run ativa (400), modelo inválido (400). Como nada é enviado antes do primeiro evento, um erro do modelo antes de qualquer texto (por exemplo, 429 na primeira chamada) também sai em JSON.
- **Gravação:**
  - a mensagem do assistente é gravada inteira, só no fim, como hoje;
  - pedaços não são gravados.
- **Cliente que desconecta:**
  - o backend cancela a geração (`StreamingHandle.cancel()`) e libera o lock da thread;
  - a resposta incompleta não é gravada, e o histórico termina na mensagem do usuário, como numa falha do modelo.
- **Métricas:**
  - `metadata` ganha `ttft_ms` (tempo até o primeiro `delta`), com ou sem streaming;
  - sem streaming, o `ttft_ms` é igual ao `latency_ms`;
  - o evento `llm_call` da auditoria grava `ttft_ms`.
- **Gateway e provedores:**
  - `LlmProvider` ganha `streamingChatModel(modelName)`;
  - `LlmGateway` ganha `stream(...)`, com os mesmos parâmetros, tools e tradução de erros do `chat(...)`;
  - os três adaptadores ganham a versão de streaming.
- **Proxy:**
  - o backend manda `X-Accel-Buffering: no` e `Cache-Control: no-cache` nas respostas SSE;
  - o `nginx.conf.template` desliga o buffering em `/api/`;
  - o servidor de desenvolvimento do Vite repassa sem buffer.
- **Front:**
  - o chat envia `stream: true` e mostra o texto conforme chega, com um cursor enquanto escreve;
  - o `tool_call` aparece como hoje;
  - um `error` aparece na mensagem, sem apagar o texto já recebido;
  - o leitor de SSE é feito sobre `fetch` e `ReadableStream`, porque o `EventSource` não faz `POST` nem manda corpo;
  - a sidebar ganha um interruptor **Stream responses** (ligado por padrão), guardado no navegador.
- **Testes:**
  - MockMvc com um `StubStreamingChatModel`: ordem dos eventos, system tool no meio, `tool_call`, `error` depois de começar, erros antes do stream, cancelamento ao desconectar e `ttft_ms`;
  - Vitest do leitor de SSE (eventos quebrados entre pedaços de rede) e do chat.

**Fora:**
- **Streaming no `/v1`:** `stream: true` nas runs continua 400. Os flows do Node-RED usam polling, e o formato de eventos da OpenAI (`thread.message.delta`, `thread.run.*`) fica para outra fase.
- **Streaming dos argumentos de tool call** (`onPartialToolCall`): o `tool_call` só sai completo.
- **Texto de raciocínio** (`onPartialThinking`).
- **Retomar um stream interrompido.**

## Requisitos

| ID | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-E01 | Pedido com streaming | `POST /chat` e `POST /tools/result` com `stream: true` → `text/event-stream`; sem o campo, a resposta JSON de hoje |
| RF-E02 | Eventos | `delta` em ordem; o stream termina com exatamente um `message`, `tool_call` ou `error`; `message` e `tool_call` iguais aos da resposta sem streaming; a concatenação dos `delta` é igual ao `content` final |
| RF-E03 | System tools | Com uma system tool no meio, os `delta` da chamada seguinte saem no mesmo stream e o resultado final é o mesmo da resposta sem streaming |
| RF-E04 | Erros | Antes do stream: status HTTP e JSON como hoje. Depois: evento `error` com o código do mapeamento do `/chat` (`timeout`, `rate_limit_exceeded`, `server_error`) e fim do stream |
| RF-E05 | Gravação e desconexão | Só a mensagem completa é gravada; o cliente que desconecta cancela a geração, libera a thread e não deixa resposta gravada |
| RF-E06 | TTFT | `metadata.ttft_ms` com e sem streaming; evento `llm_call` da auditoria com `ttft_ms` |
| RF-E07 | Provedores | OpenAI-compatible, Anthropic e Gemini com `StreamingChatModel`; mesmos parâmetros e mesma tradução de erros do `chat` |
| RF-E08 | Proxy | `X-Accel-Buffering: no` no backend; buffering desligado em `/api/` no nginx; o primeiro `delta` chega ao navegador antes do fim da geração |
| RF-E09 | Front | Texto aparece conforme chega; `tool_call` e `error` tratados; interruptor **Stream responses** (ligado por padrão) |
| RF-E10 | Testes e documentação | MockMvc e Vitest; README (contrato síncrono com os eventos), `frontend/README.md` e master spec §11 |

## Detalhes

**Exemplo:**

```
POST /chat
{"conversation_id":"thread_abc","prompt":"resuma o pedido A-1001","assistant_id":"asst_123","stream":true}

event: delta
data: {"content":"O pedido "}

event: delta
data: {"content":"A-1001 foi enviado"}

event: delta
data: {"content":" ontem."}

event: message
data: {"type":"message","content":"O pedido A-1001 foi enviado ontem.","metadata":{"latency_ms":1830,"ttft_ms":410,"total_tokens":512,"model":"openai:gpt-5.4-mini"}}
```

**Fluxo no backend:**

```
POST /chat {stream:true}            (tudo na thread do pedido, que é virtual)
  valida, resolve assistant e modelo, pega o lock da thread   → erros aqui: HTTP + JSON
  loop do AgentRunner com LlmGateway.stream(...)
    onPartialResponse → event: delta   (o primeiro evento define text/event-stream)
    onCompleteResponse:
      system tool  → executa, grava, próxima rodada
      tool cliente → grava, event: tool_call, fim
      texto        → grava, event: message, fim
    onError → event: error, fim (ou JSON, se nada foi enviado ainda)
  cliente desconecta → IOException ao escrever → StreamingHandle.cancel(), o lock é solto
```

- **Um motor só:** o `AgentRunner` recebe um "ouvinte de pedaços". Sem streaming, ele chama o `ChatModel` e não emite nada. Com streaming, ele chama o `StreamingChatModel` e repassa os pedaços. A lógica de rodadas, tools e gravação é a mesma.
- **Formato SSE:** o `data:` é sempre JSON numa linha só. O leitor do front junta os pedaços de rede até a linha em branco que fecha cada evento.

## Critérios de aceite globais cobertos

- **CA-20:** no front, pelo stack do compose (com o nginx no meio), uma pergunta com resposta longa:
  - mostra as primeiras palavras antes do fim da geração;
  - termina com o mesmo texto que o histórico da thread mostra depois;
  - o `ttft_ms` aparece no debug da mensagem e no `GET /audit/events`, menor que o `latency_ms`.

## Arquivos afetados

- **backend:**
  - `llm/LlmProvider`, `llm/LlmGateway` e os adaptadores em `llm/provider`;
  - `engine/AgentRunner` (ouvinte de pedaços e TTFT);
  - `services/ChatService`;
  - `controller/ChatController`, `controller/ToolResultController` e `controller/SseResponse` (escrita SSE);
  - `dto/ChatReply` (`ttft_ms`) e `dto/ChatPromptRequest` / `dto/ToolResultRequest` (`stream`);
  - auditoria (`ttft_ms`);
  - `StubStreamingChatModel` nos testes.
- **front:**
  - novo `services/sse.ts` (leitor de SSE sobre `fetch`);
  - `services/api.ts`, `components/ChatContainer.tsx`, `components/Sidebar.tsx` (interruptor) e `types.ts`;
  - `nginx.conf.template`, `vite.config.ts`;
  - testes.
- **docs:** `README.md` e `frontend/README.md`.
- **specs:** `sync-api` (streaming no `/chat` e no `/tools/result`), `llm-providers` (modelo de streaming), `web-frontend` (texto conforme chega e proxy sem buffer).

## Riscos

- **R-19:**
  - **risco:** proxies no caminho (nginx, Railway, CDN) podem segurar os eventos, e o usuário volta a ver tudo só no fim; conexões longas também caem por timeout do proxy;
  - **mitigação:**
    - `X-Accel-Buffering: no`;
    - buffering desligado no nginx;
    - `proxy_read_timeout` acima do timeout do modelo;
    - o teste do CA-20 passa pelo nginx;
    - o interruptor no front volta para a resposta inteira.
- **Diferença entre provedores:**
  - **risco:** o tamanho dos pedaços e o momento em que o `usage` chega variam por provedor;
  - **mitigação:** o contrato só promete a ordem e a soma dos `delta`, e o `usage` sai no evento final.
- **Custo com cliente que some:** o cancelamento evita pagar pelo resto da geração, mas o provedor pode cobrar o que já gerou.
