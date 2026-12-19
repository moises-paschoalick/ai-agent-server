# 025 — Log da run

**Depende de:** 019 · **Change OpenSpec:** [`run-log`](../../openspec/changes/run-log/proposal.md) · **PRD:** [13](../prds/13-run-log.md) · **Status:** implementada na branch `feat/run-log`; falta conferir no navegador

## Objetivo

Ver o que uma run fez, passo a passo, sem ler a auditoria à mão nem abrir cada fluxo em Executions: as chamadas ao modelo, as tools pedidas (com argumentos e resultado) e, num fluxo, os nós por onde passou.

## Como fica

- **API:** `GET /v1/threads/{thread_id}/runs/{run_id}/steps`, no formato dos run steps da OpenAI Assistants API: um passo `tool_calls` por rodada de tools e um `message_creation` para a resposta. Cada passo traz também o modelo, os tokens e a duração; cada tool traz o tipo (`flow`, `client`, `system`, `internal`), a duração e, num fluxo, a execução. Resultados longos vêm cortados, com `output_truncated`.
- **Tela:** clicar numa mensagem da lista do canal expande a linha com o **log da run**. Abrir uma tool mostra argumentos e resultado; abrir um fluxo mostra a entrada e a saída de cada nó. O log se atualiza enquanto a run anda.

## Decisões

- Nenhuma tabela nova: os passos vêm das mensagens da thread (`run_id`), da auditoria da run e de `FlowExecutionStore.findByToolCall`.
- Mais recente primeiro por padrão, como na OpenAI.

## Requisitos

- [x] Rota dos passos com paginação (`limit`, `order`, `after`, `before`) e 404 para run de outra thread
- [x] Passos `tool_calls` e `message_creation` em ordem
- [x] Tipo, duração e execução de fluxo em cada tool
- [x] Painel do log na lista de mensagens do canal
- [ ] Conferido no navegador com um fluxo e com uma tool que falha
