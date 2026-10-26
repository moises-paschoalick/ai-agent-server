# Design

## Context

O `PromptController` (`/ai`) recebe o bean único `ChatModel` e chama `chatModel.chat(String)`, que devolve só o texto. Esse retorno não traz o nome do modelo. Exceções do LangChain4j (`dev.langchain4j.exception.RateLimitException`, `TimeoutException`, `AuthenticationException` etc.) não são tratadas e caem no handler genérico do `SyncErrorAdvice` como 500. O projeto já tem `ValidationException`, `LlmRateLimitException`, `LlmTimeoutException` e `LlmUpstreamException`, mapeadas para 400, 429, 504 e 502 (spec `error-handling`). Não há starter de Bean Validation. A feature 002 vai substituir o bean único por um registro de provedores; esta change precisa sobreviver a isso sem retrabalho grande.

## Goals / Non-Goals

**Goals:**
- Health check com zero configuração no cliente (`GET` sem body).
- Testes sem rede, com um `ChatModel` falso.

**Non-Goals:**
- Autenticação (feature 006).
- Mapeamento de exceções do LLM reutilizável pelo motor (feature 004 cria o dele).

## Decisions

### D1. Dicionário em JSON nos recursos, carregado uma vez

`src/main/resources/jokes/dictionary.json` com `{"adjectives":[...],"contents":[...]}`, lido no startup por um componente `JokeDictionary` com o `ObjectMapper` do Jackson 3, como o `ToolRepository` já faz. O componente valida o mínimo de 20 itens distintos por lista e falha o startup se não bater, para um dicionário quebrado não passar despercebido. O sorteio usa `ThreadLocalRandom`, porque não há requisito de segurança.

*Alternativas:* constantes Java (editar exige recompilar e polui o controller) ou `application.properties` (listas longas ficam ilegíveis).

### D2. `ChatModel.chat(ChatRequest)` para obter o modelo

A chamada passa a usar `chatModel.chat(ChatRequest)` com uma `UserMessage`, o que devolve `ChatResponse`. Daí saem `aiMessage().text()` (a piada) e `modelName()` (o modelo que respondeu). Se o provedor não informar o nome, o campo cai para o `agent.llm.model` configurado. `latency_ms` é medido com `System.nanoTime()` só em volta da chamada.

### D3. Tradução de exceções no próprio controller

`RateLimitException` → `LlmRateLimitException`; `TimeoutException` → `LlmTimeoutException`; qualquer outra exceção do modelo → `LlmUpstreamException` com mensagem fixa ("The language model call failed."), nunca a mensagem original, que pode conter detalhes do provedor. A tradução fica num método privado; quando o motor (004) criar a tradução central, o controller passa a usá-la.

### D4. Validação manual

`POST` usa `@RequestBody(required = false)`. Termos com mais de 100 caracteres geram `ValidationException` antes de chamar o modelo. Não vale trazer `spring-boot-starter-validation` só para dois campos.

### D5. Resposta como record snake_case

Record `JokeResponse(adjective, content, joke, model, latencyMs)` com `latency_ms` no JSON, via `@JsonProperty`, porque a aplicação não tem naming strategy global. O prompt passa a pedir "em português do Brasil" para corrigir o "Portugues" atual.

### D6. Testes com `ChatModel` falso

`@TestConfiguration` com um bean `@Primary` que implementa `ChatModel.doChat`, devolve uma resposta roteirizada ou lança a exceção configurada e guarda o último `ChatRequest` para asserts.

## Risks / Trade-offs

- [O cliente LLM refaz a chamada em caso de rate limit (`max-retries`) e o health check demora] → Aceitável. A latência medida mostra o custo real; o timeout é configurado na 002.
- [Cada chamada consome tokens] → O prompt é curto; quando a 006 chegar, a API key limita quem pode chamar.
- [Resposta deixa de ser texto puro] → Só há uso manual; registrado como **BREAKING** na proposal.
