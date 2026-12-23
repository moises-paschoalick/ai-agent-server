# Proposal

## Why

A tela Channels mostra o que chega pelos canais (Telegram) e pelo playground, mas não o que chega pela API, e é por ela que os sistemas da empresa vão falar com o Agent Server. Hoje:

- uma run criada pelo `/v1` (`POST /v1/threads/{id}/runs`, `POST /v1/threads/runs`) não aparece em tela nenhuma;
- um `POST /chat` de um programa cliente é gravado como run do playground (`metadata.source` `playground`, qualquer que seja a chave) e aparece misturado na lista do Playground, como se alguém tivesse digitado na tela.

Sem isso, depurar uma integração é ler o log do servidor ou chamar a API à mão.

## What Changes

- **Origem de cada run:** toda run passa a registrar de onde veio (`playground`, `api` ou `channel`) e o hash da chave que a criou (os 12 primeiros caracteres do SHA-256, o mesmo da auditoria; nunca a chave). Um `POST /chat` com a chave do playground (o que a própria tela faz) é `playground`; com uma chave de `AGENT_API_KEYS`, é `api`. Toda run do `/v1` é `api`, qualquer que seja a chave: um script com o SDK da OpenAI usando a chave do playground também aparece na lista da API. A de um canal é `channel`.
- **Lista do Playground corrigida:** `GET /playground/messages` passa a listar só as runs de origem `playground`. As chamadas de programas ao `/chat` saem dessa lista e vão para a da API.
- **Nova lista da API:** `GET /api-runs`, com a chave, lista as runs de origem `api`, mais recentes primeiro, com os mesmos campos e a mesma paginação da lista do Playground, mais `entry` (`chat` ou `v1`), `caller` (o hash da chave) e `playground_key` (se a chave é a do playground). Filtros por assistant e por `caller`.
- **Item API em Channels:** um item fixo **API**, abaixo do **Playground**, com a mesma linha (input, assistant, hora, status, tools, resposta), o mesmo log da run ao clicar e o **Stop** da run em andamento. Cada linha mostra se veio do `/chat` ou do `/v1` e o final do hash da chave, para distinguir um sistema de outro, com filtro por chave.
- **Correção:** hoje uma run é tratada como do playground pelo `metadata.source`, que o cliente do `/v1` pode enviar: uma run do `/v1` com `metadata` `{"source":"playground"}` escapa da regra de uma run ativa por thread. Essas regras passam a olhar a entrada registrada pelo servidor (`/chat` ou `/v1`).
- **Runs antigas:** as runs gravadas antes desta mudança não têm origem nem chave. As do playground (`metadata.source` `playground`) continuam na lista do Playground, inclusive as que vieram de um programa, porque não há como separá-las; as do `/v1` antigas não aparecem na lista da API.

**Fora do escopo:** dar nome às chaves (`AGENT_API_KEYS` é uma lista sem nomes; um nome por chave é um passo seguinte); listar chamadas que não criam run (cadastro de assistants, tools, threads), que já estão na auditoria; mudar o objeto da run do `/v1` (a origem e a chave não aparecem em `GET /v1/threads/{id}/runs`).

## Capabilities

### New Capabilities

- `api-runs`: a origem e a chave de cada run e a lista das runs que chegaram pela API.

### Modified Capabilities

- `sync-api`: a lista do playground passa a ter só as runs de origem `playground`, e as regras próprias das runs do `/chat` deixam de valer para uma run do `/v1` que traga `metadata.source` `playground`.
- `web-frontend`: o item **API** na tela Channels.

## Impact

- **Backend:** `Run` ganha `origin`, `entry`, `caller` e `userMessageId` (o JSON da run aceita campos novos sem migração; ausentes nas runs antigas). `PlaygroundRuns` (origem pela chave, e `isPlayground` pela entrada) e `RunGuard`, `RunService.prepare` (`/v1`, com a última mensagem do usuário da thread), `ChannelProcessor` (canal), `ApiKeys` (saber se um hash é o da chave do playground), `RunStore.bySource` nos dois modos (filtro por origem, com o legado do `metadata.source`), `PlaygroundController` (item reaproveitado) e um controller novo para `GET /api-runs`.
- **Frontend:** `services/api.ts` (`listApiRuns`), `ChannelsView` (item **API**), a lista do Playground generalizada para as duas origens.
- **Docs:** guia de canais e de execução (en e pt-BR) com a tela da API e como achar o hash de uma chave; coleção da API (`generate.py`).
- **Testes:** origem pela chave no `/chat` e no `/v1`, canal, legado; `GET /api-runs` com filtros e paginação nos dois modos de armazenamento; Vitest da lista.
