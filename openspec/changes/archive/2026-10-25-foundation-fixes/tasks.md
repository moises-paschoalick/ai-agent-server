# Tasks

## 1. Segredos fora do git

- [x] 1.1 Adicionar `.env` e `data/*.json` ao `.gitignore`; verificar com `git check-ignore .env data/tools.json` (deve imprimir os dois caminhos) e `git log --all --oneline -- .env` (deve sair vazio)

## 2. Base de testes

- [x] 2.1 Criar `src/test/resources/config/application.properties` (somado ao principal; `src/test/resources/application.properties` o substituiria) com `agent.llm.api-key=test-key` (design D7); verificar que `./gradlew test` passa com o `.env` renomeado temporariamente

## 3. Exceções de domínio e formato de erro

- [x] 3.1 Criar `errors/ApiException` e as subclasses `ValidationException`, `NotFoundException`, `ConflictException`, `LlmUpstreamException`, `LlmTimeoutException`, `LlmRateLimitException` com status/code da spec `error-handling`; verificar com teste unitário que cada subclasse expõe o status e o code esperados
- [x] 3.2 Criar `errors/SyncErrorAdvice` com handlers para `ApiException`, `ResponseStatusException`, `HttpMessageNotReadableException`, `MethodArgumentNotValidException`, `HttpRequestMethodNotSupportedException`, `NoResourceFoundException` e `Exception`, sempre com `Content-Type: application/json` (design D3); verificar com MockMvc os cenários de `error-handling` (JSON malformado 400, `PUT /threads` 405, rota inexistente com `Accept: text/html` 404 JSON, erro inesperado 500 sem stack trace)
- [x] 3.3 Adicionar `server.error.whitelabel.enabled=false` e `server.error.include-stacktrace=never` em `application.properties`; verificar que o teste de rota inexistente da 3.2 continua sem HTML
- [x] 3.4 Trocar o `ResponseStatusException` do `ChatController` por `ValidationException`; verificar com MockMvc que `POST /chat` sem `prompt` responde 400 `invalid_request`

## 4. Ids e ciclo de vida de threads

- [x] 4.1 Criar `common/Ids.newId(prefix)` com `SecureRandom` e alfabeto de 62 caracteres (design D5); verificar com teste unitário prefixo, tamanho 24, alfabeto e ausência de repetição em 10 000 ids
- [x] 4.2 Usar `Ids.newId("thread_")` em `MemoryService.createThread`; verificar com MockMvc que `POST /threads` devolve `conversation_id` casando `^thread_[A-Za-z0-9]{24}$`
- [x] 4.3 Fazer `getHistory`, `deleteThread` e `addMessage` lançarem `NotFoundException` para conversa inexistente e remover o `computeIfAbsent` (design D4); verificar com MockMvc: history de id desconhecido 404 `not_found`; `POST /chat` em conversa inexistente 404 e o id não aparece em `GET /threads`
- [x] 4.4 Corrigir o `@DeleteMapping` para `/{conversationId}` e trocar o `ResponseStatusException` por `NotFoundException`; verificar com MockMvc: DELETE existente 200 `{"message":"Thread deleted"}` seguido de history 404; DELETE inexistente 404
- [x] 4.5 Cobrir com MockMvc os cenários restantes da spec `sync-api` (ids distintos, thread criada aparece na listagem, histórico vazio de thread nova)

## 5. Limpeza

- [x] 5.1 Remover `AgentTools`, `AiAgentFactory`, `ModelController`, `SystemController`, `DynamicToolController`, `entity/ChatRequest`, `entity/ThreadResponse` (design D6); verificar com `./gradlew build` e com uma busca por esses nomes em `src/` sem resultado

## 6. Documentação

- [x] 6.1 Reescrever o `README.md`: Gradle, Java 21, Spring Boot 4.1.2, LangChain4j 1.21.0, variáveis do `.env` (`LLM_API_KEY`, `AGENT_LLM_BASE_URL`, `AGENT_LLM_MODEL`, `AGENT_LLM_TEMPERATURE`), `./gradlew bootRun`, endpoints atuais (`/threads`, `/chat`, `/tools`, `/ai/joke`) e formato de erro; verificar seguindo os passos do README numa cópia limpa e conferindo que `POST /threads` responde
- [x] 6.2 Acrescentar o code `method_not_allowed` (405) na tabela §14.1 de `docs/prds/agentcore-master-spec.md`; verificar que a tabela bate com a spec `error-handling`

## 7. Verificação integrada

- [x] 7.1 Rodar `./gradlew test` sem `.env` e sem rede e `openspec validate foundation-fixes --strict`; ambos devem passar

## Workflow follow-up

- Revisar e arquivar a change com `/opsx:archive` depois de aprovada, criando `openspec/specs/sync-api` e `openspec/specs/error-handling`.
