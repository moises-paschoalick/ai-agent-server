# Proposal

## Why

Quando um contato recebe uma resposta estranha num canal, hoje não dá para ver o que a run fez: a lista de mensagens mostra só o status das três etapas. Para saber quais tools o modelo chamou, com que argumentos, o que cada uma devolveu e, num fluxo, por quais nós passou, é preciso abrir o chat da thread (que não mostra as tools), ler `GET /audit/events` à mão ou abrir cada fluxo em Executions. Os dados já existem: a thread guarda as chamadas de tool e os resultados de cada run, a auditoria guarda a duração e os tokens de cada chamada ao modelo, e as execuções de fluxo guardam os passos dos nós. Falta juntar tudo por run e mostrar.

## What Changes

- **API:** `GET /v1/threads/{thread_id}/runs/{run_id}/steps`, no formato dos run steps da OpenAI Assistants API, em ordem:
  - um passo `tool_calls` por rodada em que o modelo pediu tools, com o nome, os argumentos e o resultado de cada uma;
  - um passo `message_creation` para a resposta.
  - Além do formato da OpenAI, cada passo traz o modelo, os tokens e a duração da chamada ao modelo, e cada tool traz o tipo (`flow`, `client`, `system`, `internal`), a duração e, para um fluxo, a execução (`flow_id`, `id`, `status`, duração).
  - Resultados longos vêm cortados, marcados com `output_truncated`.
- **Tela:** clicar numa mensagem da lista do canal expande a linha e mostra o **log da run**: a linha do tempo das chamadas ao modelo e das tools, com argumentos e resultado ao abrir cada tool, e os passos dos nós de um fluxo, com entrada e saída de cada nó. Enquanto a run anda, o log se atualiza.

## Capabilities

### New Capabilities

### Modified Capabilities

- `v1-runs`: a rota dos passos da run.
- `web-frontend`: o log da run na lista de mensagens do canal.

## Impact

- Backend: uma rota nova em `RunsController` e a montagem dos passos a partir das mensagens da thread (`StoredMessage` com `run_id`), dos eventos de auditoria da run e de `FlowExecutionStore.findByToolCall`. Nenhuma tabela nova.
- Frontend: `ChannelMessages` ganha o painel do log; um serviço novo para os passos.
- Documentação: coleção da API, guia de canais.
- A rota respeita a autenticação de `/v1`. Argumentos e resultados de tools podem conter dados pessoais, como já acontece na thread.
