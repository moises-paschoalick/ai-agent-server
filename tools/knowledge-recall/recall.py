#!/usr/bin/env python3
"""
Recall@5 of the knowledge bases: indexes a fixed set of made-up documents and checks, for each question, if the expected
passage is among the 5 chunks the search returns. It uses the server's own routes, so it measures what an assistant gets.

It calls a real embedding provider (about 140,000 tokens, less than one cent with text-embedding-3-small), so it is run
by hand and not in the CI. It needs only Python 3.8+ and a server with knowledge bases.

  BASE_URL=http://localhost:8947 API_KEY=... python3 recall.py [--model openai:text-embedding-3-small]

The base is deleted at the end. Exit code 1: the set is wrong or the indexing failed. A low recall is not an error.
"""
import argparse
import hashlib
import json
import os
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path

sys.dont_write_bytecode = True  # no __pycache__ in the repository
import catalog

HERE = Path(__file__).parent
URL = os.environ.get("BASE_URL", "http://localhost:8947").rstrip("/")
GROUPS = ["direct", "synonyms", "codes"]
TOP = 5
MIN_CHUNKS = 200


def call(method, path, body=None):
    request = urllib.request.Request(URL + path, method=method, data=None if body is None else json.dumps(body).encode(),
                                     headers={"Authorization": "Bearer " + os.environ["API_KEY"], "Content-Type": "application/json"})
    try:
        with urllib.request.urlopen(request, timeout=120) as response:
            return json.load(response)
    except urllib.error.HTTPError as e:
        sys.exit(f"{method} {path}: {e.code} {e.read().decode(errors='replace')[:500]}")


def flat(text):
    """The splitter may change spaces and line breaks."""
    return " ".join(text.split())


def load():
    documents = {p.name: p.read_text(encoding="utf-8") for p in sorted((HERE / "documents").glob("*.md"))}
    documents.update(catalog.documents())
    questions = json.loads((HERE / "questions.json").read_text(encoding="utf-8"))
    everything = flat("\n".join(documents.values()))
    for q in questions:
        found = everything.count(flat(q["passage"]))
        if found != 1 or q["group"] not in GROUPS:
            sys.exit(f"The passage must be in the documents once, and is {found} times: {q['question']}")
    return documents, questions


def index(base, documents):
    for name, text in documents.items():
        call("POST", f"/knowledge-bases/{base}/documents", {"name": name, "text": text})
    deadline = time.time() + 900
    while time.time() < deadline:
        listed = call("GET", f"/knowledge-bases/{base}/documents")["data"]
        failed = [d for d in listed if d["status"] == "failed"]
        if failed:
            sys.exit(f"Not indexed: {failed[0]['name']}: {failed[0]['error']}")
        if all(d["status"] == "completed" for d in listed):
            return sum(d["chunks"] for d in listed), sum(d["tokens"] for d in listed)
        time.sleep(1)
    sys.exit("The indexing took more than 15 minutes.")


def rank(base, question):
    """Position of the expected passage among the results, or None."""
    results = call("POST", f"/v1/vector_stores/{base}/search", {"query": question["question"], "max_num_results": TOP})["data"]
    for position, result in enumerate(results, 1):
        if flat(question["passage"]) in flat(" ".join(part["text"] for part in result["content"])):
            return position
    return None


def main():
    parser = argparse.ArgumentParser(description="Recall@5 of the knowledge bases")
    parser.add_argument("--model", default="openai:text-embedding-3-small")
    model = parser.parse_args().model
    if not os.environ.get("API_KEY"):
        sys.exit("Set API_KEY to one of the server's AGENT_API_KEYS.")

    documents, questions = load()
    digest = hashlib.sha256(json.dumps([documents, questions], sort_keys=True).encode()).hexdigest()[:12]
    base = call("POST", "/knowledge-bases", {"name": "Recall test", "embedding_model": model})["id"]
    try:
        chunks, tokens = index(base, documents)
        print(f"Model {model}, set {digest}: {len(documents)} documents, {chunks} chunks, {tokens} tokens\n")
        if chunks < MIN_CHUNKS:
            sys.exit(f"The set needs at least {MIN_CHUNKS} chunks: with few, almost everything is among the first {TOP}.")
        ranks = [(q, rank(base, q)) for q in questions]
    finally:
        call("DELETE", f"/knowledge-bases/{base}")

    for q, position in ranks:
        print(f"{q['group']:9} {position or 'miss':>4}  {q['question']}")
    print()
    for group in GROUPS + ["total"]:
        hits = [position is not None for q, position in ranks if group in (q["group"], "total")]
        print(f"{group:9} {sum(hits)}/{len(hits)} ({sum(hits) / len(hits):.0%})")


if __name__ == "__main__":
    main()
