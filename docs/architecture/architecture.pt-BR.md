<p align="right"><a href="ARCHITECTURE.md">ENG</a> | <strong>PT</strong></p>

# Arquitetura e decisões de design

Este documento explica como o Agent Server executa um agente e por que ele foi construído assim. Para instalar e usar, veja o [README](README.pt-BR.md).

## Visão geral

```mermaid
flowchart LR
  C[Cliente] -->|POST /v1/threads/:id/runs| RS[RunService]
  RS -->|lock: salva queued| ST[(RunStore)]
  RS -->|agenda| W[RunWorker<br/>virtual thread]
  W -->|lock: queued → in_progress| ST
  W -->|sem lock| AR[AgentRunner<br/>loop do agente]
  AR <--> LLM[Roteador de modelos<br/>OpenAI, Anthropic, Gemini...]
  AR --> CS[(ConversationStore)]
  W -->|lock: outcome → status| ST
```

Três portas de entrada usam o mesmo motor:

| Entrada | Rotas | Como espera a resposta |
| --- | --- | --- |
| API síncrona | `/chat`, `/tools/result` | A requisição espera (ou recebe por SSE) |
| `/v1` (Assistants API da OpenAI) | `/v1/threads/{id}/runs` | O cliente consulta a run (polling) |
| Canais (Telegram) | — | O servidor faz long polling no Telegram e responde |

## Ciclo de vida de uma run

```mermaid
stateDiagram-v2
  [*] --> queued: create
  queued --> in_progress: o worker assume
  in_progress --> completed: o modelo respondeu com texto
  in_progress --> requires_action: o modelo pediu uma tool do cliente
  requires_action --> queued: submit_tool_outputs
  requires_action --> expired: sem resposta em 10 min
  in_progress --> incomplete: limite de rodadas de tools
  in_progress --> failed: erro do modelo ou do servidor
  in_progress --> cancelling: cancel
  cancelling --> cancelled
  queued --> cancelled: cancel
  requires_action --> cancelled: cancel
```

1. **`RunService.prepare`** busca o assistant e aplica por cima dele o que vier na run (model, instructions, tools, temperature, top_p). O modelo é validado antes de qualquer gravação.
2. **`RunService.create`**, com o lock da thread: o `RunGuard` recusa uma segunda run ativa na mesma thread, as mensagens extras entram no histórico e a run é salva como `queued`. Depois, o `RunWorker.schedule` entrega a run a uma virtual thread.
3. **`RunWorker.execute`** passa a run para `in_progress` com o lock, **solta o lock** e chama o `AgentRunner`.
4. Quando o loop termina, o worker pega o lock de novo e transforma o outcome em status.
5. **`submit_tool_outputs`** confere se recebeu exatamente os ids de chamada esperados (sem faltar e sem repetir), grava os resultados, volta a run para `queued` e agenda de novo. A contagem de rodadas continua de onde parou.

## Decisões principais

### 1. O lock nunca cobre uma chamada ao modelo

Cada thread tem um `ReentrantLock` (`ThreadLocks`). Ele só é segurado para mudar o estado: `queued → in_progress` e, depois, para gravar o resultado. A chamada ao modelo, que pode levar dezenas de segundos, acontece com o lock livre.

**Por quê:** senão, um modelo lento travaria toda leitura e escrita naquela thread, inclusive os `GET` e o `cancel`.

### 2. Toda transição relê o estado dentro do lock

O worker lê a run de novo depois de pegar o lock e só segue se ela ainda estiver `queued`. A gravação do resultado funciona igual: só runs em `in_progress` ou `cancelling` são atualizadas.

**Por quê:** agendar a mesma run duas vezes, ou um cancel chegando no meio, nunca executa o loop duas vezes nem sobrescreve um status final. O agendamento é idempotente.

### 3. Runs interrompidas por um reinício são fechadas na subida

Com `AGENT_STORE=postgres`, o `RunRecovery` roda antes de o servidor web aceitar requisições. Runs que ficaram em `queued`, `in_progress` ou `cancelling` viram `failed` (ou `cancelled`), e as tool calls pendentes são fechadas.

**Por quê:** sem isso, uma run presa em `in_progress` faria o `RunGuard` recusar para sempre qualquer run nova naquela thread.

### 4. Outcomes tipados

O loop devolve um `RunOutcome` selado: `MessageOutcome`, `ToolCallsOutcome`, `IncompleteOutcome`, `FailedOutcome` ou `CancelledOutcome`. O worker converte em status com um `switch` exaustivo.

**Por quê:** o compilador obriga a tratar todas as formas como uma run pode terminar.

### 5. Três tipos de tools

| Tipo | Onde roda | Exemplo | O que o loop faz |
| --- | --- | --- | --- |
| System | No servidor | data, fuso horário, calculadora | Executa e continua |
| Internal | No servidor, gera mídia | geração de imagem | Guarda a mídia; o histórico fica só com o id |
| Client (dinâmica) | No sistema de quem chama | `get_order_status` | Para e devolve `requires_action` |

**Por quê:** as credenciais e os dados de quem chama nunca chegam ao servidor. Uma tool desconhecida vira um resultado de erro para o modelo, em vez de derrubar a run.

### 6. O cancelamento é cooperativo

Uma run em `queued` ou `requires_action` é cancelada na hora. Uma run em `in_progress` recebe uma flag, que o loop confere antes e depois de cada chamada ao modelo.

### 7. Virtual threads

As runs rodam em `Executors.newVirtualThreadPerTaskExecutor()`. Uma run passa a maior parte do tempo esperando o modelo, que é exatamente o caso para o qual as virtual threads foram feitas.

## Decisões de segurança

- **Chaves de API comparadas em tempo constante** (`MessageDigest.isEqual`), contra todas as chaves configuradas, sem parar na primeira que bate.
- **Fechado por padrão:** com `AGENT_API_KEYS` vazio, toda rota protegida responde 401.
- **Várias chaves ao mesmo tempo**, para trocar uma chave sem derrubar os clientes.
- **Tokens do Telegram criptografados com AES-256-GCM** (`AGENT_SECRETS_KEY`), com nonce aleatório e o id do canal como dado associado, então um token criptografado copiado para outro canal não descriptografa.
- **O playground nunca vê a chave da API:** o nginx acrescenta o header `Authorization` do lado do servidor. O servidor aceita as `AGENT_API_KEYS` e, local e no Compose, uma chave do playground que ele gera num arquivo que o proxy lê. Um playground em outro serviço envia uma das `AGENT_API_KEYS`, definida como `AGENT_PLAYGROUND_KEY` nos dois (veja [Chaves](../guide/configuration.pt-BR.md#chaves)).
- **PDFs enviados são tratados como hostis:** no máximo 100 páginas, 10 páginas escaneadas, threads próprias e limite de 30 s.
- **Erros:** falhas inesperadas chegam ao cliente como um `server_error` genérico; o stack trace fica no log.

## Limites conhecidos

| Limite | Impacto | Caminho possível |
| --- | --- | --- |
| Os locks ficam em memória | Só uma instância pode rodar | Advisory locks do Postgres ou `SELECT ... FOR UPDATE` |
| O histórico inteiro vai para o modelo | O custo cresce por conversa; threads longas podem estourar o contexto | Janela das últimas N mensagens, sem separar chamada e resultado de tool |
| Um só escopo de chave | Uma chave de cliente também administra assistants, canais e auditoria | Separar chaves de cliente e de admin |
| Sem rate limit nem teto de tokens | Um canal aberto pode ser usado para gastar créditos do modelo | Limite por contato e teto diário de tokens por canal |
| `tool_choice`, `truncation_strategy` e `parallel_tool_calls` aceitos, mas não aplicados | Documentado nas [diferenças do `/v1`](docs/guide/assistants-api.pt-BR.md) | — |