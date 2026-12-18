# 028 — Várias tools numa resposta

**Depende de:** 008, 023 · **Change OpenSpec:** [`parallel-tool-calls`](../../openspec/changes/parallel-tool-calls/proposal.md) · **PRD:** [16](../prds/16-parallel-tool-calls.md) · **Status:** implementada na branch `feat/parallel-tool-calls`; falta conferir no navegador

## Objetivo

O servidor pedia ao modelo uma tool por resposta sempre que havia tools. Agora o modelo pode pedir várias na mesma resposta, o que economiza uma chamada ao modelo por tool a mais, e a opção pode ser desligada por assistant ou por run.

## Como fica

- O gateway só envia "uma tool por vez" (`parallel_tool_calls: false` na OpenAI e compatíveis, `disable_parallel_tool_use` na Anthropic) quando a execução pede.
- Assistant com o campo novo `parallel_tool_calls` (padrão `true`).
- Run do `/v1`: o valor do pedido, senão o do assistant, senão `true`.
- Playground e canais: o valor do assistant.
- Editor do assistant: opção **Parallel tool calls**, ligada por padrão.

## Decisões

- Tools de fluxo e de sistema pedidas juntas rodam uma depois da outra, na ordem pedida.
- O campo no assistant é extensão ao objeto da OpenAI.

## Requisitos

- [x] Gateway, assistant, runs, playground e canais
- [x] Opção no editor do assistant
- [x] Teste com duas tools de fluxo numa resposta
- [ ] Conferido no navegador (desligar, salvar, reabrir)
