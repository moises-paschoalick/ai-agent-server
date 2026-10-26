# Design

## Context

- `configuration/LangChainConfig` cria um único `OpenAiChatModel` a partir de `agent.llm.api-key`, `base-url`, `model` e `temperature`. É o único arquivo que importa uma classe de fornecedor.
- O único consumidor do `ChatModel` é o `PromptController` (`/ai/joke`), que chama `chat(ChatRequest)`, lê `modelName()` da resposta, usa `@Value("${agent.llm.model}")` como reserva e converte `RateLimitException`, `TimeoutException` e as demais exceções em 429, 504 e 502.
- Testes: `StubChatModel` entra como `@Primary` via `@Import(StubChatModelConfig)`. As propriedades de teste definem só `agent.llm.api-key=test-key`.
- O `.env` local tem apenas `LLM_API_KEY`. Há chaves para OpenAI e OpenRouter/Grok; não há para Anthropic e Gemini.
- Na 1.21, `ChatRequest.Builder.parameters(ChatRequestParameters)` aceita parâmetros por chamada; `OpenAiChatRequestParameters` tem `parallelToolCalls`; `AnthropicChatRequestParameters` tem `disableParallelToolUse`; o Gemini não tem controle equivalente.

## Goals / Non-Goals

**Goals:**
- Um ponto único (`LlmGateway`) para qualquer código que chame um modelo, com o provedor escolhido pelo campo `model`.
- O `.env` atual continua funcionando sem mudança.
- Testes sem rede usando um provedor falso registrado como os reais.

**Non-Goals:**
- Tools nas chamadas (feature 004). O pedido de uma tool por vez é traduzido e testado aqui, mas só passa a ser usado pelo motor.
- Tradução central de exceções. Continua no `PromptController` até a 004.
- Smoke real de Anthropic e Gemini (sem chave; fica para o CA-12 da 009).

## Decisions

### D1. Fábricas por tipo e provedores por configuração

`LlmProviderFactory` (interface com `type()` e `create(id, ProviderProperties)`) tem três implementações em `llm/provider/`: `OpenAiCompatibleProviderFactory`, `AnthropicProviderFactory` e `GeminiProviderFactory`. O `ProviderRegistry` recebe todas as fábricas como beans e, para cada `agent.llm.providers.<id>`, escolhe a fábrica pelo `type`. Tipo sem fábrica faz a aplicação não subir.

Isso deixa os testes registrarem um tipo `stub` (D7) pelo mesmo caminho dos provedores reais.

*Alternativa:* um `switch` no registro. Rejeitada: obrigaria o registro a importar classes de fornecedor e impediria o provedor falso.

### D2. Um `ChatModel` por (provedor, modelo), criado sob demanda

Cada `LlmProvider` guarda um `ConcurrentHashMap<String, ChatModel>` e cria o cliente na primeira chamada de cada modelo, com chave, base URL, timeout, retentativas e nome do modelo do builder. Temperatura, `top_p`, limite de tokens e tools vão por chamada em `ChatRequestParameters`.

*Alternativa:* um cliente por provedor e o modelo por chamada. Rejeitada porque nem todo adaptador garante aceitar o modelo só por chamada (não dá para confirmar Anthropic e Gemini sem chave), e o custo de um cliente por modelo é baixo.

### D3. `ModelRouter` puro e `LlmGateway` como fachada

- `ModelRouter.resolve(String model)` devolve `ResolvedModel(providerId, modelName, temperature)` seguindo a spec `llm-providers`, e lança `ValidationException` para provedor inativo. Não faz I/O, então é testado sem Spring.
- `LlmGateway.chat(String model, List<ChatMessage> messages, CallOptions options)` resolve o modelo, monta o `ChatRequest` com os parâmetros do provedor e devolve `LlmResult(providerId, modelName, ChatResponse)`.
- `CallOptions(temperature, topP, maxTokens, oneToolAtATime)` é o vocabulário neutro que cada provedor traduz em `parameters(CallOptions, ResolvedModel)`.

### D4. Propriedades e compatibilidade

`AgentLlmProperties` (`@ConfigurationProperties("agent.llm")`) com `default`, `temperature`, `timeout`, `maxRetries`, `providers` (mapa de id para `type`, `apiKey`, `baseUrl`, `timeout`, `maxRetries`, `maxTokens`) e `aliases` (mapa de nome para `model` e `temperature`). O `application.properties` declara `openai`, `anthropic`, `gemini`, `openrouter` e `xai`.

Para manter o `.env` atual:

```properties
agent.llm.default=${AGENT_LLM_DEFAULT:openai:${AGENT_LLM_MODEL:gpt-5.4-mini}}
agent.llm.providers.openai.api-key=${OPENAI_API_KEY:${LLM_API_KEY:}}
agent.llm.providers.openai.base-url=${AGENT_LLM_BASE_URL:https://api.openai.com/v1}
```

### D5. Validação na inicialização

O `ProviderRegistry` valida, no construtor:
- tipo conhecido;
- `default` no formato `provider:modelo`, com o provedor padrão ativo;
- todo alias apontando para provedor declarado.

Falha gera `IllegalStateException` com o id do provedor ou o nome do alias, e a aplicação não sobe.

### D6. Isolamento de fornecedor

Um teste varre `src/main/java` e falha se algum arquivo fora de `com/agentcore/llm/provider/` importar `dev.langchain4j.model.openai`, `.anthropic` ou `.googleai` (D-6, CA-10).

### D7. Provedor falso nos testes

`StubChatModel` passa a ser servido por uma `StubProviderFactory` (`type() = "stub"`), anotada com `@Component` nas fontes de teste e encontrada pelo scan de componentes. As propriedades de teste trocam `agent.llm.api-key` por:

```properties
agent.llm.default=stub:stub-model
agent.llm.providers.stub.type=stub
agent.llm.providers.stub.api-key=test-key
```

Assim todos os testes sobem sem rede e sem `.env`, e o `StubChatModelConfig` com `@Primary` deixa de existir.

### D8. Health check com `?model=`

O `PromptController` troca o `ChatModel` pelo `LlmGateway`, lê o parâmetro de query `model` em `GET` e `POST`, recusa valores com mais de 200 caracteres e devolve `provider` e o nome do modelo, com o modelo resolvido como reserva quando o provedor não informar o nome. A tradução de exceções continua igual.

## Risks / Trade-offs

- [Adaptadores `anthropic` e `gemini` sem teste real] → Testes unitários de construção e de tradução de parâmetros; smoke real no CA-12 (feature 009). O README marca os dois como "não verificados ao vivo".
- [Exceções podem não vir iguais entre adaptadores (R-9)] → O `PromptController` cai em 502 para o que não reconhece; verificação completa junto com o smoke da 009.
- [Download das dependências novas exige rede no primeiro build] → Única etapa com rede; os testes continuam offline depois.
- [Cache de clientes cresce com modelos arbitrários vindos de `?model=`] → Limitado na prática; o `/ai/**` ganha API key na 006. Se virar problema, limitar o tamanho do cache.
- [Propriedades `agent.llm.api-key`, `base-url` e `model` deixam de existir] → As variáveis de ambiente antigas continuam valendo (D4); o README documenta as novas.

## Migration Plan

Sem dados persistidos. O `.env` atual funciona sem mudança. Rollback: reverter os commits da change.
