# Tasks

## 1. Rota da linha do tempo

- [x] 1.1 `GET /api-runs/{run_id}/timeline` em `ApiRunsController` (D1, D2, D3), com a janela de `/calls`, os `llm_call` e `tool_call` da run e os inícios calculados. Verificar com teste de API: uma run com tool do servidor traz as duas chamadas ao modelo e a tool em ordem, com `ttft_ms` e início antes do fim; run do playground e inexistente respondem 404; 401 sem chave
- [x] 1.2 Espera da tool do cliente (D4). Verificar com teste de API: com `submit_tool_outputs`, a tool `client` tem duração até o envio; com a run em `requires_action`, vem `waiting: true` sem duração; duas tools do cliente na mesma rodada terminam no mesmo envio
- [x] 1.3 Coleção (`docs/collection/generate.py`): a rota, o schema `ApiRunTimeline` e o exemplo; regenerar. Verificar que o OpenAPI resolve e que o lint não ganha erros novos

- [x] 1.4 TTFT medido sem ouvinte do streaming (D7) no `AgentRunner`. Verificar com o teste do `AgentRunnerStreamTest`: uma run sem ouvinte, com pedaços espaçados, grava `ttft_ms` menor que `latency_ms`; os testes do `/chat` com e sem SSE continuam passando

## 2. Tela

- [x] 2.1 `apiService.getApiRunTimeline(runId)`, os tipos e a função pura `waterfall(timeline, now)` (D5): linhas, colunas, posição e largura, largura mínima, grupo, modelo em duas partes, tool aguardando até `now`. Verificar com Vitest da URL e das posições
- [x] 2.2 A seção **Calls** como cascata, com a atualização de D6, os `title` com os números e a frase quando não há eventos do servidor. Verificar com `npm run typecheck`, `npm run build` e no navegador, com uma run com tool do cliente
- [x] 2.3 Guias de canais (en e pt-BR): a seção **Calls** em cascata, o que cada barra mostra e a espera da tool do cliente. Verificar os links

## 3. Verificação

- [x] 3.1 Suíte do backend, `npm test`, `npm run typecheck`, `npm run build` e `openspec validate api-run-waterfall --strict` sem erros
- [x] 3.2 Compose com Postgres: uma run feita como o SDK mostra o polling, o modelo com o tempo até o primeiro token, a espera da tool do cliente e o envio no mesmo eixo, e as colunas alinhadas

## Workflow follow-up

- `CHANGELOG.md`, em `[Unreleased]`: Added (cascata em **Calls**).
- Arquivar a change depois do merge e da conferência no navegador.
