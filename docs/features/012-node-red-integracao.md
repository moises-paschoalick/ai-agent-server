# 012 — Node-RED 5 e integração por rede Docker

**Fase:** 9 · **Depende de:** 009, 011 · **Change OpenSpec sugerida:** `node-red-integration`
**Fonte:** `docs/prds/master-spec.md` §3 (D-18, D-19), §4 Fase 9, §15.5, §16 (CA-14), §18 (R-13)
**Status:** implementada em 2026-11-05 (falta o archive). O E2E passa no Node-RED 5.0.9; o CA-14 passou com orders e retry pela rede `agent-server-net`, com a OpenAI real. A pasta é `~/Desktop/DEV/node-red-local/`, porque `~/Desktop/DEV/node-red/` já é outro projeto (template do Node-RED para a Railway).

## Objetivo

Separar dois usos do Node-RED que hoje se confundem:

- **Teste (E2E):** continua no `docker-compose.e2e.yml`, descartável, com o LLM mock. Passa a usar o Node-RED 5.
- **Integração:** um Node-RED 5 de verdade, com flows e dados persistidos, rodando num projeto próprio fora deste repositório. Ele conversa com o backend e o front do Agent Server, que rodam em outros containers, por uma rede Docker compartilhada.

O projeto do Node-RED não conhece o Agent Server: só recebe a base URL, a chave e o nome da rede por variáveis. Assim o mesmo Node-RED pode apontar para a OpenAI ou para qualquer API compatível (o mesmo princípio do CA-01).

## Escopo

**Dentro:**
- `docker-compose.e2e.yml` com `nodered/node-red:5.0.9`;
- um compose de integração neste repositório, que sobe backend e frontend numa rede Docker com nome fixo, para outros projetos entrarem;
- a pasta do projeto Node-RED fora do repositório (`~/Desktop/DEV/node-red-local/`), só com `node-red-data/` e um README de instruções;
- documentação dos dois lados.

**Fora:**
- versionar a pasta do Node-RED neste repositório;
- o `node-red-mcp-server` e o MCP;
- flows de negócio reais;
- deploy do Node-RED na Railway.

## Situação atual

- **E2E:** `docker-compose.e2e.yml` usa `nodered/node-red:4.0.9`. A imagem 5.0.9 mantém o mesmo entrypoint e a variável `FLOWS`, e traz o mesmo `/data/flows.json` do root, sem permissão de escrita. Muda o Node (20 → 24).
- **Compose principal:** `docker-compose.yml` sobe `backend` e `frontend` na rede padrão do projeto. O nome dela depende da pasta (`ia-java-spring-langchain4j_default`), então outro projeto não tem como referenciá-la de forma estável.
- **`node-red-mcp-server`:** o projeto em `~/Desktop/DEV/node-red-mcp-server` sobe o Node-RED na porta 1899 e um `mcp-host` na porta **3000**, a mesma do front deste repositório. Ele não é usado aqui, mas os dois não rodam juntos sem trocar uma das portas (`FRONTEND_PORT`).

## Requisitos

| ID | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-N01 | E2E com Node-RED 5 | `docker-compose.e2e.yml` com `nodered/node-red:5.0.9`; o E2E passa (orders, weather, retry) |
| RF-N02 | Compose de integração | Um compose neste repositório sobe backend e frontend ligados a uma rede Docker de nome fixo (`agent-server-net`, configurável), sem mudar o compose principal; o backend é alcançável nessa rede como `backend:8080` |
| RF-N03 | Projeto Node-RED separado | `~/Desktop/DEV/node-red-local/` com `node-red-data/` (userDir persistido) e `README.md`; nenhum arquivo cita o Agent Server, este repositório ou caminhos dele |
| RF-N04 | Instruções de integração | O README do Node-RED explica como subir o Node-RED 5 na rede compartilhada, quais variáveis os flows leem (`ASSISTANTS_BASE_URL`, `ASSISTANTS_API_KEY`, `ASSISTANT_ID`), como persistir e fazer backup dos flows e como trocar o destino (outra API compatível) |
| RF-N05 | Documentação deste lado | README do monorepo com a seção de integração (subir o compose de integração, nome da rede, base URL `http://backend:8080/v1`, conflito de porta com o `mcp-host`) |

## Detalhes

**Rede compartilhada:**

```
 compose de integração (este repo)           projeto node-red (fora do repo)
 +-------------+   +--------------+          +--------------------------+
 | backend     |   | frontend     |          | node-red 5               |
 | :8080       |   | :80 → 3000   |          | :1880, /data = ./node-red-data |
 +------+------+   +------+-------+          +------------+-------------+
        |                 |                               |
        +-------- rede Docker "agent-server-net" ------------+
                 node-red chama http://backend:8080/v1 com Bearer <AGENT_API_KEYS>
```

O compose de integração cria a rede com nome fixo. O Node-RED entra nela como rede externa. A ordem de subida é: primeiro o Agent Server, depois o Node-RED.

**Pasta do Node-RED:** só instruções e o diretório de dados. O README pode trazer o `docker run` e um `docker-compose.yml` de exemplo para copiar. O `node-red-data/` é montado em `/data`; o container roda com uid 1000, o mesmo do usuário da máquina.

## Critérios de aceite globais cobertos

- **CA-14:** um flow no Node-RED 5 do projeto separado completa o ciclo C1–C8 contra o backend pela rede compartilhada, trocando só base URL, chave e `assistant_id`.

## Arquivos afetados

- **alterados:** `docker-compose.e2e.yml`, `README.md`, `e2e/README.md` (versão do Node-RED).
- **novos:** compose de integração (`docker-compose.integration.yml`).
- **fora do repositório:** `~/Desktop/DEV/node-red-local/README.md` e `~/Desktop/DEV/node-red-local/node-red-data/`.

## Riscos

- **R-13:** a pasta do Node-RED fica fora do repositório e do controle de versão; flows podem se perder → o README orienta versionar o `node-red-data/` (ou fazer backup do `flows.json`) e deixar `flows_cred.json` fora de qualquer git.
