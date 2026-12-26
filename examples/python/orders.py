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
