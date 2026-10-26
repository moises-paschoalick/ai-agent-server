# 003 — Tools

**Fase:** 3 · **Depende de:** 001 · **Change OpenSpec sugerida:** `tool-schema-crud`
**Fonte:** `docs/prds/agentcore-master-spec.md` §4 (Fase 3), §8.3, §9.5, RNF-12, R-2, R-8

## Objetivo

Aceitar qualquer JSON Schema de tool, convertê-lo sem perdas para o LangChain4j, permitir CRUD com persistência segura e oferecer a primeira system tool.

## Escopo

**Dentro:** `ToolDefinition` genérica, `SchemaConverter`, `ToolRepository` em arquivo, `ToolService`, CRUD `/tools`, `SystemToolExecutor` com `obter_data_hora_atual`.

**Fora:** execução de tools pelo motor (feature 004), tools de assistants (feature 007).

## Requisitos

| ID | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-T01 | Schema JSON completo | `parameters` como `Map<String,Object>`; `SchemaConverter` cobre `enum`, `array`, objetos aninhados e `["string","null"]`; `get_weather` e `list_orders` convertem sem perda |
| RF-T02 | CRUD de tools dinâmicas | `GET/POST/PUT/DELETE /tools`; schema validado na criação (400); nome repetido → 409; nome de system tool → 409 |
| RF-T03 | Persistência atômica | `data/tools.json` com escrita em arquivo temporário + `Files.move(ATOMIC_MOVE, REPLACE_EXISTING)`; reinício preserva as tools; arquivo inválido no startup não é sobrescrito (log ERROR, inicia vazio) |
| RF-T04 | System tools | `obter_data_hora_atual()` devolve `ZonedDateTime.now(agent.timezone)` em `ISO_OFFSET_DATE_TIME` |

## Detalhes

**Conversão (`SchemaConverter`):**

| JSON Schema | LangChain4j |
| --- | --- |
| `string` / `string` + `enum` | `JsonStringSchema` / `JsonEnumSchema` |
| `integer`, `number`, `boolean` | `JsonIntegerSchema`, `JsonNumberSchema`, `JsonBooleanSchema` |
| `array` (`items`) | `JsonArraySchema` |
| `object` (`properties`, `required`, `additionalProperties`) | `JsonObjectSchema` |
| `["x","null"]` / `anyOf` com null | elemento nullable ou `JsonAnyOfSchema` |
| não suportado | `JsonRawSchema` do fragmento |

Descrição preservada em todos os níveis. `required` ausente = lista vazia (corrige o NPE do `ToolConverter` atual). `strict` é guardado; só o adaptador `openai-compatible` o usa.

**Seed:** o `tools.json` do classpath vira seed: copiado para `data/tools.json` só se o arquivo ainda não existir.

**Configuração:** `agent.data-dir` (padrão `./data`), `agent.timezone` (padrão `America/Sao_Paulo`).

## Arquivos afetados

- substitui `entity/ToolDefinition`, `ToolParameters`, `ToolProperty`, `agent/tool/ToolConverter`
- substitui `repository/ToolRepository`, `services/ToolRegistryService`, `controller/ToolController`
- novos: `tools/*`, `engine/SchemaConverter.java`, `engine/SystemToolExecutor.java`

## Testes

- Unitários do `SchemaConverter` com os mocks `orders-support`, `weather`, `flaky`.
- T-14: recria o contexto e `GET /tools` mantém os dados.
- Arquivo corrompido no startup: não sobrescrito, log ERROR.
- `obter_data_hora_atual` com `Clock` fixo.

## Riscos

- R-8: Gemini aceita um subconjunto menor de JSON Schema; se o spike da feature 002 falhar, o `SchemaConverter` ganha ajuste por adaptador.
