<p align="right"><a href="README.md">ENG</a> | <strong>PT</strong></p>

# Exemplos

Exemplos de clientes do Agent Server, um por linguagem ou ferramenta. Eles usam as duas APIs do servidor:
- **`/v1`:** compatível com a API de Assistants da OpenAI (threads, messages, runs).
- **Contrato síncrono:** `/chat`, `/tools/result` e o streaming por SSE (ver [`docs/streaming-sse.md`](../docs/streaming-sse.md)).

| Pasta | Conteúdo |
| --- | --- |
| [`python/`](python/) | clientes em Python com o SDK oficial da OpenAI: [`orders.py`](python/orders.py) e [`bookstore.py`](python/bookstore.py), com o passo a passo no artigo [Testando um clone da Assistants API com Python](../docs/blog/clone-assistants-api-python.pt-BR.md) |
| [`n8n-flows/`](n8n-flows/) | flows do n8n para importar |
| [`node-red/`](node-red/) | flows do Node-RED |
| [`js/`](js/) | clientes em JavaScript (navegador e Node) |
| [`java/`](java/) | clientes em Java |
| [`web-chat/`](web-chat/) | landing page com o chat de um canal Web |

**Regras para os exemplos:**
- Nenhum exemplo traz chave, token, telefone ou outro dado real.
- Valores que dependem de cada instalação ficam como placeholder: `<ASSISTANT_ID>`, `<API_KEY>`, `<BASE_URL>`.
- Flows exportados (n8n, Node-RED) passam por limpeza antes de entrar aqui: sai o `pinData` com dados de execuções reais, saem os ids de credenciais e saem os tokens escritos direto nos nós.
