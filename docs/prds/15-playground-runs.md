# 15. Runs do playground

- **Mudança:** [`playground-runs`](../../openspec/changes/playground-runs/proposal.md)
- **Feature:** [027](../features/027-runs-do-playground.md)
- **Origem:** o playground era o único caminho sem rastro: o log da run não tinha o que mostrar
- **Branch:** `feat/playground-runs` (sobre `feat/flow-tool-sync`)
- **Depende de:** [`run-log`](13-run-log.md) (rota dos passos e componente `RunLog`)

## História

Como quem testa um assistant no playground, quero ver depois o que cada mensagem fez (as tools chamadas, com que argumentos e se deram certo), do mesmo jeito que vejo nas mensagens de um canal.

## Andamento

- [x] Proposta
- [x] Specs, design e tasks (`/opsx:propose playground-runs`)
- [x] Implementação (`/opsx:apply playground-runs`)
- [ ] Conferência no navegador
- [ ] Arquivamento (`/opsx:archive playground-runs`)

## Itens do PRD

- [x] Cada `POST /chat` (e a continuação por `POST /tools/result`) grava uma run com `metadata.source = "playground"`
- [x] Os passos saem da rota que já existe, `GET /v1/threads/{t}/runs/{r}/steps`
- [x] `GET /playground/messages`: envios do playground, mais recentes primeiro, com filtro por assistant
- [x] Item **Playground**, em violeta, no topo da lista de canais, com o input, o status, as tools e o log da run

## Decisões

- [x] O streaming, as tools do cliente e as respostas do `/chat` não mudam
- [x] Uma run do playground não bloqueia o playground; a regra de run ativa vale só para runs do `/v1`
- [x] Uma run pausada numa tool do cliente fica `requires_action`; uma mensagem nova antes disso a encerra como `cancelled`
- [x] Nenhuma tabela nova: a busca usa o `metadata` do JSON da run

## Como conferir

- [ ] Mandar "busque o pedido A1002" no playground e ver a linha em **Channels → Playground**, com as tools e o log
- [ ] Uma tool que falha aparece contada como falha no resumo
- [ ] Filtrar por assistant mostra só os envios dele
