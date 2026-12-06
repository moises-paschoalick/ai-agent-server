# Design

## Context

Ver proposal.md (Why) e os specs desta change.

- **Lista atual:** `ai.agent.llm.ModelCatalog` monta `GET /models` com o padrão, os aliases e `agent.llm.providers.<id>.models` dos provedores ativos. Não consulta nenhum provedor.
- **Provedores:** `ProviderRegistry` cria um `LlmProvider` por provedor ativo a partir de `LlmProviderFactory` (`openai-compatible`, `anthropic`, `gemini`), com `ProviderSettings` (`apiKey`, `baseUrl`, `timeout`, `maxRetries`, `maxTokens`). A aplicação não sobe se o provedor padrão estiver sem chave, então o modelo padrão sempre é de um provedor ativo.
- **LangChain4j 1.21** (já no `build.gradle`) traz `dev.langchain4j.model.catalog.ModelCatalog` com `listModels()` → `List<ModelDescription>` (`name`, `displayName`, `type`, `maxInputTokens`, `createdAt`, `owner`) e as implementações `OpenAiModelCatalog` (`baseUrl`, `apiKey`, `connectTimeout`, `readTimeout`), `AnthropicModelCatalog` (`baseUrl`, `apiKey`, `timeout`) e `GoogleAiGeminiModelCatalog` (`baseUrl`, `apiKey`, `timeout`). Não há modalidades de entrada no `ModelDescription`.
- **Front:** `App.tsx` chama `GET /models` e `GET /model`; `Sidebar.tsx` e `AssistantEditor.tsx` usam `<select>` com `modelOptions()` de `services/mappers.ts`.
- **E2E:** o LLM mock (`e2e/mock-llm/server.mjs`) não responde `/models`, o que exercita o fallback.

## Goals / Non-Goals

**Goals:**
- `GET /v1/models` responde rápido mesmo com provedor lento ou fora do ar.
- Nenhuma chamada a provedor por requisição de listagem dentro do TTL.
- Um único seletor no front, reaproveitado pela sidebar e pelo editor de assistant.

**Non-Goals:**
- `GET /v1/models/{id}` (consulta de um modelo). Ids com `/` e `:` complicam a rota e ninguém precisa dela agora.
- Paginação de `/v1/models`: a OpenAI também não pagina essa lista.
- Aquecer o cache na inicialização. A primeira listagem paga a consulta.
- Mudar `GET /models`, a resolução de `model` ou validar `model` contra a lista.

## Decisions

### D1. Lister de modelos por fábrica de provedor

`LlmProviderFactory` ganha `ModelLister modelLister(ProviderSettings settings)`; a chamada HTTP usa o timeout do provedor, e o tempo limite da descoberta só limita quanto a listagem espera (D2), para que uma consulta lenta ainda preencha o cache em segundo plano. `ModelLister.listModels()` devolve `DiscoveredModel(name, displayName, contextWindow, created, chat)`. O `ProviderRegistry` guarda o lister de cada provedor ativo com a descoberta ligada.

- **`openai-compatible`:** cliente próprio (`HttpClient` do JDK + Jackson) para `GET {baseUrl}/models` com `Bearer`. Lê `id`, `created`, `owned_by` e, quando existem (OpenRouter), `name`, `context_length` e `architecture.output_modalities`.
- **`anthropic`:** cliente próprio para `GET {baseUrl}/models?limit=1000`, seguindo `has_more`/`last_id` (`after_id`), com `x-api-key` e `anthropic-version`. Lê `id`, `display_name`, `created_at` e `max_input_tokens` quando vier.
- **`gemini`:** `GoogleAiGeminiModelCatalog` do LangChain4j, que já pagina e classifica o tipo.

- **Por quê não o `ModelCatalog` do LangChain4j em todos (spike da task 1.1):** o `OpenAiModelCatalog` 1.21 só lê `id`, `created` e `owned_by` (nunca preenche `type`, nome ou contexto), o que perde os metadados do OpenRouter e impede o filtro de chat da OpenAI; o `AnthropicModelCatalog` faz uma única chamada sem `limit` e devolve só a primeira página (padrão de 20).
- **Alternativa:** pôr `listModels()` no `LlmProvider`. Mistura duas responsabilidades e complica os fakes de teste do `LlmProvider`.

### D2. Serviço de descoberta com cache por provedor

Nova classe `ModelDiscovery` (pacote `ai.agent.llm`) com um cache por provedor: `{modelos, expiraEm}`. Na listagem:

```
para cada provedor com descoberta ligada (em paralelo, com tempo limite):
  cache valido?  -> usa
  senao          -> listModels() -> filtra -> grava com TTL de sucesso
  falha/timeout  -> grava lista vazia com TTL de falha (e loga provedor + motivo, sem a chave)
```

- Consultas em paralelo num executor de threads virtuais, cada uma com `Future.get(timeout)`. A listagem espera no máximo o tempo limite, não a soma.
- Uma consulta em andamento não é disparada de novo: chamadas simultâneas aguardam o mesmo `Future` (evita uma rajada de requisições ao provedor quando o cache expira).
- Uma consulta que estoura o tempo limite continua rodando e grava o cache quando terminar, para a próxima listagem.
- **Alternativa:** atualização periódica em segundo plano (`@Scheduled`). Consulta provedores mesmo sem ninguém olhar a lista e gasta cota à toa.
- **Alternativa:** Caffeine. Dependência nova para um mapa com cinco entradas.

### D3. Filtro de chat

Cada lister decide `chat` com o que o provedor informa, e `ModelDiscovery` descarta os que não são de chat:

- **`openai-compatible` com `architecture.output_modalities`** (OpenRouter): é chat quando a saída inclui `text`.
- **`openai-compatible` sem esse campo** (OpenAI, xAI): é chat, exceto quando o id contém `embedding`, `whisper`, `tts`, `dall-e`, `gpt-image`, `moderation`, `transcribe`, `realtime`, `sora`, `davinci` ou `babbage`.
- **`anthropic`:** todos são chat.
- **`gemini`:** descarta os `ModelType` diferentes de `CHAT`, `OTHER` e `null`.

- **Por quê:** é melhor mostrar um modelo a mais do que esconder um modelo de chat mal classificado; a lista por nome cobre o ruído conhecido da OpenAI.

**Resultado do spike (task 1.1):** o OpenRouter publica 476 modelos, `google/gemini-3-flash-preview` entre eles (contexto 1.048.576, entrada com `image`); 457 têm saída só `text`, e os demais incluem `text` junto de imagem, áudio ou vídeo. Os catálogos do LangChain4j se comportam como descrito na D1. A lista da OpenAI não foi consultada com chave real; o filtro por nome segue os nomes públicos dos modelos não-chat da OpenAI.

### D4. Configuração

```properties
agent.llm.discovery.enabled=${AGENT_LLM_DISCOVERY:true}
agent.llm.discovery.ttl=${AGENT_LLM_DISCOVERY_TTL:1h}
agent.llm.discovery.failure-ttl=${AGENT_LLM_DISCOVERY_FAILURE_TTL:1m}
agent.llm.discovery.timeout=${AGENT_LLM_DISCOVERY_TIMEOUT:5s}
# por provedor (opcional, padrão herda o global):
agent.llm.providers.<id>.discover=false
```

`AgentLlmProperties` ganha o registro `Discovery` e o campo `discover` (`Boolean`, `null` herda) em `Provider`. O comentário de `models` em `application.properties` passa a dizer "favoritos e fallback".

- **Por quê o desligamento por provedor:** provedores compatíveis com OpenAI hospedados localmente (vLLM, Ollama) às vezes não têm `/models` ou devolvem lixo.

### D5. Montagem da lista

`ModelCatalog` (o da aplicação) passa a montar uma lista de `ModelEntry(id, ownedBy, displayName, contextWindow, created, favorite)` na ordem do spec, com `LinkedHashMap` por `id` para manter a primeira ocorrência. `models()` (de `GET /models`) continua igual, derivado só das partes configuradas, sem descoberta.

- `context_window` vem de `maxInputTokens`; `created` de `createdAt` (0 quando ausente); `display_name` de `displayName`.
- Alias: `owned_by` `alias`, `display_name` = alvo do alias (`openrouter:...`), para o front mostrar para onde aponta.
- Modelo padrão: `owned_by` = id do provedor.

### D6. Controller `/v1/models`

`ai.agent.api.v1.ModelsController` com `GET /v1/models` → `{"object":"list","data":[...]}`, em snake_case como o resto do `/v1`. A autenticação vem da regra existente do `SecurityConfig` (tudo protegido fora de `/health`, `/error` e `OPTIONS`). Sem `first_id`/`has_more`, como na OpenAI.

### D7. Front: um combobox próprio

Novo `components/ModelSelect.tsx`, sem biblioteca: um campo de texto que abre uma lista filtrada, com navegação por teclado (setas, Enter, Esc), seção "Favorites" e grupos por `owned_by`. Enter com texto sem correspondência usa o texto como modelo. O componente recebe `models: ModelInfo[]`, `value` e `onChange`; `Sidebar.tsx` e `AssistantEditor.tsx` trocam o `<select>` por ele.

- `services/api.ts` ganha `listModels()` → `GET /v1/models`; `App.tsx` usa essa chamada no lugar de `getModels()`. `modelOptions()` passa a trabalhar com `ModelInfo` e continua inserindo o valor atual quando falta.
- Com centenas de itens, a lista renderiza no máximo um número fixo de resultados (por exemplo 200) e mostra "refine the search" no fim; não há virtualização.
- **Alternativa:** `<datalist>`. Sem grupos, sem controle de estilo e com comportamento diferente entre navegadores.
- **Alternativa:** uma lib de combobox (Headless UI, downshift). Dependência nova para um único componente.

## Risks / Trade-offs

- [Classificação de tipo pobre na OpenAI ou no OpenRouter] → spike na primeira task; filtro por nome restrito a `openai-compatible` se precisar (D3).
- [Lista do OpenRouter com centenas de itens pesa no front] → limite de itens renderizados e busca (D7); a resposta JSON tem poucas centenas de KB.
- [Primeira listagem lenta (até o tempo limite)] → limite de 5 s e consultas em paralelo; depois disso, cache.
- [Cota ou rate limit do provedor gasta com `/models`] → TTL de 1 h e uma única consulta em andamento por provedor (D2).
- [A chave do provedor vazar em log de erro] → logar só id do provedor, tipo da exceção e status; nunca a mensagem crua da requisição.
- [Modelo descoberto que não serve para o fluxo do agente (sem suporte a tools)] → aceito: a escolha é do usuário, e o erro do provedor chega pela tradução existente.

## Migration Plan

Sem migração de dados. Depois do deploy, `GET /v1/models` passa a consultar os provedores ativos. Para voltar ao comportamento anterior sem novo deploy: `AGENT_LLM_DISCOVERY=false`. `GET /models` não muda, então clientes externos não são afetados.
