# Tasks

## 0. Pré-requisito

- [x] 0.1 Arquivar `postgres-store` (017), que cria a `audit-log` e grava os eventos `llm_call`. Verificar com `openspec list --json` (017 fora das changes ativas)

## 1. Modelo em streaming

- [x] 1.1 `LlmProvider.streamingChatModel(name)` nos três adaptadores (OpenAI-compatible, Anthropic, Gemini), com cache e os mesmos parâmetros do `ChatModel`; `LlmGateway.stream(...)` bloqueante com `onDelta` e `CancelSignal`, mesma tradução de erros. `StubStreamingChatModel` em `support/` e testes do gateway (pedaços, tool call completa no fim, 429 traduzido, cancelamento). Verificar com `./gradlew test`

## 2. Motor e contrato síncrono

- [x] 2.1 `StreamListener` e `CancelSignal` no `RunContext`; `AgentRunner` usa `stream` quando há ouvinte, mede `ttft_ms` por chamada (no `llm_call` da auditoria) e na resposta; `metadata.ttft_ms` no `ChatReply` também sem streaming. Testes do runner com e sem ouvinte (mesmo resultado gravado). Verificar com `./gradlew test`
- [x] 2.2 `stream` em `ChatPromptRequest` e `ToolResultRequest`; `ChatController` e `ToolResultController` escrevem SSE na thread do pedido (`SseResponse`: nada antes do primeiro evento, eventos `delta`/`message`/`tool_call`/`error`, `X-Accel-Buffering: no`, escrita pelo `OutputStream`, lock solto pelo `withLock`, cancelamento na desconexão). MockMvc: ordem dos eventos, system tool no meio, `tool_call` e `/tools/result` em stream, `error` depois de um `delta`, 404/400/429 e run ativa antes do stream iguais à resposta sem streaming, desconexão sem gravar e com a thread liberada, `ttft_ms` < `latency_ms`. Verificar com `./gradlew test`

## 3. Front e proxy

- [x] 3.1 `services/sse.ts` (leitor sobre `fetch` e `ReadableStream`), `chatStream` e `toolResultStream` em `api.ts`, com `AbortController`. Vitest: eventos partidos entre pedaços, vários eventos num pedaço, evento final, erro HTTP antes do stream. Verificar com `npm test` e `npm run typecheck`
- [x] 3.2 `ChatContainer`: texto conforme chega com cursor, `tool_call` e `error` no fim, cancelamento ao trocar de thread; interruptor **Stream responses** na sidebar (padrão ligado, `localStorage` com try/catch); `ttft_ms` no debug da mensagem. `nginx.conf.template` (`proxy_buffering off`, `proxy_cache off`, `proxy_http_version 1.1`, `proxy_read_timeout 300s`) e o proxy do `vite.config.ts`. Verificar com `npm test`, `npm run build` e `docker compose up -d --build frontend`

## 4. Documentação e verificação

- [x] 4.1 README (contrato síncrono com `stream`, os eventos e um exemplo com `curl -N`), `frontend/README.md` (interruptor), master spec (§11) e check-list (RF-E01 a RF-E10). Verificar lendo os arquivos e com `openspec validate chat-streaming --strict`
- [x] 4.2 Verificar ponta a ponta pelo stack do compose (CA-20):
  - `curl -N` em `localhost:3000/api/chat` com `stream: true` mostra os `delta` chegando antes do fim;
  - no front, uma resposta longa aparece aos poucos e o texto final é igual ao do histórico;
  - `ttft_ms` aparece menor que `latency_ms` no debug e em `GET /audit/events`;
  - fechar a aba no meio libera a thread.

  Rodar `./gradlew test` e `npm test`

## Workflow follow-up

- `/opsx:archive chat-streaming` e commit no branch da feature.
