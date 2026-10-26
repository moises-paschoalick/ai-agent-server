# Proposal

## Why

O `.env` com a chave do LLM não está no `.gitignore`: um `git add .` publicaria o segredo. Além disso, o contrato síncrono de threads tem bugs conhecidos (DELETE nunca casa, conversa inexistente devolve lista vazia, ids em UUID fora do formato `thread_`) e os erros saem no formato padrão do Spring (às vezes HTML). Todas as features seguintes (provedores, motor, /v1) assumem essa base limpa, por isso ela vem primeiro (Fase 1 de `docs/prds/agentcore-master-spec.md`, detalhada em `docs/features/001-fundacao.md`).

## What Changes

- `.gitignore` passa a ignorar `.env` e `data/*.json`.
- `DELETE /threads/{id}` funciona: 200 `{"message":"Thread deleted"}` ou 404.
- `GET /threads/{id}/history` com id desconhecido responde 404 em vez de `[]`; gravar mensagem numa conversa inexistente deixa de criá-la implicitamente.
- **BREAKING**: `POST /threads` passa a devolver ids `thread_` + 24 alfanuméricos (`SecureRandom`) em vez de UUID.
- **BREAKING**: `POST /chat` com conversa inexistente passa a responder 404 em vez de criar a conversa.
- Novo tratamento global de erros para as rotas síncronas: corpo `{"error":{"message","code"}}` para 400, 404, 405, 409, 429, 500, 502 e 504; página whitelabel desligada.
- Exceções de domínio (`ApiException` e subclasses) e classe `Ids`, reutilizadas pelas features seguintes.
- Remoção das classes vazias (`AgentTools`, `AiAgentFactory`, `ModelController`, `SystemController`, `DynamicToolController`, `ChatRequest`, `ThreadResponse`); serão recriadas nas features que as usam.
- README reescrito para Gradle, Spring Boot 4.1.2, LangChain4j 1.21.0 e as variáveis atuais.

Fora desta change: `V1ErrorAdvice` (feature 007), substituição do `MemoryService` pelo `ConversationStore` (feature 004), multi-provedor (feature 002).

## Capabilities

### New Capabilities

- `sync-api`: contrato síncrono consumido pelo front-web; nesta change cobre o ciclo de vida de threads (`/threads`) e a regra de conversa inexistente no `/chat`. As features 003 e 005 acrescentam `/tools`, `/chat` completo, `/tools/result`, `/system-prompt` e `/model`.
- `error-handling`: formato e mapeamento de status dos erros HTTP; nesta change cobre as rotas síncronas. A feature 007 acrescenta o formato /v1.

### Modified Capabilities

Nenhuma (não há specs em `openspec/specs/`).

## Impact

- Código: `.gitignore`, `controller/ThreadController.java`, `services/MemoryService.java`, `services/ChatService.java`, `controller/ChatController.java`, `application.properties`, `README.md`; novos `errors/*` e `common/Ids.java`; remoção de 7 classes vazias.
- API: ids de thread mudam de formato; 404 passa a existir em `/threads/{id}/history`, `DELETE /threads/{id}` e `/chat`; todos os erros síncronos passam a ser JSON.
- Dependências: nenhuma nova.
- `/ai/joke` permanece como está (é o único teste manual do LLM até a feature 002).
