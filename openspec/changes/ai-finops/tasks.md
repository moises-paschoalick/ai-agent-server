## 1. Custo de cada chamada

- [x] 1.1 Criar `ModelPrices.pricing(modelId)`, que resolve alias pelo `ModelRouter` e lê o preço só do cache: `ModelDiscovery.cached` e, para `openai`, `anthropic`, `gemini` e `xai`, um novo `OpenRouterReference.cachedModels()` (sem disparar consulta), com o mesmo casamento de nomes de `complete`. Testar modelo da OpenRouter, modelo direto completado, alias, cache vazio e modelo desconhecido
- [x] 1.2 Criar o cálculo do custo (`BigDecimal`, 10 casas): entrada, saída e total; nulo sem preço ou sem tokens; zero para preço zero. Testar o exemplo da spec (1.000 e 200 tokens a 0,5 e 3 → 0,0011)
- [x] 1.3 `AuditEvent` ganha `cost_usd`, `input_cost_usd` e `output_cost_usd` (nulos fora de `llm_call`); migração `V5__audit_cost.sql` com as três colunas `numeric(20,10)`; `PostgresAuditLog` grava e lê. Testar no teste do Postgres (Testcontainers) e no de `GET /audit/events`
- [x] 1.4 `AgentRunner.auditCall` grava o custo com o preço do momento; os `RunOutcome` ganham `costUsd`, somado entre as chamadas e nulo quando uma delas não tem preço. Testar uma execução com system tool no meio e outra com modelo sem preço

## 2. Resposta do chat

- [x] 2.1 `ChatReply.Metadata` ganha `prompt_tokens`, `completion_tokens` e `cost_usd`, com e sem streaming. Testar no teste do `/chat` e no de streaming; o `/v1` não muda

## 3. Totais

- [x] 3.1 `AuditLog.costs(CostQuery)` → `CostReport` com `total`, `by_model`, `by_thread` e `by_assistant` (custos, tokens, chamadas, chamadas sem preço, custo por 1M tokens), ordenados do mais caro. Implementar em `InMemoryAuditLog` e em `PostgresAuditLog` (SQL com `GROUP BY`). Testar as duas com os mesmos casos, inclusive o exemplo da spec (0,002 + 0,001 + uma sem preço)
- [x] 3.2 `GET /usage/costs` com `since`, `until`, `thread_id` e `store`; padrão de 30 dias, ou a thread inteira com `thread_id`; 400 `invalid_request` para datas inválidas ou `since` depois de `until`; mesma autenticação do contrato síncrono. Testar a rota, o filtro por thread e os erros

## 4. Front

- [x] 4.1 `types.ts` e `api.ts`: `cost_usd`, `prompt_tokens` e `completion_tokens` no metadata e `getUsageCosts(params)`; em `mappers`, `formatCost` (quatro algarismos significativos abaixo de US$ 0,01, duas casas acima, "no price" para nulo). Testar no `mappers.test.ts`
- [x] 4.2 `MessageItem`: linha sob cada resposta com tokens e custo, sempre visível. `HistoryView` passa a ler `cost_usd`
- [x] 4.3 Cabeçalho do chat: custo e tokens da thread aberta, recarregados depois de cada resposta e ao trocar de thread; `~` e dica com o número de chamadas sem preço
- [x] 4.4 Página **Costs** no menu lateral: cartões com os totais, filtro Today / 7 days / 30 days (padrão), tabelas por modelo, por thread (abre o chat) e por assistant (pelo nome), aviso de valores estimados e de armazenamento em memória, estado vazio

## 5. Docs e verificação

- [x] 5.1 Documentar `GET /usage/costs`, os campos novos do metadata e o `cost_usd` dos eventos na coleção (`docs/collection/generate.py`) e a página Costs no guia do playground (EN e pt-BR)
- [x] 5.2 Rodar `./gradlew test`, `npm test` e `openspec validate ai-finops --strict`
- [x] 5.3 Conferência real: algumas mensagens com um modelo da OpenRouter e um da Anthropic, conferir o custo de uma resposta à mão pelo preço e pelos tokens, o cabeçalho da thread e a página Costs; depois, o usuário confere na tela
