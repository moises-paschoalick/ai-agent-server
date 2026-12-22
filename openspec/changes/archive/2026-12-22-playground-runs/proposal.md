# Proposal

## Why

O playground é onde se testa um assistant e as tools dele, mas é o único caminho que não deixa rastro: o `POST /chat` roda o mesmo motor e as mesmas tools (de fluxo, de sistema, internas e do cliente) que os canais e o `/v1`, porém sem gravar uma run. Sem run não há passos, e o log da run, que já existe para as mensagens dos canais, não tem o que mostrar. Para saber se uma mensagem do playground chamou `consultar_pedido`, com que argumentos e se deu certo, hoje é preciso abrir o fluxo em Executions ou ler a auditoria à mão.

## What Changes

- **Runs do playground:** cada envio do `POST /chat` (e a continuação pelo `POST /tools/result`) passa a gravar uma run na thread, com `metadata.source = "playground"`: status, modelo, uso, erro e as mensagens e eventos marcados com o id da run. Os passos saem da rota que já existe, `GET /v1/threads/{t}/runs/{r}/steps`.
  - O streaming, as tools do cliente e as respostas do `/chat` não mudam.
  - A run do playground não bloqueia o próprio playground: a regra "uma run ativa do `/v1` bloqueia o `/chat`" continua valendo só para runs do `/v1`.
  - Uma run pausada numa tool do cliente fica `requires_action` até o `POST /tools/result` continuá-la; uma mensagem nova antes disso a encerra como `cancelled`.
- **Lista do playground:** `GET /playground/messages` lista os envios do playground, mais recentes primeiro, com filtro por assistant: a entrada do usuário, a run (status, modelo, uso, erro), um resumo das tools (quantas, quantas falharam) e o começo da resposta.
- **Tela de Channels:** um item fixo **Playground**, em violeta, no topo da lista de canais. Ele mostra os envios do playground no formato das mensagens de um canal: uma caixa violeta com o input, o status da run, as tools chamadas com ok ou erro, e, ao clicar, o log da run. A lista se atualiza enquanto está aberta.

## Capabilities

### New Capabilities

### Modified Capabilities

- `sync-api`: o `/chat` e o `/tools/result` gravam uma run do playground; a regra de run ativa ignora as runs do playground; a rota que lista os envios do playground.
- `web-frontend`: o item Playground na tela de Channels, com o input, o status e o log da run.

## Impact

- Backend: `ChatService` cria e atualiza a run (com `RunStore`) e passa o id dela ao `RunContext`; `RunGuard` passa a considerar só runs que não são do playground; um controller novo para `GET /playground/messages`; `RunStore` ganha a busca das runs do playground (em memória e no Postgres, pelo `metadata` do JSON da run). Nenhuma tabela nova.
- `GET /v1/threads/{t}/runs` de uma thread do playground passa a listar essas runs, marcadas pelo `metadata.source`.
- Frontend: `ChannelsView` ganha o item Playground; um componente novo para a lista; o `RunLog` é reaproveitado.
- Documentação: guia do playground e de canais, coleção da API.
- Inputs e resultados de tools do playground ficam visíveis na tela de Channels para quem tem acesso ao painel, como as conversas dos canais.
