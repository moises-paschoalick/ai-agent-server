# Design

## Context

- `GET /api-runs/{run_id}/calls` (`ApiRunsController`) já escolhe os `api_call` de uma run: os da run, os sem run antes dela desde a run anterior e as leituras logo depois. Os limites vêm da ordem das chamadas.
- A auditoria grava, por run:
  - `llm_call`, no **fim** da chamada, com `latency_ms` e `ttft_ms`. O modelo sempre roda em streaming, mas o `AgentRunner` só marcava o primeiro pedaço com um ouvinte (o `/chat` com SSE); nas runs do `/v1` o TTFT saía igual à latência (ver D7). Sem nenhum pedaço de texto (resposta que só pede tools), o TTFT é igual à latência.
  - `tool_call`, com `outcome` igual ao tipo (`system`, `internal`, `flow`, `client`, `unknown`). Nas tools do servidor o evento é gravado no fim, com `latency_ms`. Na do cliente, no momento do pedido, sem duração.
- `api_call` é gravado com `at` no **início** do pedido. Num grupo de consultas, `at` é a primeira e `detail.last_at` a última.
- Na tela, `ApiCalls` (`RunMessages.tsx`) lê `/calls` a cada 3 s enquanto a run está ativa e mais uma vez 12 s depois do fim. As linhas vêm de `callLine` (`services/playground.ts`).

## Goals / Non-Goals

**Goals:**
- Um eixo único para o programa e o servidor, calculado no backend, que conhece os tipos de evento.
- A tela só desenha: posição e largura vêm do início e da duração de cada item.

**Non-Goals:**
- Gravar dados novos ou mudar o `RunLog` (os passos da run continuam em `/steps`).
- Precisão abaixo do milissegundo, ou relógios diferentes entre servidor e programa: tudo é a hora do servidor.

## Decisions

**D1. Rota nova `GET /api-runs/{run_id}/timeline`, e `/calls` igual.** Reaproveita a janela e o 404 de `/calls`. Uma rota a mais evita mudar um contrato já documentado e publicado na #79. Alternativa: pôr os itens do servidor em `/calls`, com um campo `side`. Ela mistura dois formatos numa lista e quebra quem lê `/calls`.

**D2. Formato.**
```json
{ "object": "api_run.timeline", "run_id": "run_…", "start": "…Z", "end": "…Z",
  "calls":  [ ApiCall ],
  "server": [ { "kind": "model", "start": "…Z", "latency_ms": 2500, "ttft_ms": 800,
                "model": "openai:gpt-5.4-mini", "prompt_tokens": 653, "completion_tokens": 22, "outcome": "tool_call" },
              { "kind": "tool", "name": "get_order_status", "tool_kind": "client",
                "start": "…Z", "latency_ms": 3000, "waiting": false } ] }
```
- `start` e `end` da resposta são o menor início e o maior fim de todos os itens.
- O fim de uma chamada é `at + latency_ms`. O de um grupo é `last_at` mais a latência.
- Os itens vêm em ordem de início.

**D3. Inícios.**
- O de um `llm_call` é `at − latency_ms`, e o de uma tool do servidor também.
- O de uma tool do cliente (ou `unknown`) é o `at` do evento.
- Os eventos vêm de `AuditQuery(thread, run, type, MAX_LIMIT)`, um por tipo.

**D4. Espera da tool do cliente.**
- A duração vai do pedido da tool até o primeiro `api_call` da run com rota `…/submit_tool_outputs` ou `/tools/result` iniciado depois dele.
- Com várias tools do cliente na mesma rodada (paralelas), todas terminam no mesmo envio.
- Sem envio: `waiting: true` e `latency_ms` nulo. A tela desenha a barra até o fim do eixo (ou até agora, com a run ativa).

**D5. Desenho.** O componente `ApiCalls` vira uma cascata em CSS, sem biblioteca de gráficos.
- **Grade de linhas:**
  - colunas fixas à esquerda: hora, método, rota curta (com corte e o nome inteiro no `title`), status, duração;
  - à direita, a pista, com a barra em `left = (start − t0) / span` e `width = max(duração / span, 2 px)`.
- **Grupo:** a barra vai do primeiro ao último `GET`, com o rótulo "×7".
- **Ordem:** uma sequência só, por hora de início, com o programa e o servidor intercalados (ordenação estável: empates ficam na ordem em que vieram). Na coluna do método, as linhas do servidor dizem `LLM` (violeta) ou `TOOL` (âmbar). Assim a causa e o efeito ficam lado a lado: a run criada, o modelo começando, as consultas, a tool pedida, o envio. Alternativa descartada: o programa em cima e o servidor embaixo, que obriga a cruzar o olho entre as duas listas para ver o que veio antes.
- **Cores:**
  - modelo: duas partes, até o primeiro token mais clara e resposta mais forte;
  - tool do servidor: cheia;
  - tool do cliente: tracejada, com o rótulo "waiting for the program";
  - status a partir de 400: vermelho.
- **Mouse:** passar sobre uma barra mostra um `title` com os números.
- **Cálculo:** uma função pura `waterfall(timeline, now)` calcula linhas, posições e larguras. Ela é testada no Vitest.

**D6. Atualização.** A mesma de hoje (3 s ativa, mais uma leitura 12 s depois do fim), agora na rota nova. Com a run ativa, o fim do eixo é a hora atual, para a barra da espera crescer.

**D7. TTFT medido sem ouvinte.** O `AgentRunner` marca o primeiro pedaço em toda chamada, e repassa ao ouvinte só quando há um. Muda o `ttft_ms` gravado de agora em diante (também em `/audit/events`). O `metadata.ttft_ms` da resposta do `/chat`, medido pelo `ChatService`, continua o mesmo. Na tela, `ttft_ms` igual à duração (resposta que só pede tools, ou eventos antigos) não divide a barra, e o tooltip diz "no text streamed".

## Risks / Trade-offs

- **[Duração de um grupo]** Só existem a primeira e a última consulta, não cada uma. → A faixa mostra o intervalo e o "×N"; não desenha pontos inventados.
- **[Eventos que somem]** No modo memória, a auditoria guarda 1 000 eventos, e uma run antiga pode ter perdido parte deles. → A cascata mostra o que houver. Sem `llm_call`, o lado do servidor fica vazio, com a frase "no server events kept".
- **[Relógio]** `api_call` marca o início e `llm_call` o fim, ambos com o relógio do servidor. Erros de alguns ms são irrelevantes na escala de segundos.
- **[Runs longas]** Uma run de minutos com chamadas de 10 ms gera barras finas. → A largura mínima de 2 px e os números no `title` resolvem para depurar; zoom fica para depois.
