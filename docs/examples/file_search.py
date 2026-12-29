#!/usr/bin/env python3
"""
file_search with the official OpenAI SDK against the Agent Server: sends a document, creates an
assistant that searches it, asks a question and deletes everything it made.

  pip install openai
  BASE_URL=http://localhost:8947/v1 API_KEY=... MODEL=openai:gpt-5.4-mini python3 file_search.py
"""
import os
import sys

from openai import OpenAI

client = OpenAI(base_url=os.environ.get("BASE_URL", "http://localhost:8947/v1"), api_key=os.environ["API_KEY"])
model = os.environ.get("MODEL", "openai:gpt-5.4-mini")

DOCUMENTS = [("policies.md", b"# Exchanges\n\nExchanges are accepted up to 30 days after the purchase, with the receipt."),
             ("hours.txt", b"The store opens from 9 am to 6 pm, Monday to Saturday.")]

store = client.vector_stores.create(name="Store documents")
assistant = thread = None
try:
    batch = client.vector_stores.file_batches.upload_and_poll(vector_store_id=store.id, files=DOCUMENTS)
    print("Batch:", batch.status, batch.file_counts.completed, "of", batch.file_counts.total)
    one = client.vector_stores.files.upload_and_poll(vector_store_id=store.id, file=("delivery.txt", b"Delivery takes 5 business days."))
    print("File:", one.status)

    for result in client.vector_stores.search(store.id, query="How long do I have to exchange a product?", max_num_results=2):
        print(f"Found: {result.filename} ({result.score:.2f})")

    assistant = client.beta.assistants.create(
        model=model, instructions="Answer from the documents of the store.", tools=[{"type": "file_search"}],
        tool_resources={"file_search": {"vector_store_ids": [store.id]}})
    thread = client.beta.threads.create(messages=[{"role": "user", "content": "How long do I have to exchange a product?"}])
    run = client.beta.threads.runs.create_and_poll(thread_id=thread.id, assistant_id=assistant.id)
    print("Run:", run.status, run.last_error or "")
    if run.status != "completed":
        sys.exit(1)
    print("Answer:", client.beta.threads.messages.list(thread.id, limit=1).data[0].content[0].text.value)
finally:
    if thread:
        client.beta.threads.delete(thread.id)
    if assistant:
        client.beta.assistants.delete(assistant.id)
    files = [f.id for f in client.vector_stores.files.list(store.id)]
    client.vector_stores.delete(store.id)
    for file_id in files:
        client.files.delete(file_id)
    print("Deleted.")
