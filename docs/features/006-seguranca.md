# 006 — Segurança do /v1

**Fase:** 5 · **Depende de:** 001 · **Change OpenSpec sugerida:** `api-key-security`
**Fonte:** `docs/prds/agentcore-master-spec.md` §3 (D-2, D-12), §12.2, RNF-01, RNF-07

## Objetivo

Proteger todo o `/v1/**` e o health check `/ai/**` com chaves do próprio backend antes que o primeiro endpoint /v1 exista, para que os testes da feature 007 já nasçam com autenticação.

## Escopo

**Dentro:** `spring-boot-starter-security`, `SecurityConfig`, `ApiKeyAuthFilter`, entry point 401 no formato /v1, mascaramento de chave.

**Fora:** auth nas demais rotas síncronas (D-12, Q-3), usuários ou papéis.

## Requisitos

| ID | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-S01 | API key com Spring Security | `/v1/**` sem `Authorization: Bearer <chave>` válida → 401 no formato /v1 |
| RF-H04 | Proteger o health check | `/ai/**` sem chave válida → 401 `{"error":{"message","code":"invalid_api_key"}}` (formato síncrono); mesmas chaves de `agent.api-keys` |
| RF-S02 | Comparação em tempo constante | `MessageDigest.isEqual` sobre bytes UTF-8 contra **todas** as chaves de `agent.api-keys`, sem curto-circuito |
| RF-S03 | Stateless | Sem sessão HTTP e sem CSRF; rotas fora de `/v1` e `/ai` com `permitAll` |
| RF-S04 | Mascaramento | Chave do cliente em respostas e logs: 5 primeiros + `***` + 3 últimos (só `***` se curta) |

## Detalhes

Resposta 401:

```json
{"error":{"message":"Incorrect API key provided: sk-lo***xyz",
          "type":"invalid_request_error","param":null,"code":"invalid_api_key"}}
```

**Configuração:** `agent.api-keys=${AGENT_API_KEYS}`, separadas por `,`; chaves independentes das chaves de provedor de LLM.

**Fail-fast (RNF-07):** startup falha com `agent.api-keys` vazio. Ver Q-8 antes de implementar.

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

- Q-3: rotas fora de /v1 passam a exigir chave?
- Q-8: fail-fast com `agent.api-keys` vazio ou recusar tudo com WARN?
