<p align="right"><strong>ENG</strong> | <a href="providers.pt-BR.md">PT</a></p>

# Compatible LLM providers

[← Back to the README](../../README.md)

## TL;DR

- **What it is:** how to use Azure OpenAI, AWS Bedrock or models on your own servers (Ollama, vLLM, LM Studio).
- **How:** a few lines with `type=openai-compatible`, a base URL and a key.
- **Does not work yet:** Claude, Nova and Llama by Bedrock's Converse API, Entra ID and IAM roles.
- **Not tested here with real accounts:** run the smoke test first.

---

Besides the built-in providers ([configuration](configuration.md#providers)), the `openai-compatible` type works with any API that speaks the OpenAI Chat Completions format: it needs only a base URL and a key. That covers Azure OpenAI, part of AWS Bedrock and models running on your own servers. A new provider is a few lines of configuration, in `backend/src/main/resources/application.properties` or in an external file passed with `SPRING_CONFIG_ADDITIONAL_LOCATION`.

| Where | Works today | How |
| --- | --- | --- |
| Azure OpenAI | yes | `openai-compatible`, v1 API |
| AWS Bedrock, OpenAI-compatible models (gpt-oss and others) | yes | `openai-compatible`, Bedrock API key |
| AWS Bedrock, Claude, Nova, Llama by the Converse API | no | needs a `bedrock` provider type ([roadmap](../features/roadmap.md), item 11) or a gateway |
| Your own servers (Ollama, vLLM, LM Studio) | yes | `openai-compatible`, local URL |

None of these was tested here against a real account: the settings follow the providers' documentation. Check them with the [smoke test](development.md#smoke-test-with-real-providers) before relying on them.

## Azure OpenAI

The v1 API of Azure OpenAI accepts a plain OpenAI client at `https://<resource>.openai.azure.com/openai/v1/`, with the resource's API key.

```properties
agent.llm.providers.azure.type=openai-compatible
agent.llm.providers.azure.base-url=https://<resource>.openai.azure.com/openai/v1
agent.llm.providers.azure.api-key=${AZURE_OPENAI_API_KEY:}
agent.llm.providers.azure.models=my-gpt-deployment
agent.llm.providers.azure.discover=false
```

- The model is the **deployment name**, not the model's own name: declare the deployments in `models` and turn discovery off. Use them as `azure:my-gpt-deployment`.
- The intelligence score and price come from OpenRouter by model name, so a deployment with its own name shows no IQ and its cost shows as "no price".
- Only the API key works. Keyless login with Entra ID (managed identity) is on the roadmap (item 11).

## AWS Bedrock

Bedrock offers the Chat Completions format on the runtime endpoint, with a **Bedrock API key** sent as a Bearer token:

```properties
agent.llm.providers.bedrock.type=openai-compatible
agent.llm.providers.bedrock.base-url=https://bedrock-runtime.<region>.amazonaws.com/openai/v1
agent.llm.providers.bedrock.api-key=${BEDROCK_API_KEY:}
agent.llm.providers.bedrock.models=openai.gpt-oss-120b-1:0
agent.llm.providers.bedrock.discover=false
```

- This covers the models Bedrock serves in that format, such as OpenAI's open models (`openai.gpt-oss-120b-1:0`, `openai.gpt-oss-20b-1:0`). Bedrock also has a compatibility endpoint (`bedrock-mantle`) with more models; the model card in the Bedrock console gives its exact URL.
- **Claude on Bedrock does not go through this endpoint**, and the `anthropic` type talks only to Anthropic's own API. Two ways to use it:
  - a `bedrock` provider type built on LangChain4j's `BedrockChatModel` (Converse API), which also takes IAM credentials (roadmap, item 11);
  - a gateway that exposes Bedrock in the OpenAI format (LiteLLM, Bedrock Access Gateway), declared as `openai-compatible`; it is one more service to run.
- Only the API key works today; IAM roles (SigV4) come with the `bedrock` type.

## Models on your own servers

Ollama, vLLM, LM Studio and similar servers expose `/v1` in the OpenAI format. Nothing leaves your network, which also settles where the data is processed.

```properties
agent.llm.providers.local.type=openai-compatible
agent.llm.providers.local.base-url=http://localhost:11434/v1
agent.llm.providers.local.api-key=any-value
```

| Server | Usual base URL |
| --- | --- |
| Ollama | `http://localhost:11434/v1` |
| vLLM | `http://localhost:8000/v1` |
| LM Studio | `http://localhost:1234/v1` |

- A provider is active only when its key is set: put any value if the server asks for none.
- The model list is read from the server's `/v1/models`, so discovery can stay on.
- In Docker, `localhost` is the container itself: use the server's host name on the network, or `host.docker.internal`.
- **Tools** depend on the model and on the server: vLLM needs tool calling turned on when it starts (`--enable-auto-tool-choice` and a `--tool-call-parser` for the model), and small models often call tools badly. Test an assistant with tools before using it in a channel.
- **Streaming** must work, with tools too: the server always streams from the model in conversations, also on `/v1` and in channels, so that an answer can be stopped.
- These models have no per-token price, so their cost shows as "no price".

## Embedding models

Knowledge bases need a model that turns text into vectors. The `openai-compatible` and `gemini` types have them; Anthropic does not. Suggested models, with the input price per 1M tokens as of December 2026:

| Model | Price |
| --- | --- |
| `openai:text-embedding-3-small` | US$ 0.02 |
| `openai:text-embedding-3-large` | US$ 0.13 |
| `gemini:gemini-embedding-001` | US$ 0.15 |
| `gemini:gemini-embedding-2` | US$ 0.20 |

Another embedding model of an active provider also works, written as `provider:model`, but its cost shows as "no price". The default for new bases is [`AGENT_EMBEDDING_MODEL`](configuration.md#other-settings).

## Choosing one for a regulated company

- **Data stays in the company:** a model on its own servers, or Azure and Bedrock in the company's own cloud account and region.
- **No fixed keys:** today every provider uses a key; Entra ID and IAM roles are on the roadmap (item 11).
- **Which models can receive data:** an administrator's list of approved models is on the roadmap (item 10).
