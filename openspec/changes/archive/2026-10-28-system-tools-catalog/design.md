# Design

## Context

- O `SystemToolExecutor` tem uma lista fixa de definições e um `execute(name, args)` com `if` por nome. O `Clock` e o `agent.timezone` são injetados.
- O `AgentRunner.run` junta `config.tools()` com todas as definições de system tools. Na resposta do modelo, separa as chamadas em três casos: system (executa e grava), dinâmica (pendente para o cliente) ou desconhecida.
- O `RunConfig` tem `instructions`, `model`, `tools` e `options`. Quem monta é o `ChatService` (sync, que na 014 passa a usar o assistant da thread) e o `RunWorker` (`/v1`).
- O `AssistantService` valida as tools `function` com as regras do catálogo. O `ToolService` recusa criar uma tool dinâmica com nome de system tool.

## Goals / Non-Goals

**Goals:**
- Acrescentar uma system tool deve exigir só uma classe nova, sem mexer no motor.
- O modo `all` deve ser idêntico ao comportamento atual (todos os testes existentes verdes sem alteração de expectativa).

**Non-Goals:**
- System tools com efeito colateral ou acesso externo.
- Configurar quais tools existem por propriedade (o conjunto é fixo no código).

## Decisions

1. **Interface `SystemTool` e registro.**
   - `interface SystemTool { ToolDefinition definition(); String execute(String argumentsJson); }`, uma implementação por tool em `com.agentcore.tools.system`.
   - O `SystemToolExecutor` monta a lista no construtor `(Clock, agent.timezone)`, o mesmo de antes, e mantém a API atual (`definitions()`, `isSystem`, `execute`), ordenada pelo nome para a listagem ser estável. As tools não são beans: assim os testes que criam o executor não mudam, e acrescentar uma tool é uma linha na lista. (Implementado assim no apply; a primeira versão deste design previa um `@Component` por tool.)
   - O `get_current_datetime` vira `CurrentDateTimeTool`, sem mudar o resultado.
   - **Alternativa:** manter o `if` por nome. Rejeitada: três tools novas com parsing de argumentos deixariam a classe grande e difícil de testar.

2. **Seleção de system tools no `RunConfig`.**
   - Campo novo `SystemToolSelection systemTools`, com dois valores: `all()` ou `only(Set<String>)`. O padrão dos construtores atuais é `all()`, então os chamadores existentes não mudam.
   - O `AgentRunner` filtra as definições por `selection.allows(name)`; uma system tool fora da seleção cai no caso "desconhecida".
   - Quem monta o `RunConfig` decide a seleção, pelo `AssistantToolPolicy` (pacote `assistants`), que separa as tools do assistant em tools do cliente e seleção de system tools:
     - o `RunWorker` e o `ChatService` (mensagem com `assistant_id`) usam `mode == ALL ? all() : only(nomes declarados)`;
     - o `ChatService` sem `assistant_id` usa sempre `all()`.
   - Os nomes declarados são as tools `function` cujo nome `isSystem`, e essas são retiradas da lista de tools dinâmicas antes de virar `ToolSpecification`. Isso evita oferecer duas definições com o mesmo nome e impede que uma declaração gere `requires_action`.
   - **Alternativa:** o `AgentRunner` ler o modo e o assistant. Rejeitada: o motor não conhece assistant hoje e deve continuar assim.

3. **Propriedade `agent.tools.system-mode`.**
   - É um enum `SystemToolsMode { ALL, DECLARED }`, ligado por `@Value` com conversão case-insensitive (ou em `AgentLlmProperties`/um `@ConfigurationProperties` novo, seguindo o padrão de `ToolsConfiguration`).
   - Valor inválido falha na subida, com mensagem que cita a propriedade.
   - Env `AGENT_SYSTEM_TOOLS_MODE`, documentada no `.env.example`.

4. **Validação da declaração no assistant.** `AssistantService.parseTools` (agora método de instância, usado também pelo `RunService` para as `tools` da run): quando `function.name` é de system tool, pula a validação de schema, porque `parameters` é ignorado, e guarda a tool como veio. Sem `parameters`, ela fica `null`, em vez do schema vazio, para a ida e volta ficar igual ao que foi enviado.

5. **`calculate`: parser descendente recursivo próprio.**
   - Gramática: `expr := term (('+'|'-') term)*`, `term := unary (('*'|'/') unary)*`, `unary := ('-'|'+') unary | power`, `power := primary ('^' unary)?` (direita), `primary := number | ident '(' args ')' | '(' expr ')'`.
   - Usa `BigDecimal` com `MathContext.DECIMAL64`.
   - `^` com expoente inteiro usa `pow` exato; com expoente fracionário, ou `sqrt`, passa por `double`.
   - O resultado sai por `stripTrailingZeros().toPlainString()`.
   - Limites: 500 caracteres e profundidade de 50 parênteses, contra estouro de pilha.
   - **Alternativas rejeitadas:**
     - script engine/`eval`: risco de execução de código;
     - exp4j ou similar: dependência nova para algo pequeno, e trabalha em `double`, que erra `0.1+0.2`.

6. **`date_calc` e feriados.**
   - `BrazilHolidays.isHoliday(LocalDate)` cobre os 9 feriados fixos e a Sexta-feira Santa (Páscoa pelo algoritmo de Meeus/Jones/Butcher). Ela é testada contra datas conhecidas de 2025 a 2028.
   - `business_days`:
     - `add` anda dia a dia e conta só dias úteis, com limite de `|amount|` ≤ 3650;
     - `diff` conta os dias úteis em (`start`, `end`].
   - `months` em `diff` usa `ChronoUnit.MONTHS.between`.
   - Argumentos são lidos com o `JsonMapper` (Jackson 3) e as datas só no formato `YYYY-MM-DD`.

7. **`convert_timezone`.**
   - `datetime` é lido primeiro como `OffsetDateTime`; se falhar, como `LocalDateTime` em `from`.
   - O resultado usa `withZoneSameInstant(to)`, truncado em segundos e formatado com `ISO_OFFSET_DATE_TIME`, que escreve `Z` para UTC+0.

8. **Front.**
   - O `AssistantEditor` busca `GET /tools`, filtra `kind === 'system'` e mostra as caixas de seleção.
   - Os helpers em `mappers.ts` são `declaredSystemTools(toolsJson, systemNames)` e `toggleSystemTool(toolsJson, name, on)`, e operam sobre o texto JSON do campo tools, para manter uma única fonte de verdade no formulário.
   - A sidebar da 014 marca com cadeado as tools do assistant cujo nome é de system tool.

## Risks / Trade-offs

- **[R-16: trocar para `declared` remove `get_current_datetime` de assistants antigos]** → o padrão é `all`; o README orienta declarar a tool nos assistants e só depois trocar.
- **[`^` e `sqrt` via `double` perdem precisão]** → aceitável; o resultado é arredondado em 16 dígitos e documentado.
- **[Feriados mudam por lei, como o 20/11 em 2024]** → a lista fica num só lugar, com teste por ano. Feriados regionais ficam fora.
- **[Modelo chama `date_calc` com formato de data brasileiro]** → `Error:` cita o formato esperado e o modelo corrige na rodada seguinte; a descrição da tool traz um exemplo.

## Migration Plan

1. Deploy com o padrão `all`: nada muda para os clientes.
2. Para usar `declared`:
   - declarar as system tools desejadas em cada assistant (pelo editor ou por `POST /v1/assistants/{id}`);
   - trocar `AGENT_SYSTEM_TOOLS_MODE=declared` e reiniciar.
3. Rollback: voltar para `all`. As declarações continuam válidas e não atrapalham.
