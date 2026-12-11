# Proposal

## Why

O projeto mostra os tokens de cada resposta e já sabe o preço por token de cada modelo (`pricing` em `GET /v1/models`), mas não diz quanto se gastou: nem por mensagem, nem por thread, nem no total. Sem esse número não dá para comparar modelos pelo custo real das conversas, nem perceber quando um bot está saindo caro. É a prática chamada **FinOps for AI** (nome usado pela FinOps Foundation): medir o custo de cada chamada ao modelo e somar por onde ele foi gasto.

## What Changes

- **Custo gravado na hora da chamada:** cada evento `llm_call` da auditoria passa a guardar `cost_usd`, calculado com os tokens de entrada e saída e o preço do modelo naquele momento (o mesmo `pricing` de `GET /v1/models`). Se o preço mudar depois, o custo das chamadas antigas não muda. Modelo sem preço conhecido grava `cost_usd` nulo e conta como "sem preço", nunca como zero.
- **Custo na resposta do chat:** o `metadata` das respostas de `POST /chat` (com e sem streaming) ganha `prompt_tokens`, `completion_tokens` e `cost_usd`.
- **Nova rota `GET /usage/costs`:** totais de um período (`since`, `until`; padrão os últimos 30 dias): custo total, custo de entrada e de saída, tokens, custo médio por 1M tokens, número de chamadas e de chamadas sem preço, e as mesmas somas por modelo, por thread e por assistant. Com `thread_id`, os totais de uma thread.
- **Front:**
  - custo de cada resposta ao lado dos tokens;
  - custo e tokens da thread aberta no cabeçalho do chat;
  - página **Costs** com o total, entrada e saída, custo médio por 1M tokens, tabelas por modelo, por thread e por assistant, e o filtro Today, 7 days, 30 days.
- **PRD 11** em `docs/prds/11-ai-finops.md`.

**Fora do escopo:**
- preço diferente para tokens em cache (prompt caching da Anthropic e da OpenAI): todos os tokens de entrada pagam o preço de entrada;
- custo de transcrição, voz e geração de imagem, cobrados por minuto, caractere ou imagem;
- custo das chamadas feitas antes desta mudança (têm tokens, mas não preço gravado);
- orçamento, limite de gasto e alertas;
- moedas além do dólar.

## Capabilities

### New Capabilities
- `usage-costs`: como o custo de uma chamada ao modelo é calculado e como os custos são somados por período, modelo, thread e assistant em `GET /usage/costs`.

### Modified Capabilities
- `audit-log`: o evento `llm_call` guarda `cost_usd`.
- `sync-api`: o `metadata` das respostas do chat traz os tokens de entrada e saída e o custo.
- `web-frontend`: custo por resposta, custo da thread no cabeçalho e a página Costs.

## Impact

- **Backend:** `AgentRunner.auditCall` (preço do modelo na hora), um `CostCalculator` que busca o preço no cache da descoberta, `AuditEvent` e `PostgresAuditLog` com `cost_usd` (migração `V5`), `InMemoryAuditLog` e `PostgresAuditLog` com as somas, `ChatReply.Metadata`, novo `UsageCostsController`.
- **Front:** `types.ts`, `api.ts`, `MessageItem` (custo da resposta), cabeçalho do chat, nova página Costs e o item no menu.
- **Docs:** coleção da API, guia do playground e PRD 11.
- **Dados:** com `AGENT_STORE=memory` a auditoria guarda só os últimos 1.000 eventos, então os totais cobrem só esse trecho; com Postgres, cobrem a retenção da auditoria (`AGENT_AUDIT_RETENTION`, padrão 90 dias).
