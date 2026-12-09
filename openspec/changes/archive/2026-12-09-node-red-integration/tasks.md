# Tasks

## 1. E2E no Node-RED 5

- [x] 1.1 Trocar a imagem do serviço `node-red` do `docker-compose.e2e.yml` para `nodered/node-red:5.0.9` e atualizar o `e2e/README.md` (design D1); verificar com o E2E completo do zero (`down -v`, depois `up --build --exit-code-from e2e-runner` saindo com 0 e PASS em orders, weather e retry)

## 2. Integração por rede compartilhada

- [x] 2.1 Criar o `docker-compose.integration.yml` com a rede externa `${AGENT_NETWORK:-agent-server-net}` em backend e frontend (design D2); verificar com `docker compose config` e que `docker compose up` sem o override continua igual
- [x] 2.2 Criar `~/Desktop/DEV/node-red-local/` com `node-red-data/` vazio e o `README.md` de instruções (design D3); verificar que nenhum arquivo da pasta cita Agent Server, `agent-server`, este repositório ou caminhos dele (`grep -ri`), e seguir o README do zero
- [x] 2.3 Verificar a integração ponta a ponta (design D4): Node-RED 5 subido pelo README completa o ciclo de orders contra o backend pela rede (CA-14); um `down` do Agent Server não derruba o Node-RED e um novo `up` reconecta

## 3. Documentação

- [x] 3.1 Seção "Integration with Node-RED" no README do monorepo (rede, comando com o override, base URL `http://backend:8080/v1`, chave, `FRONTEND_PORT` quando a 3000 estiver ocupada); verificar os comandos contra o ambiente da 2.3 e os links
- [x] 3.2 Atualizar a feature 012 (status) e o checklist (RF-N, D-18, D-19, CA-14); verificar com o script de links

## 4. Verificação integrada

- [x] 4.1 Rodar `openspec validate node-red-integration --strict`, o E2E completo e `cd backend && ./gradlew test` offline (nada de código muda, mas confirma a base); todos devem passar

## Workflow follow-up

- Arquivar com `/opsx:archive`, atualizando `e2e-node-red` e `delivery`.
