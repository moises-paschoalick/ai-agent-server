# Design

## Context

- **Modelo:**
  - `LlmGateway.chat(model, messages, tools, options)` resolve o provedor e chama `provider.chatModel(name).chat(request)`, que é síncrono;
  - cada `LlmProvider` (`OpenAiCompatibleProviderFactory`, `AnthropicProviderFactory`, `GeminiProviderFactory`) monta só o `ChatModel`.
- **Motor:**
  - `AgentRunner.run(threadId, config, ctx)` faz o loop de rodadas: chama o gateway, executa system tools, grava mensagens e devolve um `RunOutcome` (texto ou tool do cliente);
  - o `ChatService` usa o runner sob o `ThreadLocks` e monta o `ChatReply` com `latency_ms`, `total_tokens` e `model`.
- **Controllers:** `ChatController` (`POST /chat`) e `ToolResultController` (`POST /tools/result`) devolvem o `ChatReply` em JSON.
- **Threads:** `spring.threads.virtual.enabled=true`, e o `agent.llm.timeout` padrão é 60 s.
- **Auditoria:** depois da 017, o `AgentRunner` grava um `llm_call` por chamada.
- **LangChain4j 1.21:**
  - `StreamingChatModel.chat(ChatRequest, StreamingChatResponseHandler)`;
  - `onPartialResponse(PartialResponse, PartialResponseContext)` dá acesso ao `StreamingHandle.cancel()`;
  - `onCompleteResponse(ChatResponse)` traz o `AiMessage` completo, com as tool calls, e o `usage`.

## Goals / Non-Goals

**Goals:**
- Um motor só: a lógica de rodadas, tools e gravação é a mesma com e sem streaming.
- O resultado final (mensagem gravada, `message` e `tool_call`) é idêntico nos dois modos.
- A desconexão do cliente cancela a geração e não deixa a thread presa.

**Non-Goals:**
- Streaming no `/v1`.
- Argumentos de tool call em pedaços.
- Texto de raciocínio.
- Retomar um stream interrompido.

## Decisions

1. **Gateway com `stream(...)` bloqueante.**
   - `LlmProvider` ganha `streamingChatModel(modelName)`, com cache igual ao do `ChatModel`.
   - `LlmGateway.stream(model, messages, tools, options, Consumer<String> onDelta, CancelSignal cancel)` monta o mesmo `ChatRequest`.
   - Ele chama o `StreamingChatModel` e **bloqueia** a virtual thread até `onCompleteResponse` ou `onError`, usando um `CompletableFuture`, e devolve o mesmo `LlmResult`.
   - Os erros passam pelo mesmo `LlmFailures.classify`.
   - **Por quê:** o `AgentRunner` continua sequencial, e só ganha um ouvinte. A virtual thread torna o bloqueio barato.
   - **Alternativa rejeitada:** um motor reativo. Ele duplicaria o loop de rodadas.

2. **Ouvinte no `AgentRunner`.**
   - O `RunContext` ganha um `StreamListener` opcional (`onDelta(String)`), mais o sinal de cancelamento.
   - Sem ouvinte, o runner usa `gateway.chat`, como hoje.
   - Com ouvinte, usa `gateway.stream` e repassa os pedaços.
   - Em cada chamada, o runner mede o `ttft_ms` (do início da chamada até o primeiro pedaço; sem pedaço, igual à latência) e o grava no `llm_call`.
   - O `ttft_ms` da resposta é o da primeira chamada que produziu texto, medido desde o início do pedido.

3. **SSE escrito pela thread do pedido.**
   - Com `stream: true`, o controller chama o mesmo `ChatService` (com um `Stream`: ouvinte e `CancelSignal`) na própria thread do pedido, que já é virtual. Um `SseResponse` escreve os eventos `delta`, `message`, `tool_call` e `error`, com `data` em JSON de uma linha, e o método devolve `null` (a resposta já foi escrita).
   - **Nada é escrito antes do primeiro evento.** O primeiro envio define `text/event-stream`, `Cache-Control: no-cache` e `X-Accel-Buffering: no`. Assim, qualquer falha antes dele sai como hoje, em JSON e com o status HTTP: validação, 404, run ativa e também um erro do modelo antes de qualquer texto (por exemplo, 429 na primeira chamada).
   - **Por que não `SseEmitter` numa virtual thread separada:**
     - o `ThreadLocks` é um `ReentrantLock`, que pertence à thread que o pegou, e o lock precisa ser pego antes da validação e solto depois da gravação;
     - sem dispatch assíncrono, o Spring Security não volta a filtrar o fim do stream;
     - os erros antes do stream não pedem um aperto de mão entre duas threads.
   - Os `delta` chegam pela thread do provedor (o handler do LangChain4j) enquanto a thread do pedido espera no `LlmGateway.stream`; o `SseResponse` serializa os envios com `synchronized`.
   - `ChatPromptRequest` e `ToolResultRequest` ganham `Boolean stream`. O `/v1` não é tocado.

4. **Desconexão.**
   - A escrita usa o `OutputStream` da resposta, e não o `getWriter()`: o `PrintWriter` engole a `IOException`, e a saída do cliente nunca seria percebida.
   - Uma `IOException` ao escrever marca o `CancelSignal` e vira `StreamCancelledException`. Na próxima parte de texto, o gateway chama `context.streamingHandle().cancel()` e lança a mesma exceção. O runner sai sem gravar a resposta, como numa falha do modelo, e o lock é solto pelo `withLock` do `ChatService`.
   - A mensagem do usuário já gravada fica.

5. **Gravação.**
   - Os pedaços não são gravados.
   - A mensagem completa (texto ou tool calls) é gravada no `onCompleteResponse`, pelo mesmo código de hoje.
   - Uma system tool no meio é executada e gravada como hoje, e a rodada seguinte continua emitindo `delta` no mesmo emitter.

6. **Proxy.**
   - No `nginx.conf.template`, o `location /api/` ganha `proxy_buffering off`, `proxy_cache off` e `proxy_http_version 1.1`, e o `proxy_read_timeout` sobe para 300 s.
   - No `vite.config.ts`, o proxy de `/api` não comprime nem segura a resposta: ele repassa o `content-type` e não aplica transformação.

7. **Front.**
   - **Leitor de SSE:** `services/sse.ts` lê o `ReadableStream` do `fetch`, junta os bytes até cada linha em branco, separa `event:` e `data:` e chama um callback por evento. Ele aguenta um evento quebrado entre pedaços de rede.
   - **Cliente:** `api.chatStream(...)` e `api.toolResultStream(...)` devolvem uma promessa com o evento final e chamam `onDelta` a cada pedaço. Um `AbortController` cancela quando o usuário troca de thread.
   - **Tela:** o `ChatContainer` cria a mensagem do assistente vazia e vai somando os `delta`, com um cursor. No fim, troca pelo `message`, ou mostra o `tool_call` ou o `error`.
   - **Interruptor:** **Stream responses** fica na sidebar, guardado em `localStorage` (com try/catch), ligado por padrão.

8. **Testes.**
   - **Stub:** `StubStreamingChatModel` em `support/`, com `enqueueChunks("Olá", " mundo")`, `enqueueToolCall(...)`, `enqueueFailureAfter(n, erro)` e um atraso opcional entre pedaços.
   - **MockMvc** (síncrono, já que a resposta é escrita pela thread do pedido):
     - ordem dos eventos;
     - system tool no meio;
     - `tool_call`;
     - `error` depois de um `delta`;
     - 404, 400, run ativa e erro do modelo antes de qualquer texto, iguais à resposta sem streaming;
     - cancelamento quando a escrita falha (uma resposta de teste que "desconecta" depois do primeiro evento), com a thread liberada e nada gravado;
     - `ttft_ms` menor que `latency_ms` com atraso.
   - **Vitest:** o leitor de SSE, com eventos partidos e vários eventos num pedaço, e o `chatStream`.

## Risks / Trade-offs

- **[R-19: proxies seguram eventos]** → cabeçalhos anti-buffer, nginx configurado, teste do CA-20 pelo nginx e interruptor no front.
- **[Uma virtual thread presa por stream]** → é barato; o timeout do cliente HTTP do provedor limita cada chamada ao modelo.
- **[`usage` chega só no fim e varia por provedor]** → o contrato só promete a ordem e a soma dos `delta`; `total_tokens` sai no `message`.
- **[Cancelamento depende do provedor]** → `StreamingHandle.cancel()` fecha a conexão HTTP com o provedor; o que já foi gerado pode ser cobrado.

## Migration Plan

1. Deploy: nada muda para quem não envia `stream`. O `/v1` e o Node-RED não são afetados.
2. O front passa a usar streaming por padrão, e o interruptor volta para a resposta inteira.
3. Na Railway, o front já passa pelo nginx com buffering desligado; o serviço do backend não precisa de nada.
4. **Rollback:** desligar o interruptor no front, ou voltar a versão do front; o backend continua aceitando os dois modos.
