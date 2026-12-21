# Assistant "Orders support"

Configuração do assistant usado pelo [`orders.py`](../../../examples/python/orders.py) e pelo [artigo](../artigo-clone-assistants-api-python.md). Cada bloco abaixo pode ser copiado direto para o campo correspondente na tela do Agent Server.

## Name

```text
Orders support
```

## Model

```text
openai:gpt-5.4-mini
```

## System Instructions

```text
Help customers with their orders. Be brief.
```

## Parallel tool calls

Ligado (`true`).

## Tool `get_order_status`

Name:

```text
get_order_status
```

Description:

```text
Status of an order, by its number.
```

Tools (formato OpenAI), para colar em **Edit Assistant → Tools**:

```json
[
  {
    "type": "function",
    "function": {
      "name": "get_order_status",
      "description": "Status of an order, by its number.",
      "parameters": {
        "type": "object",
        "properties": {
          "order_id": {
            "type": "string"
          }
        },
        "required": [
          "order_id"
        ]
      },
      "strict": null
    }
  }
]
```

## Executar

Exportar a chave do Agent Server (nunca a chave real em arquivo versionado):

```bash
export OPENAI_API_KEY="<AGENT_API_KEY>"
```

```bash
python orders.py "What is the status of order A-1001?"
```

Saída obtida:

```text
run: requires_action
tool: get_order_status {'order_id': 'A-1001'} -> shipped, arrives Friday
run: completed | model: openai:gpt-5.4-mini

Order A-1001 is **shipped** and **arrives Friday**.
```
