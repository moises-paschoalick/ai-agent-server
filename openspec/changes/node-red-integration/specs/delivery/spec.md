# Spec Delta

## ADDED Requirements

### Requirement: Compose de integração
O repositório SHALL ter um compose de integração que, junto com o `docker-compose.yml`, sobe backend e frontend ligados a uma rede Docker de nome fixo (`agentcore-net` por padrão, trocável por `AGENTCORE_NETWORK`). Nessa rede, o backend responde como `backend:8080`. Outros projetos, como um Node-RED separado, entram na rede como externa e chamam a API pelo nome do serviço. O compose principal continua funcionando sozinho, sem a rede fixa.

#### Scenario: Container de outro projeto na rede
- **WHEN** o AgentCore sobe com o compose de integração e um container de outro projeto entra na rede `agentcore-net`
- **THEN** esse container recebe 200 em `GET http://backend:8080/health` e, com a chave, consegue chamar `http://backend:8080/v1/...`

#### Scenario: Compose principal inalterado
- **WHEN** o usuário roda só `docker compose up --build`
- **THEN** backend e frontend sobem como antes, sem depender da rede de integração
