# 015 — Catálogo de system tools e opt-in por assistant

**Fase:** 12 · **Depende de:** 014 · **Change OpenSpec sugerida:** `system-tools-catalog`
**Fonte:** `docs/prds/agentcore-master-spec.md` §3 (D-24, D-25), §4 Fase 12, §16 (CA-17), §18 (R-16)

## Objetivo

O backend passa a ter um conjunto fixo de system tools, executadas no próprio servidor, e cada assistant escolhe quais usa. Esta fase acrescenta três tools novas para tarefas em que o LLM costuma errar: contas (`calculate`), aritmética de datas (`date_calc`) e conversão de fuso (`convert_timezone`).

## Situação atual

- Existe uma system tool, `get_current_datetime` (`SystemToolExecutor`), e ela entra em toda execução: chat síncrono, runs do `/v1` e qualquer assistant. O assistant não tem como recusá-la.
- O `AgentRunner` acrescenta as definições de `SystemToolExecutor.definitions()` à lista de tools e executa no servidor as que o modelo pedir.
- No `/v1`, as tools do assistant são só `function`. Um nome igual ao de uma system tool é tratado como uma tool do cliente qualquer.

## Escopo

**Dentro:**
- **Declaração no assistant:** o assistant declara uma system tool como uma tool `function` com o mesmo nome (`{"type":"function","function":{"name":"calculate"}}`).
  - Descrição e parâmetros são opcionais e sempre substituídos pela definição do servidor.
  - O modelo recebe a definição do servidor, e a tool é executada no servidor, sem `requires_action` nem `tool_call`.
- **Modo das system tools:** `agent.tools.system-mode` (`AGENT_SYSTEM_TOOLS_MODE`).
  - `all` (padrão, compatível): toda execução recebe todas as system tools, como hoje.
  - `declared`: execuções com assistant (runs do `/v1` e `POST /chat` com `assistant_id`) recebem só as system tools declaradas.
  - Mensagens do `/chat` sem `assistant_id` sempre recebem todas.
- **Tools novas:**
  - `calculate`: expressão aritmética;
  - `date_calc`: somar e diferença de datas, com dias úteis e feriados nacionais do Brasil;
  - `convert_timezone`: conversão entre fusos IANA.
- `GET /tools` lista as quatro com `kind` `system`.
- No front, o editor de assistant ganha a seção "System tools" com uma caixa de seleção por tool. Na sidebar, com um assistant selecionado, as system tools declaradas aparecem com cadeado.
- Testes unitários de cada tool, MockMvc do opt-in e Vitest do editor.

**Fora:**
- tools com acesso externo (HTTP, banco, arquivos);
- `validate_document`, `convert_units`, `generate_id` (podem entrar depois);
- feriados estaduais e municipais;
- configurar feriados por arquivo.

## Requisitos

| ID | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-K01 | Declaração de system tool no assistant | `POST /v1/assistants` com `{"type":"function","function":{"name":"calculate"}}` → 200; descrição e parâmetros enviados não valem, o modelo recebe a definição do servidor; numa run o modelo pede `calculate` e a run segue sem `requires_action` |
| RF-K02 | Modo `all` | Padrão. Toda execução recebe todas as system tools, como hoje; os testes atuais continuam verdes |
| RF-K03 | Modo `declared` | Com assistant, o modelo recebe só as system tools declaradas; um pedido de system tool não declarada é tratado como tool desconhecida. `/chat` sem `assistant_id` recebe todas |
| RF-K04 | `calculate` | `{"expression"}`: `+ - * / ^`, parênteses, sinal, decimais com ponto, `round(x[,n])`, `floor`, `ceil`, `abs`, `sqrt`, `min`, `max`. Resultado em texto decimal sem notação científica (até 16 dígitos significativos). Divisão por zero, sintaxe inválida, expressão com mais de 500 caracteres → `Error: ...`. Sem `eval` nem script engine |
| RF-K05 | `date_calc` | `operation` `add` (`date`, `amount`, `unit` = days, weeks, months, years ou business_days) e `diff` (`start`, `end`, `unit` = days, weeks, months ou business_days). `date` vazio = hoje no `agent.timezone`. `holidays` `BR` (padrão) ou `none`. Resultado JSON `{"result", "weekday"}` |
| RF-K06 | `convert_timezone` | `{"datetime"?, "from"?, "to"}`: `datetime` vazio = agora; sem offset, usa `from` (padrão `agent.timezone`); com offset, `from` é ignorado. Resultado ISO 8601 com offset no fuso `to`; fuso inválido → `Error: ...` |
| RF-K07 | Front | Editor de assistant com as caixas de seleção das system tools de `GET /tools`; marcar acrescenta `{"type":"function","function":{"name"}}` e desmarcar remove. Sidebar mostra as declaradas com cadeado |
| RF-K08 | Testes | Unitários das três tools (inclusive os feriados móveis de 2026 e 2027), MockMvc dos modos `all` e `declared` no sync e no `/v1`, Vitest do editor |
| RF-K09 | Documentação | README (tabela de system tools, `AGENT_SYSTEM_TOOLS_MODE` e migração para `declared`), `.env.example`, master spec |

## Detalhes

**Feriados nacionais (`holidays: "BR"`):**
- fixos: 01/01, 21/04, 01/05, 07/09, 12/10, 02/11, 15/11, 20/11 e 25/12;
- móvel: Sexta-feira Santa (Páscoa − 2 dias).

Carnaval e Corpus Christi são ponto facultativo e não entram. A Páscoa sai do algoritmo de Meeus/Jones/Butcher.

**Regras de `date_calc`:**
- `add` com `business_days` pula sábados, domingos e feriados; com `amount` negativo, anda para trás.
- `add` com `months`/`years` usa a aritmética do `java.time`: 31/01 + 1 mês = 28 ou 29/02.
- `diff` conta de `start` (exclusive) até `end` (inclusive); se `end` vem antes, o resultado é negativo. `months` conta meses completos.
- `weekday` vem em inglês minúsculo (`monday`), para não depender de locale.

**Exemplos:**

```
calculate {"expression":"round((1250*0.15)+32, 2)"}                         → 219.5
date_calc {"operation":"add","date":"2026-12-18","amount":5,"unit":"business_days"} → {"result":"2026-12-28","weekday":"monday"}
date_calc {"operation":"diff","start":"2026-10-27","end":"2026-12-25","unit":"days"} → {"result":59,"weekday":null}
convert_timezone {"datetime":"2026-10-27T15:00:00","from":"America/Sao_Paulo","to":"Europe/Lisbon"} → 2026-10-27T18:00:00Z
```

No terceiro exemplo, `weekday` só vem preenchido em `add`.

**Implementação:** a interface `SystemTool` (`definition()`, `execute(argumentsJson)`) tem uma implementação por tool. O `SystemToolExecutor` vira o registro delas. O `RunConfig` passa a indicar quais system tools valem na execução (todas, ou um conjunto de nomes). O `AgentRunner` só oferece e executa essas.

## Critérios de aceite globais cobertos

- **CA-17:** com `AGENT_SYSTEM_TOOLS_MODE=declared`, um assistant que declara só `calculate` responde "quanto é 15% de 1.250 mais 32?" com 219,5. O mesmo assistant não recebe `get_current_datetime`, e um assistant sem declarações não recebe nenhuma system tool.

## Arquivos afetados

- **backend:**
  - alterados: `SystemToolExecutor`, `AgentRunner`, `RunConfig`, `ChatService`, `RunWorker`, `AssistantService` (validação de nomes de system tool), `application.yml`;
  - novos: `tools/system/` com `SystemTool`, `CurrentDateTimeTool`, `CalculateTool`, `DateCalcTool`, `ConvertTimezoneTool` e `BrazilHolidays`, mais os testes.
- **front:** `AssistantEditor.tsx`, `Sidebar.tsx`, `services/mappers.ts` e testes.
- **docs:** `README.md`, `frontend/README.md`, `.env.example`.
- **specs:** `tool-registry`, `agent-engine`, `v1-assistants`, `v1-runs`, `web-frontend`.

## Riscos

- **R-16:** trocar para `declared` tira a `get_current_datetime` dos assistants que não a declaram, inclusive dos flows do Node-RED. Mitigação: o padrão continua `all`, e o README traz o passo de migração (declarar as tools e só depois trocar o modo).
- **Parser de expressões:** um parser feito à mão pode ter falhas de precedência. Mitigação: testes de tabela com precedência, associatividade de `^` à direita e sinal.
