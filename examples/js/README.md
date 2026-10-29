# JavaScript

Clientes do Agent Server em JavaScript, para o navegador e para o Node 18+: o `/v1` com o SDK da OpenAI e o contrato síncrono com `fetch`, incluindo a leitura de SSE de [`docs/streaming-sse.md`](../../docs/streaming-sse.md). No navegador, a chave nunca entra no código: as chamadas passam por um proxy que a acrescenta, como o `/api` do front.
