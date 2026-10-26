# 006 — Segurança do /v1

**Fase:** 5 · **Depende de:** 001 · **Change OpenSpec sugerida:** `api-key-security`
**Fonte:** `docs/prds/agentcore-master-spec.md` §3 (D-2, D-12), §12.2, RNF-01, RNF-07
**Status:** concluída (change `archive/2026-10-26-api-key-security`) · Q-3: toda rota exige chave, exceto `GET /health` · Q-8: sem chaves sobe e responde 401

## Objetivo

Proteger todo o `/v1/**` e o health check `/ai/**` com chaves do próprio backend antes que o primeiro endpoint /v1 exista, para que os testes da feature 007 já nasçam com autenticação.

## Escopo

**Dentro:** `spring-boot-starter-security`, `SecurityConfig`, `ApiKeyAuthFilter`, entry point 401 no formato /v1, mascaramento de chave.

**Fora:** usuários, papéis, escopos por chave e CORS para outras origens.

## Requisitos

| ID | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-S01 | API key com Spring Security | `/v1/**` sem `Authorization: Bearer <chave>` válida → 401 no formato /v1 |
| RF-H04 | Proteger o health check | `/ai/**` sem chave válida → 401 `{"error":{"message","code":"invalid_api_key"}}` (formato síncrono); mesmas chaves de `agent.api-keys` |
| RF-S02 | Comparação em tempo constante | `MessageDigest.isEqual` sobre bytes UTF-8 contra **todas** as chaves de `agent.api-keys`, sem curto-circuito |
| RF-S03 | Stateless | Sem sessão HTTP, cookie ou CSRF; `GET /health` e `OPTIONS` com `permitAll`; demais rotas exigem chave |
| RF-S04 | Mascaramento | Chave do cliente em respostas e logs: 5 primeiros + `***` + 3 últimos (só `***` se curta) |

## Detalhes

Resposta 401:

```json
{"error":{"message":"Incorrect API key provided: sk-lo***xyz",
          "type":"invalid_request_error","param":null,"code":"invalid_api_key"}}
```

**Configuração:** `agent.api-keys=${AGENT_API_KEYS}`, separadas por `,`; chaves independentes das chaves de provedor de LLM.

**Sem chaves (Q-8):** `agent.api-keys` vazio não impede a subida: WARN no log e 401 em toda rota protegida.

## Arquivos afetados

- `build.gradle` (`spring-boot-starter-security`)
- novos: `security/SecurityConfig.java`, `security/ApiKeyAuthFilter.java`, entry point de erro

## Testes

- T-05: sem header, chave errada, chave certa.
- `/ai/joke` sem chave → 401 no formato síncrono; com chave → 200.
- Demais rotas síncronas continuam abertas.
- Chave mascarada no corpo e no log.
- Headers extras não interferem (CA-08).

## Questões abertas

- Q-3: respondida, toda rota exige chave, exceto `GET /health` e `OPTIONS`.
- Q-8: respondida, sem chaves a aplicação sobe e responde 401.
