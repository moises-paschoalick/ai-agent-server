# Tasks

## 1. Gravar as chamadas

- [x] 1.1 `ApiCallScope` (D2) e as chamadas a ele em `RunService.create`, `PlaygroundRuns.start`, na criação de thread do `/v1` e do `/threads`, e no `ChatService` para a thread do `/chat` e do `/tools/result`. Verificar com teste unitário: fora de um pedido não faz nada
- [x] 1.2 Interceptor das rotas de conversa (D1, D3, D5), registrado no `WebMvcConfigurer`, gravando `api_call` sem o corpo. Verificar com testes de API: mensagem e run do `/v1` geram os dois eventos com a run certa; `POST /chat` grava a thread e a run; um 400 grava o status sem run; `submit_tool_outputs` não grava o texto do resultado; pedido com `X-Agent-Client: playground` não grava; `GET /threads` não grava
- [x] 1.3 `ApiCallRecorder` com o agrupamento das leituras (D4), a gravação a cada 2 s dos grupos parados há 10 s e a do desligamento. Verificar com testes com relógio controlado: 14 `GET` da run viram um evento com `count` 14 e `run_status`; o `submit_tool_outputs` depois grava o grupo antes do seu evento; um grupo parado é gravado pela limpeza; outra chave na mesma thread não fecha o grupo

## 2. Rota das chamadas de uma run

- [x] 2.1 `GET /api-runs/{run_id}/calls` (D6). Verificar com teste de API: criação da thread, duas mensagens, run, consultas e resultado voltam nessa ordem; mensagens de uma run anterior ficam fora; a leitura das mensagens depois da run entra no fim dela e não na seguinte; run do playground responde 404; 401 sem chave
- [x] 2.2 Auditoria e coleção: o tipo `api_call` na documentação de `GET /audit/events` e a rota nova em `docs/collection/generate.py` (regenerar). Verificar que o OpenAPI gerado traz a rota e o lint não ganha erros novos

## 3. Tela

- [x] 3.1 `X-Agent-Client: playground` nos dois `location` do nginx que injetam a chave. Verificar com o compose: o log aberto na tela não gera `api_call`
- [x] 3.2 `apiService.listApiRunCalls(runId)`, o tipo do item e a função pura que monta a linha (rota curta, "×14 · 7 s · last status ..."). Verificar com Vitest da URL e das linhas
- [x] 3.3 Seção **Calls** (`ApiCalls`) na run aberta em **API**, com a atualização de D7. Verificar com `npm run typecheck`, `npm run build` e no navegador, com o `examples/python/orders.py`
- [x] 3.4 Guias de canais (en e pt-BR) com a seção **Calls**, o agrupamento e o cabeçalho; configuração com o tipo `api_call` e o efeito em `AGENT_STORE=memory`. Verificar os links

## 4. Verificação

- [x] 4.1 Suíte do backend, `npm test`, `npm run typecheck`, `npm run build` e `openspec validate api-run-calls --strict` sem erros
- [x] 4.2 Compose com Postgres: uma run do SDK mostra a sequência inteira; a tela não aparece nas chamadas; os grupos sobrevivem a um `docker compose restart backend` (gravados no desligamento)

## Workflow follow-up

- `CHANGELOG.md`, em `[Unreleased]`: Added (chamadas do programa na run da API).
- Arquivar a change depois do merge e da conferência no navegador.
