## 1. Backend

- [ ] 1.1 Em `ApiKeys` e `application.properties`:
  - trocar `agent.api-key` por `agent.playground-key.generate=${AGENT_PLAYGROUND_KEY_GENERATE:true}`;
  - com `false`, não criar o arquivo e não aceitar a chave de um arquivo existente, com aviso;
  - avisar quando `AGENT_API_KEY` estiver no ambiente, sem o valor;
  - o aviso de nenhuma chave cita `AGENT_API_KEYS`.

  Atualizar `ApiKeysTest`, `PlaygroundKeyOnlyTest`, `NoApiKeysConfiguredTest` e a config de teste, cobrindo os cenários de `server-secrets` e `api-auth` (avisos com `ListAppender`).

## 2. Imagens e compose

- [ ] 2.1 `backend/Dockerfile` com `ENV AGENT_PLAYGROUND_KEY_GENERATE=false`. Conferir que a imagem sozinha, só com `AGENT_API_KEYS`, não cria `playground.key` e aceita só a lista
- [ ] 2.2 Imagem única:
  - `ENV AGENT_PLAYGROUND_KEY_GENERATE=false` no `Dockerfile` da raiz;
  - `entrypoint.sh` sem exportar `AGENT_API_KEY`;
  - `nginx.conf.template` com o nome novo.

  Conferir que a imagem sobe sem chaves, o playground funciona e `/data` não ganha `playground.key`.
- [ ] 2.3 `docker-compose.yml`: `AGENT_PLAYGROUND_KEY_GENERATE: "true"` no backend e `AGENT_PLAYGROUND_KEY: ""` no front, sem `AGENT_API_KEY`. Conferir `docker compose config` sem as variáveis no shell

## 3. Front

- [ ] 3.1 Trocar o nome em `playgroundKey.ts` (e teste), `vite.config.ts`, `10-playground-key.envsh` (com aviso para o nome antigo), `nginx.conf.template` e `Dockerfile`. Conferir com `npm test`, `npm run typecheck` e a imagem do front com o nome novo, com o antigo e sem nenhum
- [ ] 3.2 Renomear o canário da CI em `.github/workflows/ci.yml` (e na cópia em `public/`)

## 4. Documentação

- [ ] 4.1 Trocar `AGENT_API_KEY` por `API_KEY` nos exemplos de cliente: `docs/collection/generate.py` (e regenerar), `examples/java` e `examples/README.md`
- [ ] 4.2 Reescrever o `.env.example`: chaves dos provedores no topo, as 7 variáveis do design e o link para o guia. Conferir que toda variável removida está no guia de configuração
- [ ] 4.3 Seção "Keys" no guia de configuração (inglês e português), com a tabela das chaves e a descrição de `AGENT_SECRETS_KEY` como chave de todos os segredos guardados
- [ ] 4.4 Guia de deploy (inglês e português) com os casos da Railway: só a API, e a API com o playground em outro serviço (chave só para o playground em `AGENT_API_KEYS` e em `AGENT_PLAYGROUND_KEY`)
- [ ] 4.5 Trocar o nome nos READMEs, `docs/guide/running`, `docs/security.md`, `frontend/README.md` e `docs/features`. Conferir com `git grep -n 'AGENT_API_KEY\b'` que só sobram os avisos do nome antigo e o histórico (`openspec/changes/archive`, PRDs)

## 5. Conferência

- [ ] 5.1 Rodar `./gradlew test`, `npm test` e `openspec validate clearer-env --strict` sem erros
- [ ] 5.2 Rodar de verdade os cinco cenários:
  - local, só com a chave do provedor;
  - compose, inclusive com um `.env` antigo com `AGENT_API_KEY`;
  - backend sozinho, só com `AGENT_API_KEYS`;
  - front e backend em containers separados, sem volume em comum, com a chave do playground na lista;
  - imagem única.
- [ ] 5.3 Atualizar o deploy na Railway conforme o guia e conferir o playground e um programa cliente
