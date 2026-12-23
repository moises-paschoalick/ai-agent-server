# Tasks

## 1. Origem, entrada e chave em cada run

- [x] 1.1 `Run` com `origin`, `entry`, `caller` e `userMessageId` (design D1), ajustando os `new Run(...)` do código e dos testes. Verificar com o contrato do `RunStore` nos dois modos: uma run com os quatro campos volta igual, e um JSON antigo sem eles volta com `null`
- [x] 1.2 `ApiKeys.isPlaygroundCaller(hash)` e a origem em `PlaygroundRuns.start` e em `RunService.create`, com a sobrecarga do canal usada pelo `ChannelProcessor` (D2). Verificar com testes: `/chat` com a chave do playground → `playground`/`chat`; `/chat` com chave de cliente → `api`/`chat` com o hash; run do `/v1` com chave de cliente e `metadata` `{"source":"playground"}` → `api`/`v1`; run do `/v1` com a chave do playground → `api`/`v1`; mensagem de canal → `channel` sem `caller`; nenhuma resposta contém a chave
- [x] 1.3 `userMessageId` na run do `/v1`: a última mensagem do usuário depois das `additional_messages`, no lock da criação (D5). Verificar com testes de `POST /v1/threads/{id}/runs` depois de uma mensagem, de `POST /v1/threads/runs` com a mensagem da thread nova, e de uma thread sem mensagem do usuário (`null`)
- [x] 1.4 `PlaygroundRuns.isPlayground` pela entrada, com o `metadata.source` só para runs sem `entry` (D3). Verificar com teste: run do `/v1` com `metadata.source` `playground` em `requires_action` faz o `POST /chat` responder 400; uma run antiga do `/chat` sem `entry` continua dispensada da regra

## 2. Listas do playground e da API

- [x] 2.1 `RunStore.byOrigin` no lugar de `bySource`, no Postgres e em memória, com o legado do playground e o filtro por `caller` (D4). Verificar com o teste de contrato nos dois modos: playground com runs novas e antigas, API sem as do playground e dos canais, filtro por assistant, por `none` e por `caller`, paginação por `before`
- [x] 2.2 `RunItems` com o item extraído do `PlaygroundController`, que lê `userMessageId` e o `metadata.user_message_id` antigo (D6). Verificar que os testes atuais de `GET /playground/messages` passam sem mudança e que um `POST /chat` de cliente não aparece mais nela
- [x] 2.3 `GET /api-runs` (`ApiRunsController`) com `assistant_id`, `caller`, `limit`, `before`, `entry`, `caller` e `playground_key` nos itens. Verificar com testes de API: run do `/v1` com tool (`entry` `v1`, `input`, `tools`), `/chat` de cliente (`entry` `chat`), run do `/v1` com a chave do playground (`playground_key` true), filtro por `caller`, `limit` fora de 1..100 e `before` de uma run do playground respondendo 400, 401 sem chave
- [x] 2.4 Coleção da API (`docs/collection/generate.py`, e regenerar) com `GET /api-runs`. Verificar que o OpenAPI gerado resolve e traz a rota com os filtros

## 3. Tela

- [x] 3.1 `apiService.listApiRuns(assistantId?, caller?, before?)` e o tipo do item com `entry` e `caller`. Verificar com teste Vitest da URL com os filtros
- [x] 3.2 `PlaygroundMessages` → `RunMessages` com `kind` `playground` ou `api` (D7): busca, cor, etiqueta `/chat` ou `/v1`, final do hash e filtro por chave na API, texto de espera da tool do programa. Verificar com testes Vitest das funções puras (chaves do filtro a partir das runs, etiqueta da entrada) e `npm run typecheck`
- [x] 3.3 Item fixo **API** no `ChannelsView`, abaixo do **Playground**. Verificar com `npm run build` e no navegador: um `curl` ao `/chat` com uma chave de `AGENT_API_KEYS` e o `examples/python/orders.py` (SDK da OpenAI) aparecem em **API** e não em **Playground**; log, **Stop** e filtro por chave funcionam
- [x] 3.4 Guias de canais (`docs/guide/telegram` ou o de canais) e de execução, en e pt-BR: a tela **API**, a origem das runs e como calcular o hash de uma chave. Verificar o comando do hash com uma chave de teste contra o `caller` que a lista mostra

- [x] 3.5 `input.earlier_messages` no item (D5) e "+N messages" na linha. Verificar com teste de API (três mensagens e uma run → 2; `/chat` → 0), Vitest do texto e no navegador

## 4. Verificação

- [x] 4.1 Suíte do backend, `npm test`, `npm run typecheck`, `npm run build` e `openspec validate api-runs-in-channels --strict` sem erros
- [x] 4.2 Compose de verdade com Postgres: runs antigas do playground continuam na lista do Playground depois do deploy; novas chamadas de programa vão para **API**

## Workflow follow-up

- Registrar no `CHANGELOG.md`, em `[Unreleased]`: Added (lista e tela da API) e Fixed (runs de programas na lista do playground; `metadata.source` do `/v1`).
- Arquivar a change depois do merge e da conferência no navegador.
