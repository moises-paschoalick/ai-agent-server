# 009 — Testes de contrato, E2E e entrega

**Fase:** 7 · **Depende de:** 008 · **Change OpenSpec sugerida:** `contract-e2e-delivery`
**Fonte:** `docs/prds/agentcore-master-spec.md` §15.4, §15.5, §16, §17 (fase 7), RNF-14, RNF-16
**Status:** concluída (change `archive/2026-10-26-contract-e2e-delivery`) · Q-4: CI só com `./gradlew test`, E2E local com LLM mock · Q-5: 8080 ou `PORT` · contrato = objetos oficiais da OpenAI (campos faltantes com valores neutros) · CA-12 pendente de chaves da Anthropic e do Gemini

## Objetivo

Provar a compatibilidade com clientes reais da API de Assistants e deixar o projeto pronto para deploy: contrato validado campo a campo, E2E com Node-RED, container e README com guia de migração.

## Escopo

**Dentro:** fixtures de contrato, E2E Node-RED, Dockerfile, `docker-compose`, CI com `./gradlew test`, README final, smoke multi-provedor.

**Fora:** E2E no CI (Q-4), deploy automático.

## Requisitos

| ID | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-Q02 | Testes de contrato | Fixtures em `src/test/resources/contract/` (assistant, thread, message, run em cada status, list, error); validação de presença, tipo, prefixo e tamanho de ids, `arguments` como string |
| RF-Q03 | E2E com Node-RED | `docker-compose.e2e.yml` (backend + `nodered/node-red`); flows fictícios `orders-flow.json`, `weather-flow.json`, `retry-flow.json`; `setup.sh` cadastra os assistants mock e injeta os ids |
| RF-Q04 | Container | Dockerfile (bootJar, JRE 21) + `docker-compose`; compatível com Railway |
| RF-F05 (final) | README | Endpoints, diferenças conhecidas, variáveis, provedores suportados, instância única (RNF-14), guia de migração em 4 passos |

## Detalhes

**Guia de migração (CA-01):** cadastrar o assistant, trocar a base URL, trocar a variável da chave, trocar o `assistant_id`.

**Smoke multi-provedor (CA-12):** o mesmo assistant mock completa T-01 trocando só o `model` entre um provedor `openai-compatible`, `anthropic` e `gemini`. Manual, com chaves reais, fora do `./gradlew test`.

## Critérios de aceite globais cobertos

CA-01, CA-03, CA-08, CA-09 (`./gradlew test` sem rede; E2E com `docker compose -f docker-compose.e2e.yml up`), CA-12.

## Arquivos afetados

- novos: `src/test/resources/contract/*`, `ContractValidator`, `ContractTest`, `e2e/` (mock LLM, assistants, flows, scripts, `smoke-providers.sh`), `docker-compose.e2e.yml`, `Dockerfile`, `.dockerignore`, `docker-compose.yml`, `.github/workflows/ci.yml`
- alterados: views do `/v1` (campos da OpenAI com valores neutros), `application.properties` (`server.port=${PORT:8080}`), `README.md`

## Questões abertas

- [x] Q-4: CI só com `./gradlew test`; E2E local com LLM mock
- [x] Q-5: 8080, ou `PORT` da plataforma
