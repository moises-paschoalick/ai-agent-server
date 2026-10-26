# 001 — Fundação

**Fase:** 1 · **Depende de:** — · **Change OpenSpec sugerida:** `foundation-fixes`
**Fonte:** `docs/prds/agentcore-master-spec.md` §2, §4 (Fase 1), §14

## Objetivo

Deixar a base limpa e segura antes de qualquer funcionalidade nova: segredo fora do git, bugs conhecidos corrigidos, erros sempre em JSON e ids no formato do contrato.

## Escopo

**Dentro:** `.gitignore`, `ThreadController`, `MemoryService`, exceções de domínio, `SyncErrorAdvice` (hoje `ApiErrorAdvice`), classe `Ids`, limpeza de classes vazias, README.

**Fora:** formato de erro /v1 (feature 007), troca do `MemoryService` pelo `ConversationStore` (feature 004), novos endpoints.

## Requisitos

| ID | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-F01 | `.env` e `data/*.json` fora do controle de versão | `git check-ignore .env data/tools.json data/assistants.json` retorna os arquivos; nenhuma chave no histórico |
| RF-F02 | Corrigir `DELETE` de thread | `DELETE /threads/{id}` remove a conversa e responde 200 `{"message":"Thread deleted"}`; id desconhecido → 404 |
| RF-F03 | Conversa inexistente responde 404 | `GET /threads/{id}/history` com id desconhecido → 404 no formato síncrono; `addMessage` não cria conversa implicitamente |
| RF-F04 | Tratamento global de erros | Exceções de domínio + `SyncErrorAdvice` (renomeado `ApiErrorAdvice` na 007); JSON inválido → 400, validação → 400, método → 405, rota inexistente → 404, tudo em `{"error":{"message","code"}}`; whitelabel desligado |
| RF-F05 | README atualizado | Gradle, versões atuais, variáveis do `.env` e passos para rodar |
| RF-F06 | Limpeza de classes vazias | `AgentTools`, `AiAgentFactory`, `ModelController`, `SystemController`, `DynamicToolController`, `ChatRequest`, `ThreadResponse` removidas (serão recriadas nas features que as usam); `/ai/joke` mantido como health check (feature 010) |
| RF-F07 | Geração de ids | `Ids.newId("thread_")` gera prefixo + 24 alfanuméricos com `SecureRandom`; `POST /threads` devolve `thread_...` |

## Detalhes

**Exceções de domínio (`errors/`):**

| Exceção | HTTP | `code` |
| --- | --- | --- |
| `ValidationException` | 400 | `invalid_request` |
| `NotFoundException` | 404 | `not_found` |
| `ConflictException` | 409 | `conflict` |
| `LlmUpstreamException` | 502 | `server_error` |
| `LlmTimeoutException` | 504 | `timeout` |
| `LlmRateLimitException` | 429 | `rate_limit_exceeded` |
| qualquer outra | 500 | `server_error` |

`ApiException` é a base comum (status, type, code, param, message), já pronta para o formato /v1 da feature 007.

`application.properties`: `server.error.whitelabel.enabled=false`.

## Arquivos afetados

- `.gitignore`
- `controller/ThreadController.java`, `services/MemoryService.java`
- novos: `errors/*`, `common/Ids.java`
- removidos: classes vazias listadas em RF-F06
- `README.md`

## Testes

- MockMvc: DELETE existente/inexistente; history 404; JSON inválido 400; rota inexistente 404 JSON; método 405 JSON.
- Unitário: `Ids` (prefixo, tamanho 24, alfabeto).

## Decisões

- `/ai/joke` mantido como health check do LLM e easter egg (feature [010](010-joke-easter-egg.md)).
