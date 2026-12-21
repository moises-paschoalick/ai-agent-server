<p align="right"><a href="README.md">ENG</a> | <strong>PT</strong></p>

# Python

Clientes do Agent Server em Python: o `/v1` com o SDK da OpenAI (`base_url` apontando para o servidor) e o contrato síncrono com `requests`, incluindo o streaming por SSE de [`docs/streaming-sse.md`](../../docs/streaming-sse.md).

| Arquivo | O que faz |
| --- | --- |
| [`orders.py`](orders.py) | consulta o status de um pedido com a tool `get_order_status`, executada no próprio Python |
| [`bookstore.py`](bookstore.py) | pergunta se um livro está em estoque e responde a tool `check_book_stock` com um valor fixo |

```bash
python3.10 -m venv .venv && source .venv/bin/activate
pip install -r requirements.txt
export OPENAI_API_KEY="<AGENT_API_KEY>"
python orders.py "What is the status of order A-1001?"
```

Funciona com `openai==3.74.1` (a mais recente testada com a Assistants API) e `openai==1.102.0`. Para não depender do PyPI, guarde os wheels da `1.102.0` em `packages/` (`pip download openai==1.102.0 -d packages`) e instale com `pip install --no-index --find-links packages openai==1.102.0`; a pasta não vai para o git.

Troque `<ASSISTANT_ID>` no arquivo pelo id do assistant criado no Agent Server. O passo a passo, a configuração de cada assistant e o SQL dos bancos de exemplo estão no artigo [Testando um clone da Assistants API com Python](../../docs/blog/clone-assistants-api-python.pt-BR.md).
