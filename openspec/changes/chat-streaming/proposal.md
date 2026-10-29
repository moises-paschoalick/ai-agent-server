# Proposal

## Why

O maior tempo de uma resposta é a geração do modelo, e hoje o front só mostra o texto quando ela termina. Com streaming, as primeiras palavras aparecem em poucas centenas de milissegundos. O tempo total é o mesmo, mas o tempo até a primeira palavra (TTFT), que é o que o usuário percebe, cai muito.

A change também passa a medir o TTFT na resposta e na auditoria (017), para comparar modelos e prompts com números. Ver `docs/features/018-streaming-respostas.md` e o master spec (D-29, Fase 15).

## What Changes

- **Pedido com streaming:** `POST /chat` e `POST /tools/result` aceitam `"stream": true` e respondem `text/event-stream`. Sem o campo, nada muda.
- **Eventos:**
  - `delta` com cada pedaço do texto;
  - no fim, exatamente um `message`, `tool_call` ou `error`;
  - `message` e `tool_call` são iguais aos da resposta sem streaming;
  - system tools no meio continuam no mesmo stream.
- **Erros:** antes do stream, status HTTP e JSON como hoje; depois, o evento `error` com o código do mapeamento atual.
- **Gravação e desconexão:**
  - só a mensagem completa é gravada;
  - o cliente que desconecta cancela a geração e libera a thread.
- **TTFT:** `metadata.ttft_ms` com e sem streaming, e `ttft_ms` nos eventos `llm_call` da auditoria.
- **Provedores:** OpenAI-compatible, Anthropic e Gemini ganham o modelo de streaming, com os mesmos parâmetros e a mesma tradução de erros.
- **Proxy:** cabeçalhos anti-buffer no backend, e buffering desligado no nginx do front e no dev server do Vite.
- **Front:**
  - o texto aparece conforme chega;
  - `tool_call` e `error` são tratados;
  - interruptor **Stream responses**, ligado por padrão.

**Fora:**
- streaming no `/v1`: `stream: true` nas runs continua 400;
- argumentos de tool call em pedaços;
- texto de raciocínio;
- retomar um stream interrompido.

## Capabilities

### New Capabilities

Nenhuma.

### Modified Capabilities

- `sync-api`: `stream: true` no `/chat` e no `/tools/result`, eventos, erros, desconexão e `ttft_ms`.
- `llm-providers`: os três tipos de provedor respondem em streaming.
- `web-frontend`: texto conforme chega, interruptor e proxy sem buffer.
- `audit-log` (criada pela 017): `ttft_ms` nos eventos `llm_call`.

## Impact

- **Pré-requisito:** arquivar `postgres-store` (017), que cria a `audit-log` e grava os eventos `llm_call`.
- **Código backend:**
  - `LlmProvider`, `LlmGateway` e os adaptadores;
  - `AgentRunner` (ouvinte de pedaços e TTFT);
  - `ChatService`, `ChatController`, `ToolResultController` (SSE) e os DTOs;
  - um `StubStreamingChatModel` nos testes.
- **Código front:** leitor de SSE sobre `fetch`, `api.ts`, `ChatContainer`, `Sidebar`, `nginx.conf.template` e `vite.config.ts`.
- **APIs:**
  - o campo opcional `stream` e o tipo de resposta `text/event-stream` no contrato síncrono;
  - o campo novo `ttft_ms` em `metadata`, aditivo;
  - o `/v1` não muda.
- **Risco (R-19):** proxies no caminho podem segurar os eventos. O teste de aceite passa pelo nginx.
