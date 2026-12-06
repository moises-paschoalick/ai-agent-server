# Tasks

## 1. Spike da classificação de tipo

- [x] 1.1 Com chaves reais (`OPENAI_API_KEY` e `OPENROUTER_API_KEY`), listar os modelos pelo `OpenAiModelCatalog` do LangChain4j 1.21 e anotar a distribuição de `ModelType` de cada provedor, e se `google/gemini-3-flash-preview` aparece no OpenRouter (design D3); verificar registrando o resultado e a decisão sobre o filtro extra por nome no design.md, numa nota curta abaixo de D3

## 2. Configuração e catálogo por provedor

- [x] 2.1 Adicionar `agent.llm.discovery.*` (`enabled`, `ttl`, `failure-ttl`, `timeout`) e `agent.llm.providers.<id>.discover` em `AgentLlmProperties` e em `application.properties`, com o comentário de `models` dizendo "favoritos e fallback" (design D4); verificar com teste de binding das propriedades, inclusive os padrões e o `discover` herdando o global
- [x] 2.2 Adicionar `catalog(id, settings)` em `LlmProviderFactory` e implementar nas três fábricas (`OpenAiModelCatalog` com `baseUrl`, `AnthropicModelCatalog`, `GoogleAiGeminiModelCatalog`), com o tempo limite da descoberta, e expor no `ProviderRegistry` só para provedores ativos com descoberta ligada (design D1); verificar em `ProviderFactoriesTest` e `ProviderRegistryTest` que o catálogo usa a base URL do provedor e que provedor inativo ou com `discover=false` não tem catálogo

## 3. Descoberta com cache e fallback

- [x] 3.1 Implementar `ModelDiscovery`: consultas em paralelo com tempo limite, cache por provedor com TTL de sucesso e de falha, uma consulta em andamento por provedor e filtro de tipo (design D2, D3); verificar com testes usando catálogos falsos que cobrem os cenários do spec `llm-providers` (cache dentro do TTL, expirado, provedor com erro, provedor lento, embedding descartado, descoberta desligada)
- [x] 3.2 Garantir que a falha de descoberta loga só id do provedor, tipo do erro e status, sem chave (design, Riscos); verificar com teste que captura o log de uma falha com chave conhecida e confirma que ela não aparece

## 4. GET /v1/models

- [x] 4.1 Estender o `ModelCatalog` da aplicação para montar as entradas na ordem do spec (padrão, aliases, declarados, descobertos), sem ids repetidos e com `favorite`, mantendo `models()` de `GET /models` igual (design D5); verificar com `ModelCatalogTest` cobrindo os cenários de ordem, favorito também descoberto, alias e provedor inativo, e que os testes existentes de `GET /models` continuam passando sem mudança
- [x] 4.2 Criar `GET /v1/models` em `ai.agent.api.v1` no formato `{"object":"list","data":[...]}` com os campos do spec `v1-models` (design D6); verificar com teste de controller (200 com a API key, 401 sem ela, campos `null` quando o provedor não informa)
- [x] 4.3 Documentar `GET /v1/models` e as variáveis `AGENT_LLM_DISCOVERY*` em `docs/collection/` (OpenAPI, Postman via `generate.py`, referência) e no `.env.example`; verificar que o `openapi.yaml` é válido e que a coleção regenerada inclui a rota

## 5. Seletor de modelo no front

- [x] 5.1 Adicionar `listModels()` (`GET /v1/models`) e o tipo `ModelInfo` em `services/api.ts`/`types.ts`, e adaptar `modelOptions()` para `ModelInfo` mantendo o valor atual quando falta (design D7); verificar com `api.test.ts` e `mappers.test.ts` atualizados
- [x] 5.2 Criar `components/ModelSelect.tsx` com busca por id e nome, favoritos no topo, grupos por `owned_by`, teclado, limite de itens renderizados e uso do texto digitado como modelo (design D7); verificar com testes da função de filtro e agrupamento em `mappers.test.ts` e `npm run typecheck`
- [x] 5.3 Trocar o `<select>` de `Sidebar.tsx` e `AssistantEditor.tsx` pelo `ModelSelect`, e o `App.tsx` passar a carregar `GET /v1/models`, com a tela carregando mesmo se a chamada falhar; verificar com `npm test`, `npm run build` e manualmente no navegador os cenários do spec `web-frontend` (troca de modelo, busca `gemini-3`, modelo digitado, modelo atual fora da lista, `/v1/models` com erro)

## 6. Verificação integrada

- [x] 6.1 Rodar `openspec validate model-discovery --strict`, `cd backend && ./gradlew test` e `cd frontend && npm test && npm run typecheck`; todos devem passar
- [x] 6.2 Rodar o E2E (o LLM mock não tem `/models`, então exercita o fallback) e confirmar que passa sem mudança nos flows
- [x] 6.3 Com `OPENROUTER_API_KEY` real: subir o backend, conferir que `GET /v1/models` lista `openrouter:google/gemini-3-flash-preview`, escolher o modelo no seletor do front e rodar `e2e/smoke-providers.sh openrouter:google/gemini-3-flash-preview` com PASS

## Workflow follow-up

- Arquivar com `/opsx:archive`, criando `v1-models` e atualizando `llm-providers` e `web-frontend`.
