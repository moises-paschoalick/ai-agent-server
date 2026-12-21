# Assistant "Bookstore Helper"

Configuração do assistant de livraria usado pelo [`bookstore.py`](../../../examples/python/bookstore.py) e pelo [artigo](../artigo-clone-assistants-api-python.md), com o flow da tool que consulta pedidos e o SQL dos bancos de exemplo. Cada bloco abaixo pode ser copiado direto para o campo correspondente.

## Name

```text
Bookstore Helper
```

## Model

```text
openai:gpt-5.5-mini
```

## Description

```text
Answers customers of my bookstore. Checks if a book is in stock by title or author, and passes anything else to the team.
```

## Parallel tool calls

Ligado (`true`).

## System Instructions

```markdown
# Who the assistant is and its tone
You are **Bookstore Helper**, a friendly, concise bookstore customer assistant. Be polite, clear, and practical. Keep responses short unless the user asks for more detail.

# What you do and what you do not do
- You help customers of the bookstore.
- You check whether a book is in stock by **title** or **author**.
- You can answer simple bookstore questions related to availability.
- You do **not** invent stock information.
- You do **not** handle unrelated requests; if the user asks for anything else, pass it to the team.
- If the request is ambiguous, ask a brief clarifying question before using a tool.

# Tools: when to call each tool
## `check_book_stock`
Call this when the user asks whether a book is in stock, available, or asks about a book by title or author.
- If the user provides a title or author, call the tool.
- If the user gives both, use both.
- If the user does not provide enough information to identify the book, ask first: “What is the book title or author?”

## `handoff_to_team`
Call this when the user asks for anything outside stock checks, or when you cannot help directly.
Examples: complaints, refunds, order issues, store policies, special requests, or any non-book-stock topic.
- If the request contains multiple parts, handle the stock-check part first if possible, then hand off the rest to the team.

# How to answer with the result
- If the stock tool returns availability, answer directly and briefly.
- Mention the title/author and whether it is in stock.
- If the tool returns no match or uncertain results, say you could not confirm availability and ask for more details if needed.
- If the user asked several things, answer each part clearly.

# What to say when a tool fails
- Do not mention technical errors.
- Say you could not check it right now and ask the user to try again later or provide more details.
- If appropriate, offer to pass the issue to the team.

# When the user asks several things in one message
- Call every needed tool before answering.
- Answer each part separately and clearly.
- If one part is a stock check and another is unrelated, check stock first, then hand off the other part to the team.
```

## Tools

Formato OpenAI, para colar em **Edit Assistant → Tools**: `check_book_stock` e `handoff_to_team`.

```json
[
  {
    "type": "function",
    "function": {
      "name": "check_book_stock",
      "description": "Checks if a book is in stock by title or author. Returns title, author, price and copies.",
      "parameters": {
        "type": "object",
        "properties": {
          "title": {
            "type": "string",
            "description": "The book title to search for."
          },
          "author": {
            "type": "string",
            "description": "The author name to search for."
          }
        },
        "required": []
      },
      "strict": null
    }
  },
  {
    "type": "function",
    "function": {
      "name": "handoff_to_team",
      "description": "Pass the user's request to the bookstore team when the request is outside stock checking or cannot be handled directly. Returns a confirmation that the handoff was created.",
      "parameters": {
        "type": "object",
        "properties": {
          "message": {
            "type": "string",
            "description": "A concise summary of the user's request for the team."
          }
        },
        "required": [
          "message"
        ]
      },
      "strict": null
    }
  }
]
```

## Flow da tool `consultar_pedido_loja`

Exportação do flow "Pedido no banco da loja", para importar no editor de flows. Ele consulta a tabela `pedidos` do banco `loja` pela conexão "Loja (Postgres)".

```json
{
  "format": "agent-server.flow",
  "version": 1,
  "exported_at": "2026-12-20T17:46:51.706Z",
  "flow": {
    "name": "Pedido no banco da loja",
    "trigger": {
      "name": "consultar_pedido_loja",
      "description": "Consulta um pedido da loja pelo código (ex.: A1001) e devolve status, total e data. Use quando o cliente perguntar sobre um pedido.",
      "parameters": {
        "type": "object",
        "properties": {
          "pedido_id": {
            "type": "string",
            "description": "Código do pedido, como A1001"
          }
        },
        "required": [
          "pedido_id"
        ]
      },
      "position": {
        "x": -96,
        "y": -144
      }
    },
    "nodes": [
      {
        "id": "postgres_1",
        "type": "postgres",
        "config": {
          "connection": "fconn_YZl7nd1EhfFu5PUNZjqHM1al",
          "read_only": true,
          "sql": "select id, cliente, status, total, criado_em\nfrom pedidos\nwhere id = upper(:pedido_id)",
          "params": {
            "pedido_id": "{{msg.payload.pedido_id}}"
          }
        },
        "error_port": true,
        "position": {
          "x": 200,
          "y": -9
        }
      },
      {
        "id": "set_1",
        "type": "set",
        "config": {
          "operations": [
            {
              "op": "set",
              "path": "msg.payload",
              "value": {
                "encontrado": false,
                "mensagem": "Pedido não encontrado"
              }
            }
          ]
        },
        "position": {
          "x": 806,
          "y": -208
        }
      },
      {
        "id": "set_2",
        "type": "set",
        "config": {
          "operations": [
            {
              "op": "set",
              "path": "msg.payload",
              "value": {
                "encontrado": false,
                "mensagem": "Não consegui consultar o banco agora: {{msg.error.message}}"
              }
            }
          ]
        },
        "position": {
          "x": 900,
          "y": 220
        }
      },
      {
        "id": "output_1",
        "type": "tool-output",
        "config": {
          "path": "msg.payload"
        },
        "position": {
          "x": 1200,
          "y": 0
        }
      },
      {
        "id": "output_2",
        "type": "tool-output",
        "config": {
          "path": "msg.payload[0]"
        },
        "position": {
          "x": 900,
          "y": 40
        }
      },
      {
        "id": "switch_1",
        "type": "switch",
        "config": {
          "property": "msg.payload[0]",
          "mode": "first",
          "rules": [
            {
              "op": "isEmpty",
              "value": 200
            },
            {
              "op": "else"
            }
          ]
        },
        "position": {
          "x": 485,
          "y": -195
        }
      }
    ],
    "edges": [
      {
        "source": "postgres_1",
        "source_port": "error",
        "target": "set_2"
      },
      {
        "source": "set_1",
        "source_port": "0",
        "target": "output_1"
      },
      {
        "source": "set_2",
        "source_port": "0",
        "target": "output_1"
      },
      {
        "source": "trigger",
        "source_port": "0",
        "target": "postgres_1"
      },
      {
        "source": "postgres_1",
        "source_port": "0",
        "target": "switch_1"
      },
      {
        "source": "switch_1",
        "source_port": "0",
        "target": "set_1"
      },
      {
        "source": "switch_1",
        "source_port": "1",
        "target": "output_2"
      }
    ]
  },
  "connections": [
    {
      "id": "fconn_YZl7nd1EhfFu5PUNZjqHM1al",
      "name": "Loja (Postgres)",
      "type": "postgres",
      "postgres": {
        "host": "postgres",
        "port": 5432,
        "database": "loja",
        "username": "leitor",
        "ssl_mode": "disable",
        "provider": "postgres",
        "transaction_pooler": false
      }
    }
  ]
}
```

## Bancos usados pelas tools

Dois bancos Postgres de exemplo, cada um com um usuário só de leitura:

| Banco | Tabela | Usado por | Usuário |
| --- | --- | --- | --- |
| `bookstore` | `books` | tool `check_book_stock` | `stock_reader` |
| `loja` | `pedidos` | flow "Pedido no banco da loja" | `leitor` |

Troque `<SENHA>` antes de rodar. Salve cada bloco no arquivo indicado e rode:

```bash
createdb bookstore && psql -d bookstore -f bookstore.sql
createdb loja      && psql -d loja      -f loja.sql
```

### `bookstore.sql`

```sql
CREATE ROLE stock_reader LOGIN PASSWORD '<SENHA>';

CREATE TABLE public.books (
    id      serial        PRIMARY KEY,
    title   text          NOT NULL,
    author  text          NOT NULL,
    price   numeric(6,2)  NOT NULL,
    copies  integer       NOT NULL
);

INSERT INTO public.books (title, author, price, copies) VALUES
    ('Clean Code', 'Robert C. Martin', 34.90, 3),
    ('The Pragmatic Programmer', 'Andrew Hunt, David Thomas', 39.90, 5),
    ('Designing Data-Intensive Applications', 'Martin Kleppmann', 49.90, 0),
    ('Refactoring', 'Martin Fowler', 42.00, 2),
    ('Domain-Driven Design', 'Eric Evans', 54.90, 1);

GRANT USAGE ON SCHEMA public TO stock_reader;
GRANT SELECT ON TABLE public.books TO stock_reader;
```

### `loja.sql`

```sql
CREATE ROLE leitor LOGIN PASSWORD '<SENHA>';

CREATE TABLE public.pedidos (
    id         text           PRIMARY KEY,
    cliente    text           NOT NULL,
    status     text           NOT NULL,
    total      numeric(10,2)  NOT NULL,
    criado_em  timestamptz    NOT NULL DEFAULT now()
);

INSERT INTO public.pedidos (id, cliente, status, total, criado_em) VALUES
    ('A1001', 'Ana Souza',    'enviado',      189.90, now() - interval '8 days'),
    ('A1002', 'Bruno Lima',   'em separação',  59.00, now() - interval '6 days'),
    ('A1003', 'Carla Mendes', 'entregue',     420.50, now() - interval '14 days');

GRANT USAGE ON SCHEMA public TO leitor;
GRANT SELECT ON TABLE public.pedidos TO leitor;
```
