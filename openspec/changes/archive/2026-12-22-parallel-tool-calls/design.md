# Design

## Context

- `LlmGateway.prepare` monta `CallOptions` efetivas com `oneToolAtATime = options.oneToolAtATime() || !tools.isEmpty()`. Toda chamada com tools pede uma tool por vez, qualquer que seja a opção de quem chamou. A regra veio no commit `b3f2c37`, sem motivo registrado. Os provedores traduzem a opção:
  - `OpenAiCompatibleProviderFactory`: `.parallelToolCalls(oneToolAtATime ? FALSE : null)`;
  - `AnthropicProviderFactory`: `.disableParallelToolUse(oneToolAtATime ? TRUE : null)`;
  - Gemini não tem o controle.
- Quem chama passa `false` hoje: `RunWorker` e `ChatService` com `new CallOptions(t, topP, null, false)`, e os outros usos com `CallOptions.defaults()`.
- O motor já trata várias tool calls numa resposta (spec **Várias tools no mesmo turno**):
  - grava todas num turno;
  - roda as de sistema, internas e de fluxo em ordem;
  - junta as do cliente em `requires_action`; o `/chat` as entrega uma por resposta.
  
  O log da run mostra várias tools num passo.
- `Run.parallelToolCalls` já existe: `RunService.prepare` grava o do pedido ou `TRUE`, e `RunView` o devolve. Não tem efeito.
- `Assistant` é um record gravado como JSON (Postgres `body` ou `assistants.json`). Campos ausentes voltam `null`, sem migração.

## Goals / Non-Goals

**Goals:**
- Chamadas paralelas ligadas por padrão em todo uso do assistant, com uma opção por assistant e por run para desligar.
- O `parallel_tool_calls` da run com efeito, como na API da OpenAI.

**Non-Goals:**
- Executar tools ao mesmo tempo no servidor: fluxos e tools de sistema seguem em sequência, na ordem pedida (o motor e as execuções de fluxo continuam simples, e a ordem fica previsível no log).
- Controle para o Gemini.
- Uma opção global do `/chat` sem assistant (fica ligada).

## Decisions

### D1. O gateway respeita a opção de quem chama
`oneToolAtATime` efetivo = `options.oneToolAtATime() && !tools.isEmpty()`. Sem tools, nunca vai o parâmetro: a OpenAI recusa `parallel_tool_calls` sem tools. A lógica dos provedores não muda; com `false`, eles já mandam `null`, que é o padrão do provedor (paralelo).
- *Alternativa:* mandar `parallel_tool_calls: true` explícito. Não muda nada no comportamento, e alguns provedores compatíveis recusam o campo.

### D2. `Assistant.parallelToolCalls` (Boolean, null = true)
O campo é o último do record, e `Assistant.parallel()` devolve `!FALSE.equals(parallelToolCalls)`.
- O `AssistantService` lê com `bool(json, "parallel_tool_calls")`: booleano, `null`, ou 400 com `param`.
- Na criação, a ausência grava `null`; na atualização parcial, a ausência mantém o valor.
- `AssistantView` devolve `parallel_tool_calls` como `a.parallel()`, sempre booleano.
- Os 12 `new Assistant(...)` (4 no código, 8 em testes) ganham o argumento.

### D3. Quem decide o valor de cada execução
- **Run do `/v1`:** `RunService.prepare` usa `request.parallelToolCalls()` → `assistant.parallel()`. O `RunWorker` passa `oneToolAtATime = !Boolean.TRUE.equals(run.parallelToolCalls())`; `null`, em runs antigas, vale `true`.
- **Canais:** criam runs pelo `RunService` sem o campo, então herdam do assistant por D3.
- **`/chat`:** `ChatService.configFor` usa `!assistant.parallel()`; sem assistant, `false` (paralelo).
- **Run do playground:** grava `parallel_tool_calls` com o valor usado, em vez do `TRUE` fixo de hoje.
- **`/tools/result`:** usa o assistant do turno, como já faz para o resto da configuração.

### D4. Editor
Uma caixa de seleção **Parallel tool calls** na seção dos parâmetros do modelo, perto de temperatura e top_p, com uma linha de ajuda. O form guarda `parallelToolCalls: boolean`, `true` num novo, e envia sempre o valor.

## Risks / Trade-offs

- [Muda o padrão: modelos que antes pediam uma tool por resposta passam a pedir várias.] → O motor e as telas já tratam isso. Quem estranhar desliga no assistant. Fica no guia e no aviso da change.
- [Modelos pequenos erram mais com várias tools juntas, por exemplo repetindo a mesma tool ou passando argumentos trocados.] → A opção por assistant resolve. O limite de rodadas continua valendo.
- [Duas tools de fluxo na mesma resposta rodam em sequência, então o tempo é a soma.] → Ainda economiza uma chamada ao modelo por tool. Rodar em paralelo fica fora (Non-Goals).
- [Clientes do `/v1` que enviavam `parallel_tool_calls: false` sem efeito passam a ter uma tool por vez.] → É o comportamento da OpenAI, que é o contrato do `/v1`.
