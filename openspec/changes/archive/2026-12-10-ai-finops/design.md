# Design

## Context

- O `AgentRunner` grava um evento `llm_call` por chamada ao modelo (`auditCall`), com o modelo resolvido (`provedor:nome`), a latência e os tokens de entrada, saída e total. Os eventos ficam em `InMemoryAuditLog` (últimos 1.000) ou na tabela `audit_events` do Postgres (`PostgresAuditLog`), apagados depois de `AGENT_AUDIT_RETENTION`.
- O preço por 1M tokens de cada modelo está no cache da descoberta (`ModelDiscovery`), vindo da OpenRouter. Para OpenAI, Anthropic, Gemini e xAI, vem do mesmo modelo na lista pública da OpenRouter (`OpenRouterReference`), mas esse complemento é aplicado em `models()`, não guardado no cache: `ModelDiscovery.cached(provedor, nome)` devolve o modelo sem o preço da OpenRouter.
- `RunOutcome` soma os tokens de todas as chamadas de uma execução (`TokenUsage`). O `/chat` devolve no `metadata` só `latency_ms`, `ttft_ms`, `total_tokens` e `model`.
- No front, `MessageItem` mostra a latência só no modo debug. `HistoryView` já tem um bloco "Cost" herdado, que nunca recebe valor.

## Goals / Non-Goals

**Goals:**
- Custo de cada chamada gravado uma vez, na hora, e nunca recalculado.
- Somas por período, modelo, thread e assistant feitas no armazenamento da auditoria (SQL no Postgres), sem carregar todos os eventos na memória do serviço.
- Nenhuma chamada de rede a mais no caminho da resposta: o preço vem só do que já está em cache.

**Non-Goals:**
- Preço de tokens em cache, custo de áudio e imagem, orçamento e alertas, outras moedas (ver a proposta).
- Recalcular o custo de eventos antigos.

## Decisions

1. **Preço lido do cache, sem consulta.** Um `ModelPrices` (componente novo) responde `pricing(modelId)` só com o que está em cache: `ModelDiscovery.cached(provedor, nome)` e, para os provedores diretos, o mapa em cache do `OpenRouterReference` (um método novo `cachedModels()`, que não dispara consulta). Alias é resolvido pelo `ModelRouter` antes. Se o cache estiver vazio (servidor recém-iniciado, descoberta desligada), o custo fica desconhecido.
   - *Alternativa:* chamar `ModelCatalog.entries()`, que pode esperar a descoberta (até `AGENT_LLM_DISCOVERY_TIMEOUT`) no meio de uma resposta. Rejeitada.

2. **Custo em `BigDecimal`, gravado no evento.** `cost = (prompt × input + completion × output) / 1.000.000`, com escala de 10 casas. `AuditEvent` ganha `costUsd` (`BigDecimal`, nulo quando desconhecido), por um `withCost(...)`. O Postgres ganha a coluna `cost_usd numeric(20,10)` na migração `V5__audit_cost.sql`. Tokens nulos dão custo nulo.

3. **Custo do turno no `RunOutcome`.** O `AgentRunner` soma o custo das chamadas junto dos tokens. Uma chamada de custo desconhecido torna o custo do turno desconhecido (nulo "contamina" a soma), para nunca mostrar um valor menor que o real. Os outcomes ganham `costUsd`; `ChatReply.Metadata` ganha `prompt_tokens`, `completion_tokens` e `cost_usd`. O `/v1` não muda: `usage` de run segue o formato da OpenAI.

4. **Somas na auditoria.** `AuditLog` ganha `costs(CostQuery)` → `CostReport`. No Postgres, um `SELECT ... GROUP BY` por modelo, thread e assistant sobre `type = 'llm_call'` e o período (índice já existente por data). Na memória, a mesma soma sobre os eventos guardados. `input_cost_usd` e `output_cost_usd` são gravados separados no evento (duas colunas), para que as somas de entrada e saída não dependam do preço atual.
   - *Alternativa:* gravar só o total e recalcular a divisão com o preço atual. Rejeitada: quebraria a regra de não recalcular.

5. **Rota `GET /usage/costs`.** Novo `UsageCostsController`, autenticado como as rotas do contrato síncrono. `since` padrão: 30 dias atrás, ou sem limite quando há `thread_id`. Grupos ordenados do mais caro ao mais barato; as chamadas sem preço entram em `calls` e `unpriced_calls`, e os tokens delas não entram em `cost_per_million_tokens`.

6. **Front.**
   - `MessageItem`: uma linha discreta sob cada resposta da sessão, sempre visível: `1,200 tokens · $0.0011` (ou `· no price`).
   - Cabeçalho do chat: custo e tokens da thread aberta, por `GET /usage/costs?thread_id=`, recarregado depois de cada resposta; `~` e uma dica quando há chamadas sem preço.
   - Página **Costs** no menu lateral, ao lado de Channels: cartões com os totais, filtro Today / 7 days / 30 days, três tabelas. A thread abre o chat.
   - Formato do dinheiro: abaixo de US$ 0,01, quatro algarismos significativos (`$0.0011`); acima, duas casas.
   - O bloco "Cost" do `HistoryView` passa a ler `cost_usd`.

## Risks / Trade-offs

- **Cache frio dá custo desconhecido** logo depois de subir o servidor, até a primeira listagem de modelos. → O front já lista os modelos ao abrir, o que enche o cache; o custo aparece como "no price", nunca como zero.
- **Preço da OpenRouter para modelos diretos** pode diferir do preço do contrato da conta (descontos, faixas). → O custo é uma estimativa pelo preço público; a página diz "estimated, public prices".
- **Memória guarda só 1.000 eventos**: os totais de 30 dias ficam incompletos com `AGENT_STORE=memory`. → A página avisa quando o armazenamento é em memória (campo `store` na resposta).
- **Preço do turno nulo por uma única chamada sem preço** esconde o custo das outras. → Trade-off aceito: os totais por modelo mostram o que tem preço.
