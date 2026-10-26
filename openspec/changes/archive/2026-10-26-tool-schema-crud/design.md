# Design

## Context

- O código de tools está espalhado em pacotes por camada: `entity/ToolDefinition`, `ToolParameters`, `ToolProperty`, `agent/tool/ToolConverter`, `repository/ToolRepository` (lê o classpath a cada chamada), `services/ToolRegistryService` e `controller/ToolController` (só `GET`). Nenhum outro código usa essas classes.
- `ToolConverter` só conhece tipos primitivos, dá NPE com `required` ausente e soma `required` duas vezes.
- A aplicação usa Jackson 3 (`tools.jackson`), e `ToolRepository` e `JokeDictionary` já criam um `ObjectMapper` próprio.
- Na 1.21, `dev.langchain4j.model.chat.request.json` tem `JsonObjectSchema`, `JsonStringSchema`, `JsonIntegerSchema`, `JsonNumberSchema`, `JsonBooleanSchema`, `JsonEnumSchema`, `JsonArraySchema`, `JsonNullSchema`, `JsonAnyOfSchema`, `JsonReferenceSchema` e `JsonRawSchema.from(String)`. `JsonObjectSchema.Builder` aceita `additionalProperties(Boolean)` e `definitions(...)`.
- Os testes sobem o contexto Spring várias vezes; hoje nenhum bean escreve em disco.

## Goals / Non-Goals

**Goals:**
- `parameters` guardado e devolvido byte a byte equivalente (mesmo JSON) ao que o cliente enviou.
- Conversão para o LangChain4j sem perda, testável sem Spring.
- Escrita em disco que nunca deixa o catálogo truncado.

**Non-Goals:**
- Executar tools dinâmicas ou entregar specs ao modelo de fato (feature 004 consome `ToolService.specifications()`).
- Validar o schema contra o meta-schema completo do JSON Schema.
- Ajuste de schema por provedor (Gemini, R-8).

## Decisions

### D1. Pacote `tools` substitui as classes atuais

O pacote `com.agentcore.tools` reúne `ToolDefinition` (record com `name`, `description`, `parameters` como `Map<String,Object>`, `strict`), `ToolKind`, `ToolView` (resposta com `kind`), `ToolRepository`, `ToolService`, `ToolController`, `SchemaValidator`, `SchemaConverter` e `SystemToolExecutor`. As 7 classes antigas são removidas.

*Alternativa:* manter a divisão por camada (`entity`, `repository`, `services`). Rejeitada porque o master spec (§7) organiza por domínio, e o pacote `llm` já segue esse padrão.

### D2. Schema guardado como `Map`, ordem preservada

`parameters` é desserializado como `LinkedHashMap`, com a ordem das chaves preservada, e serializado de volta sem transformação. Ausente vira `{"type":"object","properties":{}}`. Isso garante o cenário "devolve `parameters` idêntico".

### D3. `SchemaValidator` separado do `SchemaConverter`

O validador percorre o mapa recursivamente com um caminho (`parameters.properties.filters.items...`) e lança `ValidationException` com esse caminho. Ele cobre tipo raiz `object`, `type` conhecido (string ou lista com `null`), `properties` objeto, `enum` lista não vazia, `required` existente e `items` objeto. O conversor assume entrada válida, o que deixa cada um simples e testável sozinho.

### D4. Regras do `SchemaConverter`

| Entrada | Saída |
| --- | --- |
| `enum` presente | `JsonEnumSchema` |
| `string` / `integer` / `number` / `boolean` | `JsonStringSchema` / `JsonIntegerSchema` / `JsonNumberSchema` / `JsonBooleanSchema` |
| `array` | `JsonArraySchema` com `items` convertido |
| `object` | `JsonObjectSchema` com `properties`, `required` (vazio se ausente) e `additionalProperties` |
| `null` | `JsonNullSchema` |
| `type: ["x","null"]` | `JsonAnyOfSchema(x, null)` |
| `anyOf` | `JsonAnyOfSchema` dos ramos |
| `$ref`, `oneOf`, `allOf` ou tipo ausente | `JsonRawSchema.from(<fragmento JSON>)` |

A descrição é copiada em todos os níveis. `ToolService.specifications()` devolve `List<ToolSpecification>` com dinâmicas e system tools.

### D5. Escrita atômica e arquivo inválido

O `ToolRepository` guarda o catálogo em memória (`LinkedHashMap` protegido por `synchronized`) e a cada mudança faz o seguinte:

1. serializa para `tools.json.tmp` no mesmo diretório;
2. faz `Files.move(tmp, tools.json, ATOMIC_MOVE, REPLACE_EXISTING)`;
3. se o sistema de arquivos não suportar `ATOMIC_MOVE`, repete o `move` só com `REPLACE_EXISTING` e registra um WARN.

Se na subida o arquivo estiver ilegível, o repositório guarda essa condição. Na primeira escrita, renomeia o original para `tools.json.invalid-<epoch>` antes de gravar o novo. Se o arquivo não existir, copia o seed do classpath (`tools.json`) e grava.

*Alternativa:* recusar escritas enquanto o arquivo estiver inválido. Rejeitada porque bloquearia a API; o backup já preserva os dados.

### D6. System tools fixas no código

`SystemToolExecutor` declara as system tools (hoje só `get_current_datetime`, sem parâmetros) e executa por nome com um `Clock` injetável e `ZoneId` de `agent.timezone`. O `ToolService` impede que tools dinâmicas usem esses nomes e responde 409 em `PUT` e `DELETE` delas.

### D7. Propriedades e testes

`agent.data-dir` (padrão `./data`) e `agent.timezone` (padrão `America/Sao_Paulo`) entram no `application.properties`. Nos testes, `src/test/resources/config/application.properties` usa `agent.data-dir=build/test-data/default`. As classes que testam persistência usam um diretório temporário por classe, via `@DynamicPropertySource`. Um bean `Clock` (`Clock.systemUTC()`) é declarado numa nova `ToolsConfiguration`, para os testes poderem trocá-lo.

## Risks / Trade-offs

- [O seed muda: quem já tinha `data/tools.json` não recebe os mocks novos] → O seed só vale para arquivo ausente; o README explica como recomeçar apagando `data/tools.json`.
- [`JsonRawSchema` pode não ser aceito por todos os provedores] → Só é usado para construções raras; a validação já recusa tipos desconhecidos.
- [O Gemini pode recusar `anyOf` ou `additionalProperties` (R-8)] → Fora do escopo; o `SchemaConverter` é o ponto único para um ajuste futuro por adaptador.
- [Escrita síncrona em disco a cada mudança] → O volume de escrita é baixo (CRUD manual); `synchronized` evita escritas concorrentes.

## Migration Plan

Sem migração de dados: `data/tools.json` não existe em nenhum ambiente ainda. Rollback: reverter os commits; o arquivo gerado fica no formato do `ToolDefinition` novo.
