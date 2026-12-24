<p align="right"><strong>ENG</strong> | <a href="clone-assistants-api-python.pt-BR.md">PT</a></p>

# Testing an Assistants API clone with Python

This article records how a Python environment was set up on Ubuntu to
test a local clone of the **Assistants API**, using the official OpenAI
SDK for Python.

The example implements a support assistant that looks up the status of
orders through a tool (`get_order_status`) run locally by Python.

> **Goal:** validate the flow of Threads, Messages, Runs and tool calls
> (`requires_action`) against the local clone of the API.

## 1. Environment

  Item                  Setup
  --------------------- ----------------------------
  Operating system      Ubuntu Linux
  Python                3.10
  SDK                   `openai==3.74.1`
  Virtual environment   `venv`
  API clone             `http://localhost:8947/v1`

The project was run in the [`examples/python`](../../examples/python/)
directory, which holds the `orders.py` from this article and
`bookstore.py`.

## 2. Prepare the Python environment

Go to the project directory:

``` bash
cd examples/python
```

Create the virtual environment with Python 3.10:

``` bash
python3.10 -m venv .venv
```

Activate it:

``` bash
source .venv/bin/activate
```

Install the SDK:

``` bash
pip install openai==3.74.1
```

Check the installed version:

``` bash
pip show openai
```

The version used in this test was `3.74.1`.

### Tested versions and local copy

The example works with two versions of the SDK:

  Version     Note
  ----------- ---------------------------------------------------------
  `3.74.1`    the latest version tested that still has the Assistants API
  `1.102.0`   an earlier version, kept in `examples/python/packages/`

Since the Assistants API is deprecated, future versions of the SDK may
remove it, and old versions may leave PyPI. That is why `1.102.0` and its
dependencies are kept as wheels in `packages/` (Python 3.10, Linux
x86_64). To install without reaching PyPI:

``` bash
pip install --no-index --find-links packages openai==1.102.0
```

The `packages/` folder is not committed to git; make your own copy with:

``` bash
pip download openai==1.102.0 -d packages
```

To record the dependency, create a `requirements.txt` file:

``` text
openai==3.74.1
```

In another environment, install it with:

``` bash
pip install -r requirements.txt
```

## 3. Set up the Assistant

In the API clone, create or set up an Assistant with the following
parameters.

### Model

``` text
openai:gpt-5.4-mini
```

### Instructions (System Prompt)

``` text
Help customers with their orders. Be brief.
```

### Tool

-   **Name:** `get_order_status`
-   **Description:** `Status of an order, by its number.`

Parameter schema:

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

The Assistant needs this tool registered so the model can ask for the
order lookup.

![Assistant set up in the playground](clone-assistants-api-python/screenshots/orders-01.png)

## 4. Set up access to the clone

The Python client points at the local endpoint:

``` text
http://localhost:8947/v1
```

The example uses the `OPENAI_API_KEY` environment variable to send the
access key.

Set the variable in the terminal:

``` bash
export OPENAI_API_KEY="your-key"
```

The Assistant ID is set directly in the example's `ASSISTANT_ID`
constant.

> Do not share your API key or put it in committed files. Outside this
> test, prefer loading the Assistant ID from an environment variable as
> well.

## 5. Write the `orders.py` example

Create the `orders.py` file with the following content:

``` python
import json, os, sys, warnings
from openai import OpenAI

warnings.filterwarnings("ignore", category=DeprecationWarning)

client = OpenAI(
    base_url="http://localhost:8947/v1",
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

### How the flow works

1.  **Create the Thread:** `client.beta.threads.create()` creates a
    conversation.
2.  **Send the message:** `client.beta.threads.messages.create()` adds
    the user's question to the Thread.
3.  **Create and poll the Run:** `create_and_poll()` starts the
    Assistant's run and waits for a change of state.
4.  **Handle `requires_action`:** when the model asks for a tool, the
    code goes through the calls in `tool_calls`.
5.  **Run the tool locally:** the JSON arguments become a dictionary
    passed to `get_order_status(**args)`.
6.  **Send the result:** `submit_tool_outputs_and_poll()` returns the
    results to the Assistant and waits for the run to continue.
7.  **Read the answer:** at the end, the code reads the last message of
    the Thread and prints the text the Assistant wrote.

### Simulated data

The function reads an in-memory dictionary, without touching a database
or an external service:

``` python
ORDERS = {
    "A-1001": "shipped, arrives Friday",
    "A-1002": "waiting for payment"
}
```

## 6. Run the test

With the clone running and the virtual environment active, run:

``` bash
python orders.py "What is the status of order A-1001?"
```

### Result

``` text
run: requires_action
tool: get_order_status {'order_id': 'A-1001'} -> shipped, arrives Friday
run: completed | model: openai:gpt-5.4-mini

Order A-1001 is **shipped** and **arrives Friday**.
```

The test succeeded. The result shows that:

-   The Python SDK talked to the local clone.
-   The Assistant received the message and asked for the tool to run.
-   The Python code read the arguments sent by the model.
-   The local function ran and its result was sent back to the Run.
-   The Assistant finished the run and wrote a natural language answer.

### In the playground

The same conversation can be checked in the Agent Server playground,
which shows the tool call and the result sent back:

![Tool call in the playground](clone-assistants-api-python/screenshots/orders-07.png)

## 7. About the deprecation warning

The SDK emits a `DeprecationWarning` about the Assistants API, because
that interface is deprecated in favor of the Responses API.

In this lab, the warning was silenced with:

``` python
warnings.filterwarnings("ignore", category=DeprecationWarning)
```

This only hides warnings of that category in the Python process. It does
not change how the API behaves or remove the deprecation.

## 8. Material to reproduce it

In the [`clone-assistants-api-python/`](clone-assistants-api-python/)
folder (in Portuguese, with every field in a block ready to copy):

-   [`orders_agent.md`](clone-assistants-api-python/orders_agent.md):
    setup of this article's Assistant (name, model, instructions and
    tool) and the terminal output.
-   [`bookstore_agent.md`](clone-assistants-api-python/bookstore_agent.md):
    setup of the bookstore Assistant used by `bookstore.py`, the tool
    flow that looks up orders in Postgres and the SQL that recreates the
    `bookstore` and `loja` databases with sample data.
-   [`screenshots/`](clone-assistants-api-python/screenshots/): screens
    of the setup and of the conversation in the playground.

## 9. Conclusion

The test confirmed that the basic Assistants API flow works on the local
clone with the Python SDK `openai==3.74.1`.

The main point validated was the tool run cycle:

``` text
User message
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
  Tool runs in
  local Python
        |
        v
Tool output sent
        |
        v
  Run continues
        |
        v
     completed
        |
        v
Assistant's answer
```

This example validates the endpoints and operations used in this flow,
but it is not a full validation of every Assistants API feature.
