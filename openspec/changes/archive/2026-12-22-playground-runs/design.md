# Design

## Context

- O `POST /chat` (`ChatService`) roda o `AgentRunner` direto, sob o lock da thread, com `RunContext(runId = null, ...)`. Por isso as mensagens gravadas (`StoredMessage.runId`) e os eventos de auditoria (`TOOL_CALL`, `LLM_CALL`, com `withScope(thread, runId, assistant)`) ficam sem run.
- Uma run do `/v1` (`Run`, `RunStore` em memória ou Postgres, JSON em `runs.body`) é criada pelo `RunService` e executada pelo `RunWorker`. O worker já sabe levar cada `RunOutcome` a um estado (`apply`).
- `RunSteps.of(run, messages)` monta os passos a partir das mensagens com o id da run, dos eventos de auditoria da run e das execuções de fluxo. O `RunLog` do front lê `GET /v1/threads/{t}/runs/{r}/steps`. Basta a execução do chat levar um id de run para os passos funcionarem.
- `RunGuard` bloqueia `/chat`, `/tools/result`, mensagens e runs do `/v1` quando a thread tem uma run ativa (`RunStore.active`). Uma run do playground em `requires_action` bloquearia o próprio playground.
- O chat pausa numa tool do cliente com as tool calls pendentes na thread. `/tools/result` grava uma por vez e continua quando não falta nenhuma. Uma mensagem nova fecha as pendentes com `NOT_EXECUTED`. O chat nunca expirou tool calls.

## Goals / Non-Goals

**Goals:**
- Toda execução do playground tem uma run com estado, uso e passos, sem mudar as respostas do `/chat`.
- Uma lista das runs do playground com o input e o resumo das tools, e a tela em Channels para ler.

**Non-Goals:**
- Trocar o playground para o `/v1`, ou dar streaming ao `/v1`.
- Enviar o resultado de uma tool do cliente pela tela de Channels.
- Mostrar o log da run dentro do próprio chat do playground (fica para depois; a run já existe para isso).
- Uma tabela ou retenção própria: as runs do playground vivem e somem com a thread, como as do `/v1`.

## Decisions

### D1. A run do playground é uma `Run` com `metadata.source = playground`
Mesma entidade, mesmo store, mesma rota de passos. A origem vai no `metadata`, que já existe, é livre e aparece no `/v1`. Junto vai `user_message_id`, o id da mensagem do usuário que começou a run, para a lista achar o input sem regra de posição. Tudo vai no `metadata` e não em campos novos porque o objeto `thread.run` segue o formato da OpenAI.
- *Alternativa:* um registro só do playground (outro store). Duplicaria estados, uso e passos, e o `RunLog` precisaria de outra rota.

### D2. O `ChatService` cria e fecha a run, sem `RunWorker`
Dentro do lock da thread, depois das validações e antes de gravar a mensagem do usuário, o chat:
1. cria a run `in_progress` (`started_at`, modelo, instructions e tools resolvidos do assistant ou da configuração global, sem `expires_at`);
2. passa o id ao `RunContext`;
3. ao fim, aplica o `RunOutcome` com a mesma regra do worker.

A regra sai de `RunWorker.apply` para um método compartilhado (`RunOutcomes.next(run, outcome, ...)`). A diferença é o `requires_action` do playground, que fica sem `expires_at`. Uma exceção inesperada leva a run a `failed` (`server_error`) antes de subir, como no worker. No streaming, o `CancelledOutcome` (cliente desconectou) vira `cancelled`. Hoje o chat lança `IllegalStateException` nesse caso, que só acontece sem streaming.

### D3. `/tools/result` continua a mesma run
A run do playground ativa da thread, em `requires_action`, é localizada por `RunStore.active` filtrado por origem. Cada resultado atualiza `required_action` com as que faltam. Com a última, a run volta a `in_progress` e o chat executa com o mesmo id; o uso soma (`usage.plus`). Sem run do playground ativa (thread pausada antes desta mudança), `/tools/result` funciona como hoje, sem run.

### D4. O guard ignora runs do playground; quem chega depois as encerra
`RunGuard` passa a olhar `RunStore.active(thread)` só entre runs sem `source = playground`. Antes de gravar algo na thread, `/chat` (mensagem nova), `POST /v1/threads/{t}/messages` e a criação de run do `/v1` chamam `PlaygroundRuns.closePaused(thread)`. Esse método leva a run do playground em `requires_action` a `cancelled`, fecha as tool calls pendentes com `NOT_EXECUTED` e limpa `required_action`. Assim o comportamento do chat (mensagem nova fecha as pendentes) continua igual, e o `/v1` nunca é bloqueado por um teste no playground.
- *Alternativa:* deixar a run do playground bloquear. Quebraria o fluxo atual do playground, em que uma mensagem nova abandona a tool pendente.

### D5. Sem expiração
O `RunService.expire` só olha runs com `expires_at`. Sem `expires_at`, a run do playground pausada fica `requires_action` até a próxima mensagem. É o que o chat já faz com as tool calls pendentes.

### D6. A lista: `GET /playground/messages`
O controller fica fora do `/v1` (`ai.agent.api.PlaygroundController`), com a API key, como `/channels/{id}/messages`. `RunStore` ganha `bySource(String source, String assistantId, String beforeRunId, int limit)`:
- o default filtra `all()`;
- o Postgres usa `body::jsonb -> 'metadata' ->> 'source'` (a coluna é `json`) e `assistant_id`, ordenando por `seq DESC`, com `before` resolvido para o `seq` da run.

Para cada run da página, o item é montado das mensagens da thread (uma leitura por thread da página) e de `RunSteps.of`:
- `input`: a mensagem `user_message_id`, com as contagens de imagens e arquivos;
- `answer`: a última mensagem de texto do assistant com o id da run;
- `tools`: das tool calls dos passos.

Falha conta como:
- uma tool de fluxo cuja execução terminou `error`;
- uma tool de sistema ou interna cujo evento de auditoria tem `outcome` de erro;
- um resultado `NOT_EXECUTED`.

### D7. Tela: item Playground em `ChannelsView`
Um item fixo acima da lista de canais, separado por uma linha, com o ícone de chat e o acento violeta (`violet-400/500`), selecionável como um canal (`selectedId = 'playground'`). O painel da direita mostra `PlaygroundMessages`:
- **Cabeçalho:** o filtro de assistant (select com os assistants da lista do app) e o total carregado.
- **Linhas:** no formato do `ChannelMessages`. À esquerda, a caixa do input com borda e fundo violeta translúcido. À direita, o assistant, a hora, o `StatusBadge` da run, o modelo e as tools como chips: verdes quando ok, vermelhos quando falharam, com "no tools" quando não há. Embaixo, o começo da resposta ou o erro em vermelho.
- **Expandir:** clicar expande o `RunLog` com `threadId`, `runId` e `runStatus`. Uma run `requires_action` mostra "Waiting for the tool result in the playground".
- **Atualização:** `useVisiblePolling`, como as mensagens do canal; **Load more** com `before`.

Violeta porque o verde é do canal e do Publish, e o âmbar é de alteração não salva. O violeta já marca a saída do fluxo, mas lá é ícone, aqui é fundo de caixa: não se confundem.

## Risks / Trade-offs

- [`GET /v1/threads/{t}/runs` de uma thread do playground passa a ter runs, e um cliente do `/v1` pode estranhar.] → Elas são marcadas por `metadata.source`; o comportamento do `/v1` não muda, já que elas não bloqueiam nada. Fica documentado.
- [Mais escrita por mensagem do chat: duas a quatro gravações da run.] → É o que uma run do `/v1` já faz; o Postgres grava um JSON por transição.
- [A lista monta passos por run, com consultas à auditoria e às execuções.] → Página de no máximo 100 itens; se pesar, o resumo das tools passa a ser gravado na run ao terminar.
- [Threads pausadas antes desta mudança não têm run.] → `/tools/result` continua funcionando sem run (D3).
- [A lista mostra inputs e resultados de tools a quem acessa o painel.] → É o mesmo acesso que já vê as conversas dos canais e o histórico do playground.
