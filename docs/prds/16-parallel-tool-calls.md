# 16. Várias tools numa resposta

- **Mudança:** [`parallel-tool-calls`](../../openspec/changes/parallel-tool-calls/proposal.md)
- **Feature:** [028](../features/028-tools-em-paralelo.md)
- **Origem:** "teste 500 e busque o pedido A1002" custava três chamadas ao modelo em vez de duas
- **Branch:** `feat/parallel-tool-calls` (sobre `feat/playground-runs`)
- **Depende de:** [`playground-runs`](15-playground-runs.md) só pela ordem das branches (o teste do playground lê a run)

## História

Como quem mantém um assistant com vários fluxos, quero que o modelo possa pedir mais de uma tool na mesma resposta, para gastar menos tempo e menos chamadas; e quero poder desligar isso nos modelos que erram ao pedir várias tools juntas.

## Andamento

- [x] Proposta
- [x] Specs, design e tasks (`/opsx:propose parallel-tool-calls`)
- [x] Implementação (`/opsx:apply parallel-tool-calls`)
- [ ] Conferência no navegador: desligar, salvar, reabrir
- [ ] Arquivamento (`/opsx:archive parallel-tool-calls`)

## Itens do PRD

- [x] O gateway só pede uma tool por vez quando a execução desliga as chamadas paralelas
- [x] Campo `parallel_tool_calls` no assistant (padrão `true`, `null` lido como `true`)
- [x] A run do `/v1` usa o valor do pedido, senão o do assistant, senão `true`; o valor passa a ter efeito
- [x] O playground e os canais usam o valor do assistant
- [x] Opção **Parallel tool calls** no editor do assistant, com a explicação de quando desligar

## Decisões

- [x] O campo no assistant é uma extensão ao objeto da OpenAI, que só o tem na run
- [x] Fluxos e tools de sistema pedidos juntos continuam rodando um depois do outro, na ordem pedida
- [x] Comportamento novo por padrão: quem dependia de uma tool por vez desliga a opção

## Como conferir

- [ ] Com dois fluxos, "teste 500 e busque o pedido A1002" faz duas chamadas ao modelo, e o log da run mostra as duas tools num passo só
- [ ] Desligar a opção, salvar e reabrir o editor: continua desligada, e a mesma mensagem volta a fazer três chamadas
