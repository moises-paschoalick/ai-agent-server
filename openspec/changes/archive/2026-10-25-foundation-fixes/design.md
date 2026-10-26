# Design

## Context

Estado observado no código (ver proposal.md, seção Why):

- `ThreadController.delete` mapeia `/{conversationID}` mas lê `@PathVariable String conversationId`; o Spring não resolve a variável e a rota falha.
- `MemoryService.getHistory` usa `getOrDefault(..., new ArrayList<>())` e `addMessage` usa `computeIfAbsent`, então conversa inexistente nunca gera erro e é criada no primeiro `/chat`.
- `MemoryService.createThread` gera `UUID.randomUUID()`.
- `ChatController` e `ThreadController` lançam `ResponseStatusException`; não há `@RestControllerAdvice`, então o corpo do erro é o padrão do Spring Boot (JSON `timestamp/status/error/path` ou página whitelabel, conforme o `Accept`).
- Sete classes vazias; `entity/ChatRequest` tem o mesmo nome simples de `dev.langchain4j.model.chat.request.ChatRequest`, que o motor (feature 004) vai importar.
- `application.properties` exige `agent.llm.api-key=${LLM_API_KEY}` sem valor padrão; o `contextLoads()` só passa porque o `.env` local é importado.

Restrição: esta change não pode antecipar o `ConversationStore` (feature 004) nem o formato /v1 (feature 007), mas o que ela cria precisa ser reaproveitado por eles sem retrabalho.

## Goals / Non-Goals

**Goals:**
- Uma hierarquia de exceções de domínio que sirva aos dois formatos de erro (síncrono agora, /v1 depois).
- Nenhuma resposta de erro em HTML ou no formato padrão do Spring.
- Testes da change rodando sem rede e sem `.env`.

**Non-Goals:**
- Tornar `MemoryService` seguro para concorrência (as listas internas são `ArrayList`); isso vem com o `ConversationStore` da feature 004.
- Logs estruturados e observabilidade.

## Decisions

### D1. `ApiException` com status, type, code, param e message

Uma classe base (`errors/ApiException`) carrega todos os campos que algum dos dois formatos usa; subclasses fixam status e code (`ValidationException`, `NotFoundException`, `ConflictException`, `LlmUpstreamException`, `LlmTimeoutException`, `LlmRateLimitException`). O `SyncErrorAdvice` serializa só `message` e `code`; o futuro `V1ErrorAdvice` serializa também `type` e `param`.

*Alternativa:* exceções separadas por formato. Rejeitada: o mesmo serviço (ex.: "thread não existe") é chamado pelas duas camadas.

### D2. Advice global agora, escopo por pacote depois

O `SyncErrorAdvice` nasce global, sem `basePackages`, porque hoje não existe /v1 e ele também precisa tratar exceções lançadas fora de controllers (ex.: `NoResourceFoundException`). Quando o `V1ErrorAdvice` chegar, ele terá `basePackages = "com.agentcore.api.v1"` e precedência maior (`@Order`), e o 404 de rota decidirá o formato pelo prefixo `/v1`.

*Alternativa:* `ProblemDetail` (RFC 9457) nativo do Spring. Rejeitado: o contrato exige `{"error":{...}}`.

### D3. JSON mesmo com `Accept: text/html`

O advice devolve `ResponseEntity` com `Content-Type: application/json` explícito, o que faz o Spring ignorar a negociação pelo `Accept`. Somado a `server.error.whitelabel.enabled=false` e `server.error.include-stacktrace=never`, nenhum caminho devolve HTML. Os handlers cobrem `ApiException`, `ResponseStatusException` (mantém o status), `HttpMessageNotReadableException`, `MethodArgumentNotValidException`, `HttpRequestMethodNotSupportedException` (405, `method_not_allowed`), `NoResourceFoundException` e `Exception` (500 genérico, com log ERROR e stack trace só no log).

### D4. 404 na camada de serviço

`MemoryService.getHistory`, `deleteThread` e `addMessage` lançam `NotFoundException` quando a conversa não existe; `addMessage` deixa de usar `computeIfAbsent`. Os controllers não checam existência, só delegam. Como `ChatService.processPrompt` já chama `getHistory` antes de tudo, o `/chat` passa a responder 404 sem chamar o LLM.

*Alternativa:* `Optional` no serviço e 404 no controller. Rejeitada: a feature 004 move essa regra para o `ConversationStore`, que também será usado pelo /v1.

### D5. `Ids` com `SecureRandom` e alfabeto de 62 caracteres

`Ids.newId(String prefix)` concatena o prefixo com 24 caracteres de `[A-Za-z0-9]` sorteados por uma instância estática de `SecureRandom` (thread-safe). Não há migração: as conversas vivem só em memória.

### D6. Remoção das classes vazias

As sete classes são removidas, não implementadas: cada uma tem dono numa feature futura (`ModelController`/`SystemController` na 005, `AgentTools` vira `SystemToolExecutor` na 003, etc.). Remover também elimina o conflito de nome com o `ChatRequest` do LangChain4j. Antes de remover, confirmar por busca que nenhuma é referenciada.

### D7. Propriedades de teste

`src/test/resources/config/application.properties` define `agent.llm.api-key=test-key` (em `config/` ele é somado ao `application.properties` principal; na raiz do classpath de teste ele o substituiria e as demais propriedades `agent.llm.*` sumiriam), para que o contexto suba sem `.env` e sem rede (o builder do `OpenAiChatModel` não faz chamada HTTP).

## Risks / Trade-offs

- [Clientes que dependem de UUID no `conversation_id` ou da criação implícita no `/chat`] → Não há consumidor além do front-web em desenvolvimento; ids são opacos. Registrado como **BREAKING** na proposal.
- [Advice global captura erros que o futuro /v1 quer formatar diferente] → Documentado em D2; a feature 007 adiciona o advice com precedência e basePackages, e testes de contrato cobrem os dois formatos.
- [`ResponseStatusException` ainda usado em algum controller sai com code genérico] → Handler dedicado mapeia o status para o code da tabela; os lançamentos existentes são trocados por exceções de domínio.
- [Código `method_not_allowed` não consta da tabela do master spec] → Atualizar `docs/prds/agentcore-master-spec.md` §14.1 junto com esta change.

## Migration Plan

Sem dados persistidos: deploy direto. Rollback é reverter o commit. Antes do primeiro commit da change, confirmar com `git check-ignore .env` que o segredo não entra.
