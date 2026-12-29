# Tasks

## 1. Run do playground no backend

- [x] 1.1 Extrair de `RunWorker.apply` a regra outcome → próximo estado para um método compartilhado, com a opção de não pôr `expires_at`; o worker passa a usá-lo, e os testes de runs seguem verdes
- [x] 1.2 `ChatService`: criar a run `in_progress` com `metadata` `source=playground` e `user_message_id` antes de executar, passar o id ao `RunContext`, aplicar o outcome ao fim (com `failed` em exceção e `cancelled` quando o streaming é cancelado), sem mudar as respostas do `/chat`
- [x] 1.3 `/tools/result`: achar a run do playground em `requires_action`, atualizar `required_action` a cada resultado e continuar a mesma run com a última, somando o uso; sem run, seguir como hoje
- [x] 1.4 `RunGuard` ignora runs do playground; `closePaused(thread)` encerra a run pausada como `cancelled` e fecha as pendentes; chamado no `/chat`, nas mensagens e na criação de run do `/v1`
- [x] 1.5 Testes: run `completed` com passos de uma tool de fluxo; `failed` com erro do modelo; `requires_action` → `/tools/result` → `completed`; mensagem nova cancela a pausada; `/v1` não é bloqueado; streaming cancelado vira `cancelled`; `/chat` responde como antes

## 2. Lista do playground

- [x] 2.1 `RunStore.bySource` (default em memória e Postgres pelo JSON da run), com `assistant_id`, `none`, `before` e `limit`
- [x] 2.2 `GET /playground/messages` com o item (campos da run, `input`, `tools` com falhas, `answer`), `has_more`, 400 para `before` desconhecido e `limit` fora do intervalo
- [x] 2.3 Testes de API: filtro por assistant, paginação, resumo das tools com falha de fluxo e tool não executada, input cortado; teste do `bySource` no Postgres

## 3. Tela

- [x] 3.1 Tipos e `apiService.listPlaygroundMessages`
- [x] 3.2 `PlaygroundMessages`: filtro de assistant, linhas com a caixa violeta do input, status, chips das tools, resposta ou erro, `RunLog` ao expandir, polling visível e Load more
- [x] 3.3 Item fixo **Playground** em violeta no topo da lista de `ChannelsView`, selecionável como um canal
- [x] 3.4 Vitest das funções puras (resumo das tools, rótulos) e conferência no navegador: mandar "busque o pedido A1002" no playground e ver a linha, as tools e o log em Channels

## 4. Documentação e verificação

- [x] 4.1 Guias (playground, canais, tool flows) e a coleção da API (`generate.py`: `GET /playground/messages`, a run do playground no `/chat` e o `metadata.source` nas runs)
- [x] 4.2 Rodar os testes do backend da área, Vitest, typecheck, build e `openspec validate playground-runs --strict`
