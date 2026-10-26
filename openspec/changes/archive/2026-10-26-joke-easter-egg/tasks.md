# Tasks

## 1. Dicionário

- [x] 1.1 Criar `src/main/resources/jokes/dictionary.json` com ≥ 20 adjetivos e ≥ 20 temas fictícios, sem duplicatas e sem nomes reais (design D1); verificar com `grep -i` que não há nome de pessoa, cliente ou empresa
- [x] 1.2 Criar o componente `JokeDictionary` que carrega o JSON no startup, valida o mínimo de 20 itens distintos por lista e sorteia com `ThreadLocalRandom`; verificar com teste unitário: tamanho mínimo, ausência de duplicatas, sorteio sempre dentro das listas e falha com dicionário curto

## 2. Endpoint

- [x] 2.1 Criar o `ChatModel` falso de teste (design D6), com resposta roteirizada, exceção configurável e captura do último `ChatRequest`; verificar que o contexto de teste sobe com ele como `@Primary`
- [x] 2.2 Reescrever o `PromptController`: `GET /ai/joke` e `POST /ai/joke` com body opcional, sorteio de termos ausentes ou em branco, `chat(ChatRequest)`, record `JokeResponse` com `latency_ms` e prompt "em português do Brasil" (design D2, D4, D5); verificar com MockMvc os cenários de sucesso da spec `llm-health-check` (GET, POST completo, termo em branco, body vazio) e que o prompt enviado contém os termos
- [x] 2.3 Validar o tamanho dos termos (> 100 caracteres → `ValidationException`); verificar com MockMvc: 400 `invalid_request` e o `ChatModel` falso não foi chamado
- [x] 2.4 Traduzir as exceções do LLM (design D3); verificar com MockMvc: `RateLimitException` → 429 `rate_limit_exceeded`, `TimeoutException` → 504 `timeout`, `AuthenticationException` → 502 `server_error` com corpo sem a chave

## 3. Documentação

- [x] 3.1 Remover `/ai/joke` da tabela de endpoints e da nota de status do `README.md` (D-14); verificar com `grep -n "ai/joke" README.md` sem resultado

## 4. Verificação integrada

- [x] 4.1 Rodar `./gradlew test` sem `.env` e offline, e `openspec validate joke-easter-egg --strict`; ambos devem passar
- [x] 4.2 Smoke manual com a chave real: `curl -s localhost:8080/ai/joke` devolve 200 com `joke`, `model` e `latency_ms`

## Workflow follow-up

- Arquivar com `/opsx:archive`, criando `openspec/specs/llm-health-check`.
- Marcar a feature 010 no `docs/features/check-list.md`.
- A proteção de `/ai/**` com API key (RF-H04) entra na change `api-key-security` (feature 006).
