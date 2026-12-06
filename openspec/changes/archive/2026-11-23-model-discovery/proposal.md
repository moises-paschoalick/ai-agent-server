# Proposal

## Why

O seletor de modelos do front mostra só o que está em `agent.llm.providers.<id>.models`, e como essas listas vêm vazias por padrão, na prática aparece apenas o modelo padrão (`openai:gpt-5.4-mini`). O provedor `openrouter` já funciona, mas ninguém descobre os modelos dele sem digitar o id à mão. Os provedores já publicam a própria lista de modelos (`GET /models` da OpenAI, do OpenRouter e da xAI, `GET /v1/models` da Anthropic, `GET /v1beta/models` do Gemini), e o LangChain4j 1.21, já usado no projeto, tem um `ModelCatalog` para cada tipo de provedor (`OpenAiModelCatalog` com `baseUrl`, `AnthropicModelCatalog`, `GoogleAiGeminiModelCatalog`). A lista pode ser descoberta, e não mantida à mão.

## What Changes

- **Descoberta de modelos:** para cada provedor ativo, o servidor consulta a lista de modelos do provedor, mantém só os de chat e guarda o resultado em cache com tempo de expiração. A falha ou demora de um provedor não derruba a lista dos outros.
- **`agent.llm.providers.<id>.models` passa a ser favoritos e fallback:** os modelos declarados aparecem antes dos descobertos e são usados sozinhos quando a consulta ao provedor falha. Sem a consulta, o comportamento é o de hoje.
- **Novo `GET /v1/models`**, no formato da OpenAI (`{"object":"list","data":[{"id","object":"model","owned_by",...}]}`), com o id no formato `<provedor>:<modelo>` que o campo `model` já aceita, os aliases, e campos extras para o front (nome de exibição, janela de contexto quando o provedor informar, favorito). Exige a API key, como as demais rotas `/v1`.
- **`GET /models` não muda:** continua devolvendo a lista de strings de hoje, só com padrão, aliases e modelos declarados.
- **Front:** o seletor de modelo (sidebar e editor de assistant) passa a usar `GET /v1/models` e vira um combobox com busca, favoritos no topo e os demais agrupados por provedor. O valor atual continua aparecendo mesmo quando não está na lista.
- **Validação:** smoke real com `openrouter:google/gemini-3-flash-preview` pelo `e2e/smoke-providers.sh`.

Fora desta change: tradução do front (i18n), marcação de modelos com visão (o `ModelDescription` do LangChain4j não expõe modalidades de entrada) e qualquer mudança na resolução do campo `model`.

## Capabilities

### New Capabilities

- `v1-models`: listagem de modelos no contrato `/v1`, no formato da OpenAI, com os modelos descobertos, os favoritos e os aliases.

### Modified Capabilities

- `llm-providers`: descoberta da lista de modelos de cada provedor ativo, com filtro de modelos de chat, cache, fallback para os modelos declarados e falha isolada por provedor.
- `web-frontend`: o seletor de modelo usa `GET /v1/models`, com busca, favoritos no topo e agrupamento por provedor.

## Impact

- **Backend:** `ai.agent.llm.ModelCatalog` (ou uma classe nova de descoberta ao lado dele), `ProviderRegistry`/fábricas de provedor para montar o catálogo de cada tipo, `AgentLlmProperties` (TTL do cache e liga/desliga da descoberta), novo controller em `ai.agent.api.v1`.
- **Front:** `services/api.ts`, `services/mappers.ts` (`modelOptions`), novo componente de combobox usado em `Sidebar.tsx` e `AssistantEditor.tsx`.
- **Config e docs:** `application.properties`, `.env.example`, `docs/collection/` (OpenAPI, Postman, referência).
- **Dependências:** nenhuma nova; usa os módulos do LangChain4j já presentes.
- **Risco a verificar primeiro:** se o catálogo da OpenAI e o do OpenRouter classificam o `type` de chat de forma confiável. Exige chave real.
- **Rede:** chamadas de saída para os provedores ao montar a lista, limitadas pelo cache.
