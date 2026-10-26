# Design

## Context

- `ConversationStore` guarda `Map<String, List<StoredMessage>>`: não há `created_at` nem `metadata` por thread. `StoredMessage` não tem `metadata`. O `ThreadController` síncrono e o `ChatService` usam essa API.
- `SyncErrorAdvice` é global e sempre responde `{"error":{"message","code"}}`. `ApiException` já carrega `type`, `code` e `param`. O 401 do /v1 já sai no formato /v1 (entry point da 006).
- `ToolRepository` tem o padrão de persistência atômica (`.tmp` + `ATOMIC_MOVE`, backup de arquivo inválido); `SchemaValidator` valida nome e schema de tools; `ModelRouter.resolve` valida o `model`.
- A aplicação usa Jackson 3; Spring Boot mantém `FAIL_ON_UNKNOWN_PROPERTIES` desligado e serializa `null`.
- Todas as rotas exigem `Authorization: Bearer`; os testes MockMvc já mandam a chave por padrão.

## Goals / Non-Goals

**Goals:**
- Um cliente da OpenAI consegue cadastrar assistants a partir de um export e conversar via threads e mensagens, com objetos e erros no formato da OpenAI.
- O contrato síncrono não muda.
- Base pronta para as runs da 008 (assistant com tools próprias, mensagens com `assistant_id`/`run_id`).

**Non-Goals:**
- Runs, recusa de mensagem com run ativa, `POST /v1/threads/runs` (008).
- Files, vector stores, anexos, streaming.
- Refatorar o `ToolRepository` para o helper de arquivo novo (pode vir depois).

## Decisions

### D1. Pacotes

- `api.v1`: `AssistantsController`, `ThreadsController`, `MessagesController` e `dto/` (records em snake_case com `@JsonNaming(SnakeCaseStrategy)` do Jackson 3).
- `assistants`: `Assistant`, `AssistantTool`, `AssistantRepository`, `AssistantService`.
- `common`: `Page`/`ListQuery` (paginação), `MetadataRules` e `AtomicJsonFile` (escrita atômica reutilizável).

### D2. Thread com metadados

O `ConversationStore` passa a guardar `Conversation(id, createdAt, metadata, messages)`. A API atual continua (`create`, `messages`, `append`...) e ganha `create(metadata)`, `thread(id)` (snapshot com `createdAt` e `metadata`) e `setMetadata`. Conversas criadas pelo `/threads` síncrono ganham `createdAt` e `metadata` vazio, então aparecem normalmente no /v1 (Q-10).

### D3. `StoredMessage.metadata`

O record ganha `Map<String,String> metadata` (vazio por padrão, cópia imutável). As fábricas atuais mantêm a assinatura e há `withMetadata(...)` para o /v1. A ordem de inserção na lista é a ordem cronológica usada pela paginação, já que `createdAt` em segundos pode empatar.

### D4. Assistants

- `Assistant` é um record com os campos do objeto OpenAI. `tools` é `List<AssistantTool(type, function{name, description, parameters, strict})>` e `responseFormat` é `JsonNode` (guardado como veio).
- **Criação:** lê o corpo como `JsonNode`, ignora `id`/`object`/`created_at` e os campos desconhecidos, e valida:
  - `model` obrigatório e `ModelRouter.resolve`;
  - `temperature` entre 0 e 2, `top_p` entre 0 e 1;
  - `MetadataRules`.
- **Tools:**
  - `function` → `SchemaValidator.validateName` e `validateParameters`, com `parameters` ausente virando objeto vazio;
  - `retrieval` → descartada;
  - qualquer outro tipo → `Tool type '<tipo>' is not supported.`
- **Atualização parcial:** aplica só os campos presentes no `JsonNode` sobre o atual e revalida o resultado.
- **Erros de campo:** usam `ValidationException` com `param` preenchido (por exemplo `model`, `temperature`, `tools[0].function.parameters`).

### D5. Persistência dos assistants

O `AssistantRepository` mantém um `LinkedHashMap` em memória.

- Com `agent.assistants.persist=true` (padrão), grava `<agent.data-dir>/assistants.json` via `AtomicJsonFile`: escrita em `.tmp` + `ATOMIC_MOVE`, com fallback, e backup `.invalid-<epoch>` de arquivo ilegível na primeira escrita, como no catálogo de tools.
- Com `false`, não lê nem escreve arquivo.

A listagem é ordenada por criação: `createdAt` e depois a ordem de inserção.

### D6. Mensagens do /v1

- **Criação:** `role` só `user` ou `assistant`. `content` vira texto:
  - string → usa direto;
  - lista de partes `text` → une com `\n`;
  - parte de outro tipo → 400 `Content type '<tipo>' is not supported.`
  
  `attachments` não vazio → 400. A mensagem é gravada como `StoredMessage.user` ou `assistantText`, com `metadata`.
- **Exibição:** filtra `visible()`.
- **Mapeamento para o objeto OpenAI:** `MessageView.of(StoredMessage)`.

### D7. Paginação

`ListQuery(limit, order, after, before)` valida `limit` (1 a 100) e `order` (`asc`/`desc`). Para paginar, ordena a lista e aplica os cursores:

- `after` → itens depois do cursor;
- `before` → itens antes do cursor;
- por fim, corta em `limit`, com `has_more` indicando se sobrou algo.

Cursor desconhecido → 400 `No item found with id '<id>'.`

### D8. Um tratador de erros, formato pelo caminho

O `SyncErrorAdvice` vira `ApiErrorAdvice`. Todos os handlers montam o corpo com `ErrorBodies.forRequest(request, status, type, code, param, message)`:

- caminho começando com `/v1/` → inclui `type` (derivado do status quando a exceção não traz) e `param`;
- senão → só `message` e `code`.

O entry point do 401 continua com a própria montagem. O `SyncErrorAdviceTest` é renomeado e ganha os casos /v1.

### D9. Headers extras

Nada a fazer no código: o Spring ignora headers desconhecidos. Um teste com `OpenAI-Beta` e `OpenAI-Organization` garante o CA-08.

## Risks / Trade-offs

- [`ConversationStore` mudando de estrutura pode quebrar o síncrono] → API pública preservada; os testes do síncrono rodam sem alteração.
- [Assistant real com dados sensíveis gravado em disco] → `data/` é git-ignored; `AGENT_ASSISTANTS_PERSIST=false` para dados reais (D-4).
- [Duplicação da escrita atômica entre tools e assistants] → `AtomicJsonFile` novo; migrar o `ToolRepository` fica como melhoria futura, sem mudar comportamento agora.
- [Clientes que dependem de campos da OpenAI que não guardamos, como `tool_resources`] → Aceitos e ignorados, conforme D-3.

## Migration Plan

Nada a migrar. `data/assistants.json` é criado na primeira escrita. Rollback: reverter os commits; o arquivo pode ser apagado.
