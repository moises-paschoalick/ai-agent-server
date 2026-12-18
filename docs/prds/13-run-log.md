# 13. Log da run

- **Mudança:** [`run-log`](../../openspec/changes/run-log/proposal.md)
- **Feature:** [025](../features/025-log-da-run.md)
- **Origem:** respostas estranhas nos canais sem como ver o que a run fez
- **Branch:** `feat/run-log` (sobre `feat/table-viewer`)
- **Depende de:** [`table-viewer`](12-table-viewer.md) só pela ordem das branches; nenhuma dependência de código

## História

Como quem acompanha um canal, quero clicar numa mensagem e ver o que a run fez: cada chamada ao modelo, as tools pedidas com argumentos e resultado e, num fluxo, os nós por onde passou, para entender uma resposta estranha sem ler a auditoria à mão.

## Andamento

- [x] Proposta
- [x] Specs, design e tasks (`/opsx:propose run-log`)
- [x] Implementação (`/opsx:apply run-log`): rota, montagem dos passos e painel
- [ ] Conferência dos itens abaixo no navegador
- [ ] Arquivamento (`/opsx:archive run-log`)

## Itens do PRD

- [x] `GET /v1/threads/{thread_id}/runs/{run_id}/steps` no formato dos run steps da OpenAI (`tool_calls` e `message_creation`)
- [x] Em cada passo, além da OpenAI: modelo, tokens e duração da chamada ao modelo
- [x] Em cada tool: tipo (`flow`, `client`, `system`, `internal`), duração e, num fluxo, a execução (`flow_id`, `id`, status)
- [x] Resultados longos cortados, marcados com `output_truncated`
- [x] **Log da run** na linha da mensagem do canal: linha do tempo, tools com argumentos e resultado, nós do fluxo com entrada e saída
- [x] O log se atualiza enquanto a run anda

## Decisões

- [x] Nenhuma tabela nova: os passos são montados das mensagens da thread, da auditoria da run e das execuções de fluxo
- [x] Ordem padrão mais recente primeiro, como na OpenAI; o painel pede `order=asc`
- [x] A rota segue a autenticação de `/v1`; argumentos e resultados podem ter dados pessoais, como a thread

## Como conferir

- [ ] Mandar no canal uma mensagem que chama um fluxo, clicar nela e ver o modelo, a tool, os argumentos, o resultado e os nós
- [ ] Uma run ainda em andamento atualiza o log sozinha
- [ ] Uma tool que falha aparece em vermelho, com o erro
