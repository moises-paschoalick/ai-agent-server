# Design

## Context

Motivação e escopo: ver `proposal.md`. O que o código faz hoje e limita a solução:

- `LlmGateway.stream` só confere o cancelamento quando chega um pedaço de texto. Enquanto o modelo raciocina ou monta uma tool call, espera.
- `RunWorker` (canais e `/v1`) chama `LlmGateway.chat`, sem streaming. `RunService.cancel` só liga um sinal, que o motor lê entre as chamadas.
- `ChatService` segura a trava da thread (`ThreadLocks`) durante toda a resposta do playground. `RunService.cancel` pede a mesma trava, então ficaria esperando a resposta acabar. Além disso, a run do playground roda com `cancelRequested` fixo em `false`.
- O modelo sem streaming usa `maxRetries` do LangChain4j. O `OpenAiStreamingChatModel` é criado sem essa opção: trocar os canais para streaming sem cuidado tiraria as novas tentativas.
- `maxOutputTokens` vira `max_tokens` na requisição da OpenAI, e os modelos que raciocinam só aceitam `max_completion_tokens`. O LangChain4j tem os dois campos. Conferido no jar 1.21.0 do cache local; o projeto usa o BOM 1.25.0, e a tarefa 2.1 confere a requisição de verdade.

## Goals / Non-Goals

**Goals:**
- Um caminho só de cancelamento para playground, canais e `/v1`.
- Parar em até 2 segundos em qualquer momento da chamada ao modelo.

**Non-Goals:**
- Parar uma tool já em andamento. Uma system tool ou a geração de imagem termina, e um fluxo para antes do próximo nó, como hoje.
- Cancelar entre várias instâncias: o sinal continua em memória.

## Decisions

### D1. O motor sempre usa streaming com o provedor
`AgentRunner` passa a chamar só `LlmGateway.stream`, com ou sem streaming para o cliente, e junta o texto recebido. É o único modo de interromper a geração. O playground já usa esse caminho com as mesmas tools.
O `ttft_ms` segue a regra atual: sem streaming para o cliente, é igual à latência.
*Alternativa:* interromper a thread da chamada comum. Não garante que a conexão com o provedor feche, e perde o texto parcial.

### D2. `CancelSignal` avisa quem espera
O sinal ganha `onCancel(Runnable)`, executado na hora, ou imediatamente se já foi cancelado. O gateway registra uma ação que termina a espera e chama `StreamingHandle.cancel()`. O handle vem do contexto do primeiro callback de texto, raciocínio ou tool call.
Antes do primeiro callback ainda não há handle: a execução termina na hora, e a conexão fecha quando o primeiro pedaço chegar. Depois do cancelamento o LangChain4j não chama mais nenhum callback, por isso é o gateway que precisa terminar a espera.

### D3. Um sinal por run
`RunStore.cancelFlag` passa a devolver um `CancelSignal` no lugar do `AtomicBoolean`. `RunContext` fica com um sinal só, usado pelo motor, pelo gateway e pelos fluxos. No `/chat` com streaming, a desconexão do cliente também aciona o sinal da run. O sinal é removido quando a run termina.

### D4. Parar o playground sem a trava da thread
`PlaygroundRuns.stop(threadId)`:
- **run `in_progress`:** só aciona o sinal, sem trava e sem gravar a run. Quem grava `cancelled` é o `ChatService`, que tem a trava. Gravar `cancelling` fora da trava poderia sobrescrever uma run que acabou de terminar;
- **run `requires_action`:** usa a trava, que está livre, e fecha as tool calls.

`RunService.cancel` usa o mesmo método quando a run é do playground e devolve a run com `cancelling` na resposta.

### D5. Rota por thread
`POST /threads/{id}/stop`, porque o chat não conhece o id da run enquanto espera. Só existe uma run ativa por thread, então não há dúvida sobre qual parar. Responder 200 com `stopped: false` evita um erro na tela quando a resposta termina no mesmo instante do clique.
*Alternativa:* mandar o id da run num primeiro evento do stream. Não serve sem streaming e quebra a regra de nada ser escrito antes do primeiro texto.

O `/chat` parado termina como uma resposta `message` comum, com `incomplete_reason`. Nenhum evento novo no stream. No front, **Stop** chama a rota e espera esse fim; se a rota falhar ou responder `stopped: false` com a espera ainda aberta, aborta o pedido.

### D6. Motivo na mensagem
`StoredMessage` ganha `incompleteReason` (`null`, `run_cancelled` ou `max_completion_tokens`), gravado no JSON da mensagem, sem migração. `MessageMapper` deixa de fora as mensagens com `run_cancelled`. O `/v1` traduz `max_completion_tokens` para `max_tokens` na mensagem, porque a OpenAI usa nomes diferentes na mensagem e na run.

A desconexão do cliente grava o texto do mesmo jeito que o **Stop**, para haver uma regra só.

### D7. Limite de tokens
- `agent.llm.max-tokens=${AGENT_LLM_MAX_TOKENS:4096}`, aplicado pelo motor em `CallOptions.maxTokens`. Esse valor vence o `max-tokens=8192` do provedor Anthropic, que continua valendo para gerar assistants e tools e para ler imagens. `0` deixa `CallOptions.maxTokens` nulo.
- No tipo `openai-compatible`, vai em `maxCompletionTokens` quando o host é `openai.com` ou `openai.azure.com` (e subdomínios), e em `maxOutputTokens` nos demais, porque muitos servidores compatíveis só conhecem `max_tokens`.
- `FinishReason.LENGTH` leva a `IncompleteOutcome("max_completion_tokens")`. Com tool calls na resposta, nada é executado, porque os argumentos podem estar cortados.

### D8. Novas tentativas no gateway
O gateway repete a chamada em streaming até `maxRetries` vezes, com espera crescente, se a falha é passageira (a mesma classificação de exceções do LangChain4j) e nada chegou ainda. A espera termina se o sinal for acionado.

### D9. Texto de falha opcional
`Channel.sendFailureText` é `Boolean`; nulo nos canais antigos vale `true`, como já é feito com `typing`. Desligado, a saída termina em `NOTICE_SKIPPED`, um estado final que aceita **Retry**. A opção vale para toda falta de resposta, e não só para o **Stop**, porque o texto é o mesmo.

## Risks / Trade-offs

- [4096 tokens é pouco para modelos que raciocinam, porque o raciocínio conta no limite] → o motivo aparece na tela e na run, e a variável permite aumentar. O guia explica.
- [Um servidor compatível pode não aceitar streaming com tools] → o playground já depende disso; o guia de provedores registra a exigência para canais e `/v1`.
- [O tempo limite de 60 s pode se comportar de outro modo em streaming] → teste com provedor falso que abre a conexão e não envia nada: a run deve falhar com `timeout`.
- [Uma resposta interrompida não tem contagem de tokens, então Costs mostra menos que o gasto] → fora do escopo; anotado no guia.
- [Cliente do `/v1` que lê só a última mensagem pode receber um texto incompleto] → `status` `incomplete` segue o contrato da OpenAI, e a run não fica `completed`.
- [Duas mensagens seguidas do usuário no contexto depois de uma interrupção] → já acontece hoje quando o cliente desconecta; o teste cobre os três tipos de provedor.

## Migration Plan

Sem migração de banco. Quem precisa de respostas mais longas define `AGENT_LLM_MAX_TOKENS` antes de atualizar. Para voltar à versão anterior, conferir que a leitura do JSON ignora os campos novos (tarefa 3.1); nesse caso, os textos interrompidos voltam a entrar no contexto do modelo.
