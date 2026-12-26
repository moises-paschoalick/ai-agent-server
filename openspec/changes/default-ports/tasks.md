## 1. Backend

- [x] 1.1 `application.properties`: `server.port=${PORT:8947}`, com o comentário atualizado. `ServerPortDefaultTest` passa a esperar 8947. Conferir com `./gradlew test --tests '*ServerPort*'`.
- [x] 1.2 `backend/Dockerfile`: `ENV PORT=8080`, junto de `AGENT_DATA_DIR`. Conferir subindo a imagem sem `PORT`: `GET /health` responde 200 na 8080 de dentro e o healthcheck fica `healthy`.
- [x] 1.3 Conferir que a imagem única continua na 8080, sem mudança no `Dockerfile` da raiz: subir com `-p 127.0.0.1:3947:8080`, e `/health` e a página do playground devem abrir em `localhost:3947`.

## 2. Compose

- [x] 2.1 `docker-compose.yml`: publicar `${AGENT_BIND:-127.0.0.1}:${AGENT_PORT:-8947}:8080` e `${AGENT_BIND:-127.0.0.1}:${FRONTEND_PORT:-3947}:80`, com um comentário sobre `AGENT_BIND=0.0.0.0` e a senha. Conferir com `docker compose config`, que deve mostrar `host_ip: 127.0.0.1` e as portas novas.
- [x] 2.2 Subir o compose (`env -u FRONTEND_USER -u FRONTEND_PASSWORD docker compose up -d --build`). Conferir que:
  - `docker compose port frontend 80` mostra `127.0.0.1:3947`;
  - o login e `/api/tools` respondem 200 em `localhost:3947`;
  - `localhost:8947/health` responde 200;
  - o IP da máquina na rede não responde nas portas.
- [x] 2.3 Conferir os overrides: com `AGENT_BIND=0.0.0.0`, `docker compose config` mostra `host_ip: 0.0.0.0`; com `FRONTEND_PORT=3000 AGENT_PORT=8080`, mostra as portas antigas.
- [x] 2.4 `.env.example`: `AGENT_BIND` comentado, com o aviso de trocar a senha antes, e as portas citadas atualizadas.

## 3. Front

- [x] 3.1 `vite.config.ts`: `server.port: 3947` e `BACKEND_URL` padrão `http://localhost:8947`. `proxy/playgroundKey.ts` usa o mesmo padrão, e as URLs locais do `playgroundKey.test.ts` passam para 8947. Conferir com `npm test`, `npm run typecheck` e `npm run build`.
- [x] 3.2 Rodar o backend local (jar, sem `PORT`) e o `npm run dev`. Conferir que o playground abre em `localhost:3947` e que `/api/tools` responde 200 pelo proxy.

## 4. Scripts, exemplos e coleção

- [x] 4.1 `e2e/smoke-providers.sh` (`BASE_URL` padrão), `examples/python/*.py`, `examples/java` (`application.properties`, `AssistantsExample.java` e README) e `examples/node-red/README.md` (só o curl da máquina; `backend:8080` fica). Conferir com `git grep -nE "localhost:(3000|8080)" e2e examples`, que não deve achar nada.
- [x] 4.2 `docs/collection/generate.py` com o servidor local `http://localhost:8947`. Regenerar `openapi.yaml`, a coleção e `api-reference.md`. Conferir com o diff, que deve mostrar só as portas.
- [x] 4.3 `site/build.py` com `localhost:8947`, regenerar `site/docs/index.html` e trocar as portas em `site/index.html`. Conferir abrindo a página da API: o servidor "Local" aparece com 8947.

## 5. Documentação

- [x] 5.1 READMEs (EN e PT) e `frontend/README.md`: endereços locais e exemplos de `docker run` com `127.0.0.1:3947:8080` ou `127.0.0.1:8947:8080`.
- [x] 5.2 Guias (EN e PT): `running`, `configuration` (`AGENT_BIND`, `AGENT_PORT` e `FRONTEND_PORT` na tabela), `development`, `assistants-api` e `sync-api`. Também `docs/streaming-sse.md`, `docs/blog/clone-assistants-api-python*` e `docs/features/011-frontend.md`. Manter `backend:8080` onde é endereço interno.
- [x] 5.3 `docs/deployment.md` e `.pt-BR.md`:
  - `docker run` de servidor com o `127.0.0.1` explicado (proxy reverso na frente);
  - parágrafo sobre `AGENT_BIND=0.0.0.0` no compose;
  - nota de que a Railway não muda.
- [x] 5.4 `docs/security.md` e `.pt-BR.md`: a seção das portas diz que elas já mudaram, sem chamar isso de proteção; o item de P1 sobre `127.0.0.1` passa a ser o padrão do compose; os exemplos usam `localhost:3947`.
- [x] 5.5 `CHANGELOG.md` [Unreleased], com duas entradas breaking:
  - portas locais 3947/8947 (para manter as antigas: `FRONTEND_PORT=3000 AGENT_PORT=8080`);
  - compose só em `127.0.0.1` (`AGENT_BIND=0.0.0.0` para expor).
- [x] 5.6 `docs/prds/06-default-ports.md` (decisão das portas 3947/8947 confirmada e andamento) e a linha da `default-ports` no `docs/features/check-list.md`.
- [x] 5.7 Conferência final:
  - `git grep -nE "localhost:(3000|8080)|127\.0\.0\.1:(3000|8080)"` sem resultados fora do CHANGELOG, das changes arquivadas e dos exemplos de SSRF de `tool-flows`;
  - `./gradlew test` com o código de saída conferido;
  - testes do front passando;
  - `openspec validate default-ports --strict`.

## Workflow follow-up

- Commits por assunto e PR, depois do OK do usuário.
- Após o merge: `/opsx:archive default-ports` numa branch `chore/archive-default-ports`.
