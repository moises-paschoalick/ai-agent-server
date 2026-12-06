# Design

## Context

Ver proposal.md e `docs/features/012-node-red-integracao.md`.

- **E2E:** o `docker-compose.e2e.yml` roda `nodered/node-red:4.0.9`. O entrypoint do serviço roda o setup, junta os flows em `/data/e2e-flows.json` (`FLOWS=e2e-flows.json`, porque a imagem traz um `/data/flows.json` do root, sem permissão de escrita) e chama `./entrypoint.sh`.
- **Node-RED 5.0.9:** inspecionei a imagem. Ela mantém o mesmo `entrypoint.sh`, a variável `FLOWS`, o usuário uid 1000 e o `wget`, e traz o mesmo `/data/flows.json` do root. Muda o Node, de 20 para 24.
- **Compose principal:** `docker-compose.yml` usa a rede padrão do projeto, cujo nome depende da pasta (`<pasta>_default`).
- **Máquina do usuário:** tem o `node-red-mcp-server` (Node-RED na 1899 e `mcp-host` na 3000). Ele não é usado, mas a porta 3000 conflita com o front.

## Goals / Non-Goals

**Goals:**
- O E2E roda no Node-RED 5 sem mudar os flows.
- Agent Server e Node-RED sobem e caem de forma independente, cada um no seu compose ou container, e se encontram por nome numa rede Docker.
- A pasta do Node-RED é autossuficiente: com o README, alguém sobe o Node-RED sem abrir este repositório.

**Non-Goals:**
- Sincronizar flows entre o E2E e a integração.
- Versionar a pasta do Node-RED, ou criar git nela. O README só recomenda.
- MCP e deploy na Railway do Node-RED.

## Decisions

### D1. E2E: só a tag da imagem

`image: nodered/node-red:5.0.9` no serviço `node-red` do `docker-compose.e2e.yml`. Entrypoint, `FLOWS`, healthcheck em `127.0.0.1` e scripts continuam como estão. O `e2e/README.md` e o design da 009 citam "4.0.9" só como texto; o README do E2E é atualizado.

- **Alternativa:** a tag `5` (flutuante). Uma versão nova poderia quebrar o E2E sem nenhuma mudança no repositório.

### D2. Rede externa de nome fixo, criada uma vez

O `docker-compose.integration.yml` é um override do principal:

```yaml
services:
  backend:
    networks: [default, integration]
  frontend:
    networks: [default, integration]
networks:
  integration:
    name: ${AGENT_NETWORK:-agent-server-net}
    external: true
```

**Uso:**

```bash
docker network create agent-server-net   # uma vez
docker compose -f docker-compose.yml -f docker-compose.integration.yml up --build
```

O Node-RED usa a mesma rede, também como externa. Nenhum dos lados é dono da rede, então um `down` de qualquer lado não tenta removê-la nem falha porque o outro ainda está conectado. O compose principal sozinho continua usando só a rede padrão.

O backend é alcançável como `backend` (nome do serviço), pelo alias que o Compose cria em cada rede do serviço.

- **Alternativa:** o compose do Agent Server cria a rede (`name:` sem `external`). Funciona até o primeiro `down` com o Node-RED conectado. Além disso, o Node-RED dependeria da ordem de subida.
- **Alternativa:** `network_mode: host` ou `host.docker.internal`. Depende do sistema operacional e expõe tudo no host.

### D3. Pasta do Node-RED: `node-red-data/` e README

A pasta é `~/Desktop/DEV/node-red-local/`, irmã dos outros projetos do usuário. `~/Desktop/DEV/node-red/` já existe como outro projeto (template do Node-RED para a Railway, com git próprio) e não é tocado: o nome `node-red-local` evita misturar os dois. Conteúdo:
- **`node-red-data/`:** vazio no início. É montado em `/data`; o Node-RED cria `settings.js`, `flows.json` e `flows_cred.json` na primeira subida. O uid 1000 do container é o mesmo do usuário da máquina, então não há problema de permissão.
- **`README.md`**, sem citar o Agent Server, com:
  1. o que é a pasta;
  2. pré-requisitos (Docker);
  3. criar a rede uma vez (`docker network create <rede>`);
  4. subir com `docker run` (rede, porta 1880, volume, variáveis);
  5. um `docker-compose.yml` de exemplo para quem preferir compose (no README, não como arquivo);
  6. as variáveis que os flows leem com `env.get` (`ASSISTANTS_BASE_URL`, `ASSISTANTS_API_KEY`, `ASSISTANT_ID`) e exemplos de destino (um serviço na mesma rede, como `http://<serviço>:8080/v1`, ou `https://api.openai.com/v1`);
  7. importar e exportar flows, backup;
  8. o que não versionar (`flows_cred.json`, `.config.*.json` com chaves, `node_modules/`) e a `credentialSecret`;
  9. parar, atualizar a versão e solução de problemas (porta 1880 ocupada, rede inexistente, permissão do volume).

Só instruções: nenhum script, compose ou flow como arquivo na pasta.

### D4. Verificação da integração (CA-14)

Os passos usam o README da pasta, num `node-red-data` temporário no scratchpad, para não sujar a pasta real:
1. Criar a rede e subir o Agent Server com o compose de integração. O backend usa a OpenAI e a chave de teste num override do scratchpad.
2. Subir o Node-RED 5 com o `docker run` do README.
3. Importar o `orders-flow.json` do E2E pela Admin API (`POST /flows`). É verificação, não conteúdo da pasta.
4. Cadastrar o assistant de orders no backend e passar o id ao Node-RED.
5. Disparar `POST /e2e/orders` e conferir `completed` com a resposta.

Também confirmar que um `down` do Agent Server não derruba o Node-RED, e que um `up` depois reconecta.

## Risks / Trade-offs

- [O usuário esquece de criar a rede] → O compose falha com "network agent-server-net declared as external, but could not be found". O README dos dois lados mostra o comando, e ele é idempotente com `|| true`.
- [Porta 3000 ocupada pelo `mcp-host` do outro projeto] → `FRONTEND_PORT=3001`, documentado.
- [Node 24 no Node-RED 5 quebrar algum nó nativo usado nos flows] → Os flows usam só nós do core, e o E2E na verificação confirma.
- [Flows fora do git (R-13)] → O README orienta `git init` na pasta, com o `.gitignore` sugerido, ou backup do `flows.json`.

## Migration Plan

Sem migração. Quem já roda o compose principal não muda nada; a integração é opcional. Rollback: reverter a tag do E2E e remover o compose de integração.
