# 027 — Runs do playground

**Depende de:** 025 · **Change OpenSpec:** [`playground-runs`](../../openspec/changes/playground-runs/proposal.md) · **PRD:** [15](../prds/15-playground-runs.md) · **Status:** implementada na branch `feat/playground-runs`; falta conferir no navegador

## Objetivo

O playground roda o mesmo motor e as mesmas tools dos canais, mas não deixava rastro. Agora cada mensagem do playground é uma run, e o log da run (025) mostra o que ela fez.

## Como fica

- Cada `POST /chat` (e a continuação por `POST /tools/result`) grava uma run na thread com `metadata.source = "playground"`.
- `GET /playground/messages` lista os envios, mais recentes primeiro, com filtro por assistant: o input, a run, o resumo das tools e o começo da resposta.
- Na tela **Channels**, um item fixo **Playground**, em violeta, no topo da lista, mostra os envios no formato das mensagens de um canal, com o log da run ao clicar.

## Decisões

- A run do playground não bloqueia o playground: a regra de run ativa vale só para runs do `/v1`.
- Pausada numa tool do cliente, a run fica `requires_action`; uma mensagem nova a encerra como `cancelled`.
- Nenhuma tabela nova.

## Requisitos

- [x] Run gravada por `/chat` e `/tools/result`
- [x] `RunGuard` ignora as runs do playground
- [x] `RunStore.bySource` em memória e no Postgres
- [x] Item Playground na tela de Channels
- [ ] Conferido no navegador
