# Design

## Context

- **Quem chamou:** o `ApiKeyAuthFilter` aceita a chave e põe o hash dela (`AuditContext.hash`: 12 hex do SHA-256) no `AuditContext` da thread do pedido; a auditoria já o grava como `api_key_hash`. `ApiKeys.isPlayground(key)` sabe se uma chave é a do playground, mas o filtro só guarda o hash.
- **Runs do `/chat`:** `ChatService.chatLocked` chama `PlaygroundRuns.start`, que grava a run com `metadata` `{"source":"playground","user_message_id":...}` para qualquer chave. `PlaygroundRuns.isPlayground(run)` lê esse `metadata.source`, e é ele que dispensa a run das regras do /v1 (`RunGuard`), faz o `RunService.cancel` usar `PlaygroundRuns.stop` e a coloca na lista.
- **Runs do `/v1`:** `RunsController` → `RunService.create` → `prepare`, que copia o `metadata` do pedido para a run. Um cliente pode mandar `{"source":"playground"}` e a run passa por run do playground.
- **Runs de canal:** `ChannelProcessor.createRun` chama o mesmo `RunService.create`, numa thread sem pedido HTTP (sem chave no `AuditContext`), com `metadata` próprio (`RUN_MESSAGE`, `RUN_ATTEMPT`).
- **Armazenamento:** `Run` é um record gravado como JSON (coluna `body` no Postgres, memória/arquivo no outro modo); campos novos ficam ausentes nas runs antigas e voltam `null`, sem migração. `RunStore.bySource(source, assistantId, withoutAssistant, before, limit)` filtra por `metadata.source`; no Postgres, por `body::jsonb -> 'metadata' ->> 'source'`, sem índice.
- **Lista do playground:** `PlaygroundController` monta cada item (input pelo `user_message_id`, tools pelos passos, resposta) e pagina por `before`.
- **Tela:** `ChannelsView` tem o item fixo **Playground** e mostra `PlaygroundMessages` (lista com filtro por assistant, `RunLog` ao clicar, **Stop**, atualização a cada 3 s com a aba visível).

## Goals / Non-Goals

**Goals:**
- A origem e a chave decididas pelo servidor no momento da criação, nunca a partir do que o cliente manda.
- Reaproveitar o item, a paginação e a tela da lista do playground para a da API.

**Non-Goals:**
- Reclassificar runs antigas.
- Expor origem e chave no objeto da run do `/v1`.

## Decisions

**D1. Campos novos no `Run`: `origin`, `entry`, `caller`, `userMessageId`.** `origin` é `playground`, `api` ou `channel`; `entry` é `chat` ou `v1` (de onde a run foi criada; o canal usa `v1`, porque passa pelo `RunService`); `caller` é o hash da chave; `userMessageId` é a mensagem do usuário que a run responde. Ficam fora do `metadata`, que é do cliente no `/v1` e é devolvido pela API.
- *Alternativa:* chaves novas no `metadata` (`origin`, `caller`). Herdariam o problema de hoje: o cliente do `/v1` pode escrever nelas, e elas apareceriam no `metadata` devolvido.
- As runs do `/chat` continuam gravando `metadata` `{"source":"playground","user_message_id":...}`, como a spec `sync-api` diz, para não mudar o que o `/v1` devolve dessas runs.

**D2. Origem decidida em quem cria a run.**
- `PlaygroundRuns.start`: `entry` `chat`; `origin` `playground` se o hash do `AuditContext` é o da chave do playground, senão `api`.
- `RunService.create(threadId, request)` (o `/v1`): `entry` `v1`, `origin` sempre `api`. O playground não cria runs do `/v1`; quem usa a chave do playground no `/v1` é um script (por exemplo, o SDK da OpenAI com a chave que a tela mostra em **Configuration → API key**). Com a regra da chave, essa run seria `playground` e ficaria fora das duas listas, que separam o playground pelas runs do `/chat`.
- `RunService.create(threadId, request, RunOrigin.CHANNEL)`, uma sobrecarga usada só pelo `ChannelProcessor`: `origin` `channel`, `caller` `null`.
- `ApiKeys` ganha `isPlaygroundCaller(hash)`, que compara com o hash da chave do playground calculado uma vez. Sem `AuditContext` (um teste, uma tarefa interna), `origin` `api` e `caller` `null`.

**D3. `isPlayground` passa a olhar a entrada.** `PlaygroundRuns.isPlayground(run)` = `entry` é `chat`; para runs antigas (`entry` nulo), o `metadata.source` de hoje. Com isso, uma run nova do `/v1` com `metadata.source` `playground` volta a obedecer o `RunGuard` e o `cancel` do /v1 (spec **Run do /chat reconhecida pela entrada**).

**D4. `RunStore.byOrigin` no lugar de `bySource`.** `byOrigin(OriginQuery)`, com origem, assistant (ou nenhum), `caller`, `before` e `limit`:
- lista do playground: `origin` `playground` (só existe em runs do `/chat`, porque o `/v1` é sempre `api`), mais o legado (`origin` nulo e `metadata.source` `playground`);
- lista da API: `origin` `api` (as duas entradas), filtro opcional por `caller`.

No Postgres, as condições vão em `body::jsonb ->> 'origin'` e `->> 'caller'`, como a de hoje, sem índice novo. Em memória, a mesma regra em `RunStore.newestFirst`. Um teste de contrato roda nos dois modos.

**D5. Entrada do usuário numa run do `/v1`.** `RunService.create` grava em `userMessageId` a última mensagem do usuário da thread depois de juntar as `additional_messages`, dentro do lock em que a run é salva; sem nenhuma, `null`. A lista lê `userMessageId` e, nas runs antigas do `/chat`, o `metadata.user_message_id`. `input.earlier_messages` é calculado na leitura: as mensagens do usuário antes dessa, voltando até a última mensagem do assistant (a resposta anterior) ou o começo da thread. No `/chat` é sempre 0, porque cada mensagem tem a sua run.

**D6. Um montador de itens para as duas listas.** O código de `PlaygroundController.item` vai para uma classe (`RunItems`) usada pelo `PlaygroundController` e pelo novo `ApiRunsController` (`GET /api-runs`). O item da API é o do playground com `entry`, `caller` e `playground_key` (`ApiKeys.isPlaygroundCaller(caller)`, calculado na leitura). A validação de `limit` e `before` é a mesma; um `before` que não é run da API responde 400.

**D7. Tela: a lista do playground com dois modos.** `PlaygroundMessages` vira `RunMessages` com `kind` `playground` ou `api`: a busca (`listPlaygroundMessages` ou `listApiRuns`), a cor (violeta no Playground, azul-céu na API), a etiqueta da entrada (`/chat`, `/v1`), `playground key` no lugar do hash quando `playground_key`, e o filtro por chave só na API. O filtro por chave oferece os hashes que aparecem nas runs carregadas, mostrados pelos últimos 6 caracteres; a escolha vai para o servidor como `caller`. O `ChannelsView` ganha o item fixo **API** abaixo do **Playground**, com a mesma troca de seleção.

## Risks / Trade-offs

- [Runs antigas de programas continuam na lista do playground] → Não há como separá-las sem a chave; a proposta diz isso, e somem da vista conforme novas runs entram no topo.
- [O filtro por chave só mostra as chaves das runs carregadas] → Com **Load more** aparecem as demais; uma rota de chaves conhecidas fica para quando as chaves tiverem nome.
- [Identificar uma chave pelo hash] → O guia mostra como calcular o hash de uma chave (`printf %s '<chave>' | sha256sum | cut -c1-12`), sem que a tela precise conhecer as chaves.
- [Consulta sem índice no Postgres] → A de hoje já é assim e pagina com `LIMIT`; um índice por origem fica para quando a tabela de runs crescer.
- [A regra do `RunGuard` muda para runs do `/v1` com `metadata.source` `playground`] → É a correção de um desvio; nenhum cliente legítimo depende dele.

## Migration Plan

Sem migração de dados: os campos novos só aparecem nas runs criadas depois do deploy, e as antigas seguem a regra de legado (D3, D4). Para voltar atrás, reverter o commit: as runs novas ficam com campos a mais no JSON, que a versão anterior ignora.
