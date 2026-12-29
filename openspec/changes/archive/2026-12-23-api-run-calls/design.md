# Design

## Context

- **Quem chama:** o `ApiKeyAuthFilter` põe o hash da chave no `AuditContext`; uma chave inválida responde 401 antes do controller.
- **Rotas de conversa:** `/v1/threads/**` (`ThreadsController`, `MessagesController`, `RunsController`, variáveis `threadId`, `runId`, `messageId`), `/threads/**` (`ThreadController`, variável `conversationId`), `POST /chat` e `POST /tools/result` (a thread vem no corpo, `conversation_id`). `POST /v1/threads`, `POST /v1/threads/runs` e `POST /threads` criam a thread no pedido; `POST .../runs`, `POST /chat` criam a run, e `/tools/result` continua uma run do `/chat`.
- **Auditoria:** `AuditLog.record` só acrescenta (não há atualização); `AuditEvent` tem `threadId`, `runId`, `apiKeyHash`, `latencyMs`, `outcome` e um `detail` livre, gravado como JSON no Postgres, sem mudança de tabela para um tipo novo. `GET /audit/events` filtra por thread, run, tipo e `since`, até 500. Uma falha ao gravar não derruba o pedido.
- **Tela:** o nginx do frontend repassa `/api/*` ao backend com `Authorization: Bearer ${AGENT_API_KEY}`. O log da run (`RunLog`) lê `/v1/threads/{t}/runs/{r}/steps` a cada poucos segundos; o **Stop** chama o `cancel`.
- **Lista da API:** `GET /api-runs` (change `api-runs-in-channels`), com o item montado por `RunItems`; cada run sabe origem, entrada e `caller`.

## Goals / Non-Goals

**Goals:**
- Gravar as chamadas sem tocar em cada controller, sem o corpo e sem deixar o pedido mais lento.
- Poucas linhas por run, mesmo com um cliente que consulta várias vezes por segundo.

**Non-Goals:**
- Histórico de chamadas anteriores a esta mudança.
- Chamadas que não são de conversa e chamadas recusadas na autenticação.

## Decisions

**D1. Um `HandlerInterceptor` nas rotas de conversa.** Registrado para `/v1/threads/**`, `/threads/**`, `/chat` e `/tools/result`, grava no `afterCompletion` (também depois de um streaming terminar): método, o padrão casado (`HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE`, com `{threadId}`/`{conversationId}` escritos como `{thread_id}`, `{runId}` como `{run_id}`, `{messageId}` como `{message_id}`), status, duração e as variáveis da rota.
- *Alternativa:* gravar em cada controller. Mais código repetido, e uma rota nova ficaria de fora sem ninguém notar.
- *Alternativa:* um filtro de servlet lendo o corpo. Precisaria guardar o corpo para tirar ids dele, o que vai contra não guardar o corpo.

**D2. Thread e run que só o serviço conhece.** Um `ApiCallScope` guarda, num atributo do pedido atual (`RequestContextHolder`; nada fora de um pedido HTTP), a thread e a run criadas ou usadas: `RunService.create` e `PlaygroundRuns.start` informam a run; `ThreadsController`/`ThreadController` e o `ChatService` (a thread do corpo do `/chat` e do `/tools/result`) informam a thread. O interceptor usa a variável da rota e, sem ela, o escopo. Um pedido sem thread nenhuma (por exemplo `GET /threads`, a lista) não é gravado.

**D3. Chamadas da tela.** O nginx acrescenta `X-Agent-Client: playground` aos pedidos que repassa (os dois `location` que injetam a chave). O interceptor ignora pedidos com esse cabeçalho. Um programa pode mandá-lo para não aparecer; o custo é só sumir da própria tela, e a auditoria das chamadas ao modelo continua.

**D4. Agrupamento em memória.** `ApiCallRecorder` mantém os grupos abertos num `ConcurrentHashMap` com a chave (caller, thread, run, rota). Um `GET` entra no grupo da sua chave (cria um se não houver) e atualiza `count`, `last_at`, `latency_ms` (a última) e `run_status` (lido do `RunStore` quando a rota tem run). Qualquer outro pedido da mesma chave na thread primeiro grava os grupos abertos dela, depois grava o seu evento. Um `@Scheduled` a cada 2 s grava os grupos sem pedido há 10 s; um `@PreDestroy` grava todos. O evento de um grupo tem `at` = primeira hora, então a ordem por `at` continua certa.
- *Alternativa:* gravar cada consulta e agrupar na leitura. Dezenas de linhas por run no banco, que é o que se quis evitar.
- *Alternativa:* atualizar o evento do grupo a cada consulta. A auditoria não tem atualização, e um registro de auditoria que muda depois de gravado é pior.
- Custo: um grupo aparece até ~12 s depois da última consulta, ou na hora quando o programa faz a próxima chamada; um servidor derrubado sem desligar perde os grupos abertos.

**D5. O evento.** Tipo `api_call`, `threadId`, `runId`, `apiKeyHash`, `latencyMs`, `outcome` com o status HTTP, e `detail` com `method`, `route`, `status` e, nos grupos, `count`, `last_at`, `run_status`.

**D6. `GET /api-runs/{run_id}/calls`.** No `ApiRunsController`: a run precisa ter origem `api`, senão 404. Lê `AuditQuery(thread_id, type api_call, limit 500)` e fica com os de `run_id` igual, os sem run entre a última chamada da run anterior da thread (ou o começo) e a primeira desta, menos as leituras que abrem esse trecho, e as leituras sem run logo depois da run, até a próxima chamada que não é leitura ou a próxima run, mais antigo primeiro. Os limites são posições na lista ordenada, não horários: chamadas no mesmo milissegundo não se perdem. As runs da thread seguem `created_at` (em segundos) e, no empate, a ordem da primeira chamada. Assim a leitura da resposta (`GET …/messages`) fecha a sequência da run, e a próxima pergunta abre a da seguinte.

**D7. Tela.** Na run aberta em **API**, uma seção **Calls** (componente `ApiCalls`) acima do `RunLog`, lendo a rota nova a cada 3 s enquanto a run não terminou, e uma vez quando terminou (mais uma leitura 12 s depois, para o último grupo). Uma linha por chamada: hora, método, rota curta, status (vermelho de 400 em diante) e duração; num grupo, "×14 · 7 s · last status requires_action".

## Risks / Trade-offs

- [Grupos só em memória] → Perdidos num desligamento abrupto; o resto da sequência fica certo, e a run e a auditoria do modelo não dependem disso.
- [`AGENT_STORE=memory` guarda 1.000 eventos] → As chamadas disputam espaço com os outros tipos; com o agrupamento são poucas por run. Documentar.
- [Cabeçalho que esconde chamadas] → Só tira a chamada da tela de quem o manda; documentado.
- [Interceptor em todo pedido de conversa] → Grava depois da resposta, sem leitura de corpo; o custo é um evento na auditoria, que já tem esse caminho e não derruba o pedido se falhar.

## Migration Plan

Sem migração: tipo novo de evento no mesmo armazenamento. O frontend e o backend precisam subir juntos para a tela não aparecer como programa; com o frontend antigo, as leituras do log seriam gravadas como chamadas da chave do playground, sem outro efeito. Para voltar atrás, reverter o commit; os eventos `api_call` ficam até a retenção.
