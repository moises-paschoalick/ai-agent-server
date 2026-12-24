# Proposal

## Why

`AGENT_API_KEYS` e `AGENT_API_KEY` diferem por um S e confundem. A primeira é a lista de chaves dos programas que chamam a API; a segunda é a chave que o proxy do playground envia. Os exemplos de cliente ainda usam `AGENT_API_KEY` num terceiro sentido: a chave que o cliente envia.

Há também um ponto de segurança. O backend em produção, sozinho ou com o front em outro serviço, gera hoje um `playground.key` e aceita essa chave, embora nenhum front a leia. É uma chave válida que ninguém precisava ter.

Por fim, o `.env.example` tem 140 linhas e 47 variáveis, quase todas avançadas, e o guia de configuração já lista todas.

## What Changes

- **O backend deixa de aceitar uma chave por variável de playground.** Ele aceita as `AGENT_API_KEYS` e, só com a geração ligada, a chave que ele mesmo gera em arquivo.
- **`AGENT_PLAYGROUND_KEY` no backend é só um rótulo:** diz qual das `AGENT_API_KEYS` é a do playground, para as runs da tela irem para **Channels** › **Playground** e o Settings mostrar a chave. Fora da lista, é ignorada com aviso; nunca faz o backend aceitar uma chave a mais.
- **Nova `AGENT_PLAYGROUND_KEY_GENERATE`** (`true`/`false`), com o padrão conforme a forma de rodar:
  - `true` fora de container e no compose, para não exigir configuração;
  - `false` na imagem do backend e na imagem única, para que em produção só valham as chaves definidas.
- **BREAKING:** no front, `AGENT_API_KEY` passa a se chamar `AGENT_PLAYGROUND_KEY`, e o valor precisa ser uma das `AGENT_API_KEYS`.
  - O nome antigo é ignorado no backend e no front, com aviso no log que não mostra o valor.
  - Local e no compose ninguém percebe, porque a chave é gerada.
  - Front e backend em serviços separados (como dois serviços na Railway) precisam pôr uma chave só para o playground em `AGENT_API_KEYS` e a mesma em `AGENT_PLAYGROUND_KEY` no front.
- **Compose:** o playground usa sempre a chave gerada. `AGENT_PLAYGROUND_KEY` no `.env` ou no shell não é repassada ao front.
- **Exemplos de cliente:** curl, a coleção da API e o exemplo em Java passam a usar `API_KEY` para a chave que o cliente envia (uma das `AGENT_API_KEYS`), como o `smoke-providers.sh` já faz.
- **`.env.example` enxuto:**
  - no topo, as chaves dos provedores;
  - abaixo, só `AGENT_API_KEYS`, `FRONTEND_USER`, `FRONTEND_PASSWORD`, `AGENT_STORE`, `DATABASE_URL`, `AGENT_SECRETS_KEY` e `AGENT_LLM_DEFAULT`;
  - um link para o guia de configuração. As outras variáveis continuam funcionando.
- **Documentação das chaves:**
  - uma seção "Keys" no guia de configuração, com cada chave, quem a usa, se é gerada e quando defini-la;
  - `AGENT_SECRETS_KEY` descrita como a chave de todos os segredos guardados: hoje os tokens do Telegram; depois os de outros canais e as chaves de provedor definidas pela tela;
  - o guia de deploy na Railway com dois casos: só a API, e a API com o playground em outro serviço.

**Fora do escopo:**
- renomear `AGENT_API_KEYS` ou `AGENT_SECRETS_KEY`;
- mudar como as chaves são geradas, validadas ou cifradas;
- recomendar a imagem única no lugar de serviços separados.

## Capabilities

### New Capabilities

Nenhuma.

### Modified Capabilities
- `server-secrets`: a chave do playground aceita só vem do arquivo gerado, com a geração configurável; `AGENT_PLAYGROUND_KEY` no backend só marca qual das `AGENT_API_KEYS` é a do playground; o nome antigo só gera aviso.
- `api-auth`: a chave do playground aceita é só a gerada, quando a geração está ligada.
- `web-frontend`: o proxy e a imagem do front leem `AGENT_PLAYGROUND_KEY`, que precisa ser uma das `AGENT_API_KEYS`.
- `delivery`: o compose usa sempre a chave gerada, e o `.env.example` fica enxuto.

## Impact

- **Depende de:** `zero-config-secrets`, arquivada em 2026-12-10: os requisitos alterados aqui são os que ela criou.
- **Backend:** `ApiKeys` e `application.properties` (sai `agent.api-key`, entra `agent.playground-key.generate`), com os testes.
- **Imagens e compose:** `backend/Dockerfile` (`GENERATE=false`), `Dockerfile` da raiz (`GENERATE=false`), `docker/single/entrypoint.sh` e `nginx.conf.template`, `docker-compose.yml` (`GENERATE=true` no backend, sem repassar a chave ao front).
- **Front:** `frontend/proxy/playgroundKey.ts`, `vite.config.ts`, `frontend/docker/10-playground-key.envsh`, `nginx.conf.template` e `Dockerfile`.
- **CI:** o teste que procura a chave no `dist/`.
- **Documentação:** `.env.example`, READMEs, guias, deploy, segurança, `frontend/README.md`, `examples/`, coleção da API (`generate.py`) e as páginas de `docs/features` que citam a variável.
- **Railway (o deploy atual):**
  - no backend, acrescentar a chave do playground a `AGENT_API_KEYS` e remover `AGENT_API_KEY`;
  - no front, trocar `AGENT_API_KEY` por `AGENT_PLAYGROUND_KEY`.
