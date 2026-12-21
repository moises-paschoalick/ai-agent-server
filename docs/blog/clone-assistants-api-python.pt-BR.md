<p align="right"><a href="clone-assistants-api-python.md">ENG</a> | <strong>PT</strong></p>

# Testando um clone da Assistants API com Python

Este artigo registra a configuração de um ambiente Python no Ubuntu para
testar um clone local da **Assistants API**, utilizando o SDK oficial da
OpenAI para Python.

O exemplo implementa um assistente de atendimento que consulta o status
de pedidos por meio de uma ferramenta (`get_order_status`) executada
localmente pelo Python.

> **Objetivo:** validar o fluxo de Threads, Messages, Runs e chamadas de
> ferramentas (`requires_action`) contra o clone local da API.

## 1. Ambiente utilizado

  Item                  Configuração
  --------------------- ----------------------------
  Sistema operacional   Ubuntu Linux
  Python                3.10
  SDK                   `openai==3.74.1`
  Ambiente virtual      `venv`
  Clone da API          `http://localhost:8080/v1`

O projeto foi executado no diretório [`examples/python`](../../examples/python/), onde
estão o `orders.py` deste artigo e o `bookstore.py`.

## 2. Preparar o ambiente Python

Entre no diretório do projeto:

``` bash
cd examples/python
```

Crie o ambiente virtual com Python 3.10:

``` bash
python3.10 -m venv .venv
```

Ative o ambiente:

``` bash
source .venv/bin/activate
```

Instale o SDK:

``` bash
pip install openai==3.74.1
```

Confira a versão instalada:

``` bash
pip show openai
```

A versão utilizada neste teste foi `3.74.1`.

### Versões testadas e cópia local

O exemplo funciona com duas versões do SDK:

  Versão      Observação
  ----------- ---------------------------------------------------------
  `3.74.1`    a mais recente testada que ainda traz a Assistants API
  `1.102.0`   versão anterior, guardada em `examples/python/packages/`

Como a Assistants API está depreciada, versões futuras do SDK podem
removê-la, e versões antigas podem sair do PyPI. Por isso a `1.102.0` e
suas dependências ficam copiadas como wheels em `packages/` (Python 3.10,
Linux x86_64). Para instalar sem acessar o PyPI:

``` bash
pip install --no-index --find-links packages openai==1.102.0
```

A pasta `packages/` não é versionada no git; gere a sua cópia com:

``` bash
pip download openai==1.102.0 -d packages
```

Para registrar a dependência, crie um arquivo `requirements.txt`:

``` text
openai==3.74.1
```

Em outro ambiente, instale com:

``` bash
pip install -r requirements.txt
```

## 3. Configurar o Assistant

No clone da API, crie ou configure um Assistant com os seguintes
parâmetros.

### Modelo

``` text
openai:gpt-5.4-mini
```

### Instrução (System Prompt)

``` text
Help customers with their orders. Be brief.
```

### Ferramenta

-   **Nome:** `get_order_status`
-   **Descrição:** `Status of an order, by its number.`

Schema dos parâmetros:

``` json
{
  "type": "object",
  "properties": {
    "order_id": {
      "type": "string"
    }
  },
  "required": [
    "order_id"
  ]
}
```

O Assistant precisa ter essa ferramenta cadastrada para que o modelo
possa solicitar a consulta do pedido.

![Assistant configurado no playground](clone-assistants-api-python/screenshots/orders-01.png)

## 4. Configurar o acesso ao clone

O cliente Python será apontado para o endpoint local:

``` text
http://localhost:8080/v1
```

O exemplo utiliza a variável de ambiente `OPENAI_API_KEY` para enviar a
chave de acesso.

Defina a variável no terminal:

``` bash
export OPENAI_API_KEY="sua-chave"
```

O ID do Assistant está definido diretamente na constante `ASSISTANT_ID`
do exemplo.

> Não compartilhe sua chave de API nem a inclua em arquivos versionados.
> Para uso fora deste teste, prefira carregar também o ID do Assistant
> por variável de ambiente.

## 5. Implementar o exemplo `orders.py`

Crie o arquivo `orders.py` com o seguinte conteúdo:

``` python
import json, os, sys, warnings
from openai import OpenAI

warnings.filterwarnings("ignore", category=DeprecationWarning)

client = OpenAI(
    base_url="http://localhost:8080/v1",
    api_key=os.environ["OPENAI_API_KEY"],
)
ASSISTANT_ID = "<ASSISTANT_ID>"  # id of the assistant created in the Agent Server

ORDERS = {"A-1001": "shipped, arrives Friday",
          "A-1002": "waiting for payment"}

def get_order_status(order_id):
    return ORDERS.get(order_id, "order not found")

thread = client.beta.threads.create()
client.beta.threads.messages.create(
    thread.id, role="user", content=sys.argv[1])

run = client.beta.threads.runs.create_and_poll(
    thread_id=thread.id, assistant_id=ASSISTANT_ID)

while run.status == "requires_action":
    print("run:", run.status)
    outputs = []
    for call in run.required_action.submit_tool_outputs.tool_calls:
        args = json.loads(call.function.arguments)
        result = get_order_status(**args)
        print("tool:", call.function.name, args, "->", result)
        outputs.append({"tool_call_id": call.id, "output": result})
    run = client.beta.threads.runs.submit_tool_outputs_and_poll(
        run_id=run.id, thread_id=thread.id, tool_outputs=outputs)

print("run:", run.status, "| model:", run.model)
answer = client.beta.threads.messages.list(thread.id, limit=1)
print("\n" + answer.data[0].content[0].text.value)
```

### Entendendo o fluxo

1.  **Criação da Thread:** `client.beta.threads.create()` cria uma
    conversa.
2.  **Envio da mensagem:** `client.beta.threads.messages.create()`
    adiciona a pergunta do usuário à Thread.
3.  **Criação e polling do Run:** `create_and_poll()` inicia a execução
    do Assistant e aguarda uma atualização de estado.
4.  **Tratamento de `requires_action`:** quando o modelo solicita uma
    ferramenta, o código percorre as chamadas em `tool_calls`.
5.  **Execução local da ferramenta:** os argumentos JSON são convertidos
    em um dicionário e passados para `get_order_status(**args)`.
6.  **Envio do resultado:** `submit_tool_outputs_and_poll()` devolve os
    resultados ao Assistant e aguarda a continuação da execução.
7.  **Leitura da resposta:** ao final, o código consulta a última
    mensagem da Thread e imprime o texto produzido pelo Assistant.

### Dados simulados

A função consulta um dicionário em memória, sem acessar um banco de
dados ou serviço externo:

``` python
ORDERS = {
    "A-1001": "shipped, arrives Friday",
    "A-1002": "waiting for payment"
}
```

## 6. Executar o teste

Com o clone em execução e o ambiente virtual ativado, execute:

``` bash
python orders.py "Qual o status do pedido A-1001?"
```

### Resultado obtido

``` text
run: requires_action
tool: get_order_status {'order_id': 'A-1001'} -> shipped, arrives Friday
run: completed | model: openai:gpt-5.4-mini

O pedido A-1001 foi enviado e chega na sexta-feira.
```

O teste foi executado com sucesso. O resultado demonstra que:

-   O SDK Python conseguiu se comunicar com o clone local.
-   O Assistant recebeu a mensagem e solicitou a execução da ferramenta.
-   O código Python interpretou os argumentos enviados pelo modelo.
-   A função local foi executada e seu resultado foi enviado de volta ao
    Run.
-   O Assistant concluiu a execução e produziu uma resposta em linguagem
    natural.

### No playground

A mesma conversa pode ser conferida no playground do Agent Server, que
mostra a chamada da ferramenta e o resultado devolvido:

![Chamada da ferramenta no playground](clone-assistants-api-python/screenshots/orders-07.png)

## 7. Sobre o aviso de depreciação

O SDK emite um `DeprecationWarning` relacionado à Assistants API, pois
essa interface está depreciada em favor da Responses API.

Neste laboratório, o aviso foi suprimido com:

``` python
warnings.filterwarnings("ignore", category=DeprecationWarning)
```

Isso apenas oculta os avisos dessa categoria no processo Python. Não
altera o comportamento da API nem remove a depreciação.

## 8. Materiais para reproduzir

Na pasta [`clone-assistants-api-python/`](clone-assistants-api-python/):

-   [`orders_agent.md`](clone-assistants-api-python/orders_agent.md):
    configuração do Assistant deste artigo (nome, modelo, instrução e
    ferramenta) e a saída do terminal.
-   [`bookstore_agent.md`](clone-assistants-api-python/bookstore_agent.md):
    configuração do Assistant de livraria usado pelo `bookstore.py`, o
    flow da tool que consulta pedidos no Postgres e o SQL que recria os
    bancos `bookstore` e `loja` com os dados de exemplo.
-   [`screenshots/`](clone-assistants-api-python/screenshots/): telas
    da configuração e da conversa no playground.

## 9. Conclusão

O teste confirmou o funcionamento do fluxo básico da Assistants API no
clone local usando o SDK Python `openai==3.74.1`.

O principal ponto validado foi o ciclo de execução de ferramentas:

``` text
Mensagem do usuário
        |
        v
      Thread
        |
        v
        Run
        |
        v
  requires_action
        |
        v
Execução da ferramenta
   no Python local
        |
        v
Envio do tool output
        |
        v
  Run continua
        |
        v
     completed
        |
        v
Resposta do Assistant
```

Esse exemplo valida os endpoints e operações utilizados neste fluxo, mas
não representa uma validação completa de todos os recursos da Assistants
API.
