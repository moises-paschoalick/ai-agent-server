import json
import os, warnings
from openai import OpenAI

warnings.filterwarnings("ignore", category=DeprecationWarning)

client = OpenAI(
    base_url="http://localhost:8080/v1",
    api_key=os.environ["OPENAI_API_KEY"],
)
ASSISTANT_ID = "<ASSISTANT_ID>"  # id of the assistant created in the Agent Server

thread = client.beta.threads.create(
    messages=[{"role": "user", "content": "Do you have Clean Code in stock?"}]
)

run = client.beta.threads.runs.create_and_poll(
    thread_id=thread.id,
    assistant_id=ASSISTANT_ID
)

if run.status == "requires_action":
    outputs = []
    for call in run.required_action.submit_tool_outputs.tool_calls:
        print("tool:", call.function.name, call.function.arguments)
        stock = {"title": "Clean Code", "in_stock": True, "copies": 3}
        outputs.append({"tool_call_id": call.id, "output": json.dumps(stock)})

    run = client.beta.threads.runs.submit_tool_outputs_and_poll(
        thread_id=thread.id,
        run_id=run.id,
        tool_outputs=outputs
    )

answer = client.beta.threads.messages.list(thread_id=thread.id, limit=1)
print("run:", run.status)
print("answer:", answer.data[0].content[0].text.value)
