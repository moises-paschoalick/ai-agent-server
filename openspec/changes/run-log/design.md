## Context

A run grava na thread, com `run_id`, uma mensagem do assistant com `tool_calls` por rodada e uma mensagem `TOOL` por resultado (escondidas de `GET /messages`, que mostra só o texto). A auditoria grava, por run, um `llm_call` por chamada ao modelo (modelo, tokens, latência, `outcome` `tool_call` ou `message`) e um `tool_call` por tool (nome, tipo em `outcome`, latência), sem argumentos nem resultados. Cada execução de fluxo é gravada com `run_id` e `tool_call_id`.

## Goals / Non-Goals

**Goals:** ver, por mensagem do canal, quais tools rodaram, com argumentos, resultado, tempo e, num fluxo, os nós; uma rota reutilizável por clientes `/v1`.

**Non-Goals:** guardar dados novos; mostrar transcrição de áudio e leitura de imagem (já aparecem na etapa 1); um log fora da tela de canais.

## Decisions

### 1. Run steps da OpenAI, com campos a mais
`GET /v1/threads/{t}/runs/{r}/steps` segue o formato `thread.run.step` (passos `tool_calls` e `message_creation`), para clientes da Assistants API funcionarem. Os campos do servidor (`model`, `usage`, `latency_ms`, `kind`, `duration_ms`, `flow_execution`, `output_truncated`) vão junto; um cliente da OpenAI os ignora. Alternativa descartada: ampliar `GET /audit/events`, que de propósito não guarda argumentos nem resultados.

### 2. Montagem a partir do que já existe
- Passos: as mensagens da run, em ordem. Assistant com `tool_calls` → passo `tool_calls`; cada `output` vem da mensagem `TOOL` com o mesmo `tool_call_id`. Assistant com texto → `message_creation`.
- Chamada ao modelo: os `llm_call` da run com `outcome` `tool_call` ou `message`, em ordem, casados um a um com os passos. Chamadas que falharam não geram passo e ficam de fora.
- Tool: os `tool_call` da run, casados por nome na ordem em que aconteceram.
- Fluxo: `FlowExecutionStore.findByToolCall(run_id, tool_call_id)`.
- O id do passo é `step_` + o id da mensagem, estável entre leituras.
- Sem paginação real: uma run tem poucos passos (o limite de rodadas de tools já a limita); `order` é aceito.

### 3. Corte do resultado
`output` acima de 16 000 caracteres é cortado, com `output_truncated`. O log é para ler, e o resultado inteiro continua na thread.

### 4. Tela: expandir na lista
O log abre na própria linha da mensagem (escolha do usuário), abaixo dos detalhes de hoje. O componente `RunLog` busca os passos ao abrir e de novo quando o status da run muda (a lista já é relida a cada 3 s). Os passos de um fluxo são buscados só quando a tool é aberta (`GET /flows/{id}/executions/{eid}`).

## Risks / Trade-offs

- [O casamento por ordem com a auditoria pode errar se a auditoria perder um evento] → os campos da auditoria são opcionais; sem eles, o passo vem sem `latency_ms` e a tool sem `duration_ms`, mas nome, argumentos e resultado vêm das mensagens, que são a fonte.
- [Argumentos e resultados podem ter dados pessoais] → é o mesmo dado que a thread já guarda e que a chave da API já lê; a rota exige a mesma autenticação.

## Migration Plan

Nada a migrar: só leitura de dados existentes.

## Open Questions

- Vale mostrar o mesmo log no chat (por mensagem do assistant)? Fica para depois.
