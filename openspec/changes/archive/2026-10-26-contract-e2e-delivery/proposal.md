# Proposal

## Why

O `/v1` está completo (007 e 008), mas a compatibilidade com clientes reais ainda é testada objeto a objeto, sem um contrato versionado. Também falta um jeito de rodar o servidor fora da IDE. Esta change fecha o projeto (fase 7 do master; `docs/features/009-testes-e-entrega.md`):

- prova, campo a campo, que as respostas têm o formato da OpenAI Assistants API;
- prova, com flows de Node-RED de verdade, que um cliente da OpenAI roda trocando só base URL, chave e `assistant_id` (CA-01);
- entrega o container para a Railway, um CI e o README final.

Decisões desta change:

- **Q-4:** o CI roda só `./gradlew test`; o E2E com Node-RED roda localmente, com um comando.
- **Q-5:** a porta é 8080, ou a `PORT` injetada pela plataforma.
- **LLM do E2E:** um mock OpenAI-compatible determinístico, sem chave e sem custo.
- **Contrato:** as fixtures seguem os objetos oficiais da OpenAI (v2). Os campos que faltam hoje entram nas respostas com valores neutros.

## What Changes

- **Testes de contrato** (`src/test/resources/contract/`): fixtures versionadas de assistant, assistant apagado, thread, thread apagada, message, run em cada status relevante, lista e erro do `/v1`. Cada resposta real é validada contra a fixture: mesmo conjunto de campos, tipo de cada campo, prefixo e tamanho dos ids, `function.arguments` como string JSON e `null` só onde é permitido.
- **Campos da OpenAI que faltavam**, com valores neutros:
  - `tool_resources` (`{}`) em assistant e thread;
  - `status`, `incomplete_details`, `completed_at` e `incomplete_at` em message;
  - `max_prompt_tokens`, `max_completion_tokens`, `truncation_strategy` e `response_format` em run.
- **E2E com Node-RED** (`e2e/`):
  - `docker-compose.e2e.yml` com:
    - o backend, a partir da imagem do `Dockerfile`;
    - um mock OpenAI-compatible;
    - um passo de setup, que cadastra os assistants fictícios;
    - o Node-RED, com os flows fictícios `orders-flow.json`, `weather-flow.json` e `retry-flow.json`;
    - um runner, que dispara os flows e falha se algum resultado divergir.
  - Os flows leem `ASSISTANTS_BASE_URL`, `ASSISTANTS_API_KEY` e `ASSISTANT_ID`.
  - O E2E roda com `docker compose -f docker-compose.e2e.yml up --build --exit-code-from e2e-runner`.
- **Container:** `Dockerfile` multi-stage (bootJar, JRE 21, usuário não-root, `data/` em volume, healthcheck em `/health`), `docker-compose.yml` para rodar localmente com o `.env`, e `server.port=${PORT:8080}` para a Railway.
- **CI:** GitHub Actions roda `./gradlew test` em push e pull request, sem chaves e sem rede para LLM.
- **README final:** guia de migração em 4 passos (cadastrar o assistant, trocar a base URL, trocar a variável da chave, trocar o `assistant_id`), diferenças conhecidas em relação à OpenAI, provedores suportados, instância única com estado em memória (RNF-14), Docker, Railway e o E2E.
- **Smoke multi-provedor manual (CA-12):** o mesmo assistant completa o ciclo de tool do cliente trocando só o `model` entre um provedor `openai-compatible`, `anthropic` e `gemini`, com chaves reais e fora do `./gradlew test`.

Fora desta change: o E2E no CI, deploy automático na Railway, persistência de threads e runs (Q-7), streaming e múltiplas instâncias.

## Capabilities

### New Capabilities

- `api-contract`: conformidade das respostas do `/v1` ao formato da OpenAI Assistants API, verificada contra fixtures versionadas.
- `delivery`: imagem de container, porta configurável pela plataforma, compose local e CI com os testes.
- `e2e-node-red`: suíte E2E que roda flows fictícios de Node-RED contra o backend em containers, com LLM mock.

### Modified Capabilities

- `v1-assistants`: o objeto assistant ganha `tool_resources` (`{}`).
- `v1-threads-messages`: a thread ganha `tool_resources` (`{}`); a mensagem ganha `status`, `incomplete_details`, `completed_at` e `incomplete_at`.
- `v1-runs`: novo requisito para os campos `max_prompt_tokens`, `max_completion_tokens`, `truncation_strategy` e `response_format`, com valores fixos.
- `v1-assistants` e `v1-threads-messages`: além dos objetos modificados, novos requisitos para `tool_resources` e para o status da mensagem.

## Impact

- **Código de produção:** `server.port=${PORT:8080}` e os campos novos em `AssistantView`, `ThreadView`, `MessageView` e `RunView`. São só adições: clientes atuais não quebram.
- **Testes:** `ContractTest` (MockMvc, LLM stub) com o validador de fixtures.
- **Novos arquivos:**
  - `Dockerfile`, `.dockerignore`, `docker-compose.yml`, `docker-compose.e2e.yml`;
  - `e2e/` (mock LLM, assistants fictícios, flows, script de setup, runner);
  - `.github/workflows/ci.yml`.
- **Dependências:** nenhuma nova no Gradle. As imagens Docker usadas são `eclipse-temurin:21` (JDK e JRE), `nodered/node-red` e `node`.
- **Docs:** README, feature 009, checklist e master (Q-4, Q-5, CA-01, CA-03, CA-09, CA-12).
