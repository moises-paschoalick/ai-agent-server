# Proposal

## Why

Hoje qualquer pessoa que alcance o servidor pode conversar com o modelo (gastando tokens), editar o catálogo de tools e trocar o prompt e o modelo globais. O deploy na Railway expõe isso publicamente, e o `/v1` (features 007 e 008) precisa nascer protegido. Decisões desta change: todas as rotas exigem API key, exceto um health aberto (Q-3); sem chaves configuradas a aplicação sobe, mas recusa as rotas protegidas (Q-8); a chave vai só em `Authorization: Bearer`. Ver `docs/features/006-seguranca.md` e o master spec, D-2 e D-12.

## What Changes

- **BREAKING**: toda rota passa a exigir `Authorization: Bearer <chave>`, com chaves de `agent.api-keys` (`AGENT_API_KEYS`, separadas por vírgula, independentes das chaves dos provedores de LLM). Sem chave válida → 401.
- Novo `GET /health` aberto, `{"status":"UP"}`, sem chamar o modelo. Requisições `OPTIONS` (preflight de CORS) também ficam abertas.
- 401 no formato síncrono `{"error":{"message","code":"invalid_api_key"}}`, e no formato /v1 `{"error":{"message","type","param","code"}}` para `/v1/**`.
- Chave mostrada mascarada em respostas e logs (5 primeiros + `***` + 3 últimos).
- Comparação de chave em tempo constante contra todas as chaves configuradas.
- API stateless: sem sessão HTTP, sem cookie, sem CSRF, sem a senha gerada pelo Spring Boot.
- Com `AGENT_API_KEYS` vazio: a aplicação sobe, loga WARN e responde 401 em todas as rotas protegidas. Isso substitui o fail-fast do RNF-07.

Fora desta change: usuários, papéis e escopos por chave; rate limit; configuração de CORS para outras origens.

## Capabilities

### New Capabilities

- `api-auth`: quais rotas exigem chave e quais ficam abertas, como a chave é enviada e validada, formatos do 401, mascaramento e o comportamento sem chaves configuradas.

### Modified Capabilities

Nenhum requisito muda. O `## Purpose` da `sync-api` ("sem autenticação") é corrigido diretamente na main spec, como manda o OpenSpec para Purpose.

## Impact

- Dependências: `spring-boot-starter-security`.
- Código: novo pacote `security` (`SecurityConfig`, `ApiKeyAuthFilter`, `ApiKeys`), `HealthController`; testes recebem o header por padrão via `MockMvcBuilderCustomizer`.
- Configuração: `agent.api-keys` (`AGENT_API_KEYS`).
- Clientes: o front-web, o Postman e os exemplos `curl` passam a enviar `Authorization: Bearer`.
- Docs: README, `.env.example`, master spec (D-12, Q-3, Q-8, RNF-07), feature 006 e checklist.
