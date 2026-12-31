<p align="right"><a href="providers.md">ENG</a> | <strong>PT</strong></p>

# Provedores de LLM compatíveis

[← Voltar ao README](../../README.pt-BR.md)

## TL;DR

- **O que é:** como usar Azure OpenAI, AWS Bedrock ou modelos nos seus servidores (Ollama, vLLM, LM Studio).
- **Como:** poucas linhas com `type=openai-compatible`, uma URL base e uma chave.
- **Ainda não funciona:** Claude, Nova e Llama pela Converse API do Bedrock, Entra ID e papéis do IAM.
- **Não testado aqui com contas reais:** rode o smoke test antes.

---

Além dos provedores já declarados ([configuração](configuration.pt-BR.md#provedores)), o tipo `openai-compatible` funciona com qualquer API no formato Chat Completions da OpenAI: só precisa de uma URL base e de uma chave. Isso cobre o Azure OpenAI, parte do AWS Bedrock e modelos rodando nos seus próprios servidores. Um provedor novo são poucas linhas de configuração, em `backend/src/main/resources/application.properties` ou num arquivo externo passado com `SPRING_CONFIG_ADDITIONAL_LOCATION`.

| Onde | Funciona hoje | Como |
| --- | --- | --- |
| Azure OpenAI | sim | `openai-compatible`, API v1 |
| AWS Bedrock, modelos compatíveis com a OpenAI (gpt-oss e outros) | sim | `openai-compatible`, chave de API do Bedrock |
| AWS Bedrock, Claude, Nova e Llama pela API Converse | não | precisa de um tipo `bedrock` ([roadmap](../features/roadmap.md), item 11) ou de um gateway |
| Seus próprios servidores (Ollama, vLLM, LM Studio) | sim | `openai-compatible`, URL local |

Nenhum destes foi testado aqui com uma conta real: as configurações seguem a documentação dos provedores. Confira com o [teste de fumaça](development.pt-BR.md) antes de depender deles.

## Azure OpenAI

A API v1 do Azure OpenAI aceita um cliente OpenAI comum em `https://<recurso>.openai.azure.com/openai/v1/`, com a chave de API do recurso.

```properties
agent.llm.providers.azure.type=openai-compatible
agent.llm.providers.azure.base-url=https://<recurso>.openai.azure.com/openai/v1
agent.llm.providers.azure.api-key=${AZURE_OPENAI_API_KEY:}
agent.llm.providers.azure.models=meu-deployment-gpt
agent.llm.providers.azure.discover=false
```

- O modelo é o **nome do deployment**, não o nome do modelo: declare os deployments em `models` e desligue a descoberta. Use como `azure:meu-deployment-gpt`.
- A nota de inteligência e o preço vêm da OpenRouter pelo nome do modelo, então um deployment com nome próprio fica sem IQ e o custo aparece como "no price".
- Só a chave de API funciona. Login sem chave com Entra ID (managed identity) está no roadmap (item 11).

## AWS Bedrock

O Bedrock oferece o formato Chat Completions no endpoint de runtime, com uma **chave de API do Bedrock** enviada como Bearer:

```properties
agent.llm.providers.bedrock.type=openai-compatible
agent.llm.providers.bedrock.base-url=https://bedrock-runtime.<região>.amazonaws.com/openai/v1
agent.llm.providers.bedrock.api-key=${BEDROCK_API_KEY:}
agent.llm.providers.bedrock.models=openai.gpt-oss-120b-1:0
agent.llm.providers.bedrock.discover=false
```

- Isso cobre os modelos que o Bedrock serve nesse formato, como os modelos abertos da OpenAI (`openai.gpt-oss-120b-1:0`, `openai.gpt-oss-20b-1:0`). O Bedrock também tem um endpoint de compatibilidade (`bedrock-mantle`) com mais modelos; o card do modelo no console do Bedrock dá a URL exata.
- **O Claude no Bedrock não passa por esse endpoint**, e o tipo `anthropic` só fala com a API da própria Anthropic. Dois caminhos para usá-lo:
  - um tipo de provedor `bedrock` com o `BedrockChatModel` do LangChain4j (API Converse), que também aceita credenciais IAM (roadmap, item 11);
  - um gateway que expõe o Bedrock no formato da OpenAI (LiteLLM, Bedrock Access Gateway), declarado como `openai-compatible`; é mais um serviço para operar.
- Hoje só a chave de API funciona; papéis IAM (SigV4) vêm com o tipo `bedrock`.

## Modelos nos seus próprios servidores

Ollama, vLLM, LM Studio e servidores parecidos expõem `/v1` no formato da OpenAI. Nada sai da sua rede, o que também resolve onde os dados são processados.

```properties
agent.llm.providers.local.type=openai-compatible
agent.llm.providers.local.base-url=http://localhost:11434/v1
agent.llm.providers.local.api-key=qualquer-valor
```

| Servidor | URL base usual |
| --- | --- |
| Ollama | `http://localhost:11434/v1` |
| vLLM | `http://localhost:8000/v1` |
| LM Studio | `http://localhost:1234/v1` |

- Um provedor só fica ativo com a chave preenchida: ponha qualquer valor se o servidor não pede nenhuma.
- A lista de modelos é lida do `/v1/models` do servidor, então a descoberta pode ficar ligada.
- No Docker, `localhost` é o próprio container: use o nome do servidor na rede, ou `host.docker.internal`.
- **Tools** dependem do modelo e do servidor: o vLLM precisa do tool calling ligado na partida (`--enable-auto-tool-choice` e um `--tool-call-parser` do modelo), e modelos pequenos costumam chamar tools mal. Teste um assistant com tools antes de usá-lo num channel.
- **Streaming** precisa funcionar, também com tools: nas conversas, o servidor sempre recebe a resposta do modelo em streaming, inclusive no `/v1` e nos canais, para que ela possa ser parada.
- Esses modelos não têm preço por token, então o custo aparece como "no price".

## Modelos de embedding

As bases de conhecimento precisam de um modelo que transforma texto em vetores. Os tipos `openai-compatible` e `gemini` têm esses modelos; o Anthropic não. Modelos sugeridos, com o preço de entrada por 1M de tokens em dezembro de 2026:

| Modelo | Preço |
| --- | --- |
| `openai:text-embedding-3-small` | US$ 0,02 |
| `openai:text-embedding-3-large` | US$ 0,13 |
| `gemini:gemini-embedding-001` | US$ 0,15 |
| `gemini:gemini-embedding-2` | US$ 0,20 |

Outro modelo de embedding de um provedor ativo também funciona, escrito como `provedor:modelo`, mas o custo aparece como "sem preço". O padrão das novas bases é [`AGENT_EMBEDDING_MODEL`](configuration.pt-BR.md#outras-configurações).

## Escolhendo para uma empresa regulada

- **Os dados ficam na empresa:** um modelo nos próprios servidores, ou Azure e Bedrock na conta e na região de nuvem da própria empresa.
- **Sem chaves fixas:** hoje todo provedor usa uma chave; Entra ID e papéis IAM estão no roadmap (item 11).
- **Quais modelos podem receber dados:** uma lista de modelos aprovados pelo administrador está no roadmap (item 10).
