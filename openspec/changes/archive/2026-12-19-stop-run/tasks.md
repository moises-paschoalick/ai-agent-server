# Tasks

## 1. Cancelamento no gateway

- [x] 1.1 `CancelSignal.onCancel(Runnable)`: executa a ação uma vez, na hora quando já cancelado, e permite remover o registro. Verificar com teste de unidade, inclusive cancelamento e registro em threads diferentes
- [x] 1.2 `LlmGateway.stream` termina a espera assim que o sinal é acionado e fecha a conexão pelo `StreamingHandle` de texto, raciocínio ou tool call (D2). Verificar com um modelo falso: cancelar antes do primeiro pedaço, no meio do texto e durante uma tool call termina em até 2 segundos
- [x] 1.3 Novas tentativas antes do primeiro pedaço (D8). Verificar com testes: 503 seguido de sucesso, 400 sem repetir, falha depois do primeiro pedaço sem repetir, cancelamento durante a espera
- [x] 1.4 Tempo limite em streaming. Verificar com um servidor HTTP falso que aceita a conexão e não envia nada: a chamada falha como `timeout` dentro do prazo configurado

## 2. Limite de tokens

- [x] 2.1 `agent.llm.max-tokens` (`AGENT_LLM_MAX_TOKENS`, 4096, `0` desliga, negativo impede a inicialização) aplicado nas conversas, com `max_completion_tokens` nos hosts da OpenAI e do Azure e `max_tokens` nos demais (D7). Verificar com testes que leem o corpo da requisição de cada tipo de provedor
- [x] 2.2 Conferir que gerar assistant, gerar tool e ler imagem não levam o limite das conversas. Verificar com teste do corpo da requisição na Anthropic (continua 8192)
- [x] 2.3 Documentar a variável em `.env.example` e em `docs/guide/configuration.md` e `.pt-BR.md`, com o aviso sobre o raciocínio e a mudança na Anthropic. Verificar que os dois guias têm a mesma linha

## 3. Motor e mensagens

- [x] 3.1 `StoredMessage.incompleteReason`, lido como `null` nas mensagens antigas. Verificar com testes das duas implementações de `ConversationStore`, com um JSON sem o campo e com um campo desconhecido
- [x] 3.2 `MessageMapper` deixa de fora as mensagens `run_cancelled` e mantém as cortadas. Verificar com teste de unidade e com uma requisição de cada tipo de provedor com duas mensagens seguidas do usuário
- [x] 3.3 `RunStore.cancelFlag` devolve `CancelSignal` e `RunContext` usa um sinal só (D3), inclusive nos fluxos. Verificar com os testes atuais de runs e de cancelamento durante um fluxo
- [x] 3.4 `AgentRunner` chama sempre `stream`, junta o texto, grava o texto interrompido e termina em `CancelledOutcome` com ele, mantendo o `ttft_ms` atual sem streaming (D1). Verificar com testes: com texto, sem texto, durante uma tool e o `ttft_ms` na auditoria
- [x] 3.5 Resposta cortada: `FinishReason.LENGTH` com texto, sem texto e com tool call. Verificar com um teste por cenário da spec `agent-engine`

## 4. API

- [x] 4.1 `RunWorker` e `RunService.cancel` interrompem a geração. Verificar com teste de integração: cancelar uma run do `/v1` com um modelo falso lento termina em até 2 segundos, com a mensagem `incomplete`
- [x] 4.2 `PlaygroundRuns.stop` sem a trava em `in_progress` e com ela em `requires_action` (D4), usado também por `RunService.cancel`. Verificar com teste que para a run enquanto outra thread segura a trava
- [x] 4.3 `POST /threads/{id}/stop` em `ThreadController` (D5). Verificar com testes: gerando, já terminada, esperando tool, só run do `/v1` ativa e thread inexistente
- [x] 4.4 `ChatService` e `SseResponse`: resposta `message` com `incomplete_reason` ao parar, e texto gravado quando o cliente desconecta. Verificar com testes com e sem `stream`, e com um `POST /chat` aceito em seguida
- [x] 4.5 `incomplete_reason` no histórico, e `status`, `incomplete_at` e `incomplete_details` nas mensagens do `/v1`. Verificar com testes de contrato das duas rotas
- [x] 4.6 Atualizar `docs/collection/generate.py`, regenerar a coleção e revisar `docs/streaming-sse.md`. Verificar que as `$ref` do `openapi.yaml` resolvem

## 5. Canais

- [x] 5.1 `send_failure_text` em `Channel`, na API e em `ChannelViews`, ligado nos canais antigos (D9). Verificar com testes de criar, editar e ler um canal gravado sem o campo
- [x] 5.2 `ChannelProcessor`: `notice_skipped` com a opção desligada, resposta cortada entregue como resposta e texto interrompido nunca enviado. Verificar com um teste por cenário da spec `telegram-channel`, inclusive **Retry** depois de `notice_skipped`
- [x] 5.3 Guia do Telegram (inglês e português) e coleção da API com a opção. Verificar que os dois guias descrevem o mesmo comportamento

## 6. Front

- [x] 6.1 `apiService.stopThread` e tipos (`incomplete_reason`, `send_failure_text`, `notice_skipped`), com a tradução em `mappers.ts` e `flow.ts`. Verificar com Vitest
- [x] 6.2 **Stop** no `ChatContainer` e Esc, com o recurso de abortar quando a rota não para (D5). Verificar com Vitest das funções puras e no navegador, com streaming ligado e desligado e com uma janela aberta
- [x] 6.3 Marcas **Stopped** e de limite de tokens no `MessageItem`, também no histórico recarregado. Verificar com Vitest do mapeamento e no navegador
- [x] 6.4 **Stop** em `ChannelMessages` e em `PlaygroundMessages`, com o botão desativado até a run terminar e sem abrir o log. Verificar no navegador
- [x] 6.5 Opção do texto de falha no `ChannelEditor` e no nó **3. Output**. Verificar com Vitest de `flow.ts` e no navegador

## 7. Verificação integrada

- [x] 7.1 Rodar `openspec validate stop-run --strict`, `cd backend && ./gradlew test` e `cd frontend && npm test && npm run typecheck && npm run build`. Tudo deve passar
- [x] 7.2 Rodar o E2E do Node-RED e confirmar que os flows atuais passam sem alteração (os flows não mudaram; o modelo falso da suíte, `e2e/mock-llm`, ganhou streaming)
- [x] 7.3 Com a OpenAI e a Anthropic reais, pedir um texto longo e parar no playground (com e sem streaming) e num canal. Conferir que para em até 2 segundos, que a mensagem seguinte funciona e que um modelo que raciocina aceita o limite

## Workflow follow-up

- Arquivar com `/opsx:archive stop-run` depois da conferência.
- Atualizar o PRD 22 e o `docs/features/check-list.md`.
