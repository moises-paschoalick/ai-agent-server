# Proposal

## Why

Hoje o único Node-RED do projeto é o do E2E: descartável, com o LLM mock, na versão 4.0.9. Para usar o Agent Server de verdade a partir do Node-RED, é preciso um Node-RED persistente, com flows próprios, rodando ao lado do backend e do front. Esse Node-RED não deve depender deste repositório, porque deve poder apontar para a OpenAI ou para qualquer API compatível. O Node-RED 5 já está disponível (`nodered/node-red:5.0.9`). Ver `docs/features/012-node-red-integracao.md` e o master spec (D-18, D-19, Fase 9).

Decisões:
- **D-18:** o Node-RED de integração é um projeto separado (`~/Desktop/DEV/node-red-local/`, só `node-red-data/` e instruções), integrado por uma rede Docker de nome fixo.
- **D-19:** Node-RED 5, imagem oficial, sem MCP.

## What Changes

- **`docker-compose.e2e.yml`:** passa a usar `nodered/node-red:5.0.9`. O E2E continua sendo o ambiente de teste, com LLM mock.
- **Novo `docker-compose.integration.yml`:** complementa o `docker-compose.yml` e liga backend e frontend a uma rede Docker de nome fixo (`agent-server-net`, configurável por `AGENT_NETWORK`), para que outros projetos entrem nela e chamem `http://backend:8080`. O compose principal não muda.
- **Pasta fora do repositório** `~/Desktop/DEV/node-red-local/`: `node-red-data/` (userDir do Node-RED) e um `README.md` com as instruções:
  - subir o Node-RED 5 na rede compartilhada;
  - variáveis dos flows;
  - persistência e backup;
  - trocar o destino.

  Nada nela cita o Agent Server.
- **README do monorepo e `e2e/README.md`:** a seção de integração e a nova versão do Node-RED.

Fora desta change: o `node-red-mcp-server`/MCP, deploy do Node-RED, flows de negócio e versionar a pasta do Node-RED aqui.

## Capabilities

### New Capabilities

Nenhuma. O projeto Node-RED fica fora do repositório e não é comportamento deste sistema.

### Modified Capabilities

- `e2e-node-red`: o ambiente E2E roda no Node-RED 5.
- `delivery`: novo compose de integração, com rede Docker de nome fixo.

## Impact

- **Arquivos:** `docker-compose.e2e.yml`, novo `docker-compose.integration.yml`, `README.md` e `e2e/README.md`.
- **Fora do repositório:** `~/Desktop/DEV/node-red-local/`.
- **Código e imagens:** nenhum código de produção muda. A imagem nova é `nodered/node-red:5.0.9` (Node 24).
- **Portas:** o front usa a 3000, a mesma do `mcp-host` do `node-red-mcp-server`. A documentação indica `FRONTEND_PORT` para rodar os dois juntos.
