# Tasks

## 1. Backend: rota da versão

- [x] 1.1 `build.gradle`: `springBoot.buildInfo()` (design D2). Verificar que `./gradlew bootJar` gera `META-INF/build-info.properties` com `build.version=0.1.0` e `build.time`
- [x] 1.2 Controller de `GET /version` com `version` e `built_at` (ISO 8601 UTC), `"dev"` e `null` sem `BuildProperties`, protegido pela chave (D3). Verificar com teste de API: 200 com chave e os dois campos, 401 sem chave, e `GET /health` ainda `{"status":"UP"}` sem chave
- [x] 1.3 Coleção da API (`docs/collection/generate.py`, e regenerar) com `GET /version`. Verificar que o OpenAPI gerado resolve e traz a rota com a chave

## 2. Compose

- [x] 2.1 `docker-compose.yml` com `pull_policy: build` no backend e no frontend (D1). Verificar com `docker compose config` e, com as imagens já construídas, que `docker compose up -d` sem `--build` reconstrói (e reaproveita o cache quando nada mudou)
- [x] 2.2 Guias de execução (`docs/guide/running`) e de deploy (`docs/deployment`), en e pt-BR: como ver a versão (menu, `GET /version` com a chave, log de início) e que o compose reconstrói a cada subida. Verificar rodando os comandos como escritos

## 3. Frontend: versão no menu

- [x] 3.1 `vite.config.ts` com `define` de `__APP_VERSION__` (do `package.json`) e `__APP_BUILT_AT__` (hora do build), declarações de tipo, e `apiService.getVersion` (D4). Verificar com `npm run typecheck` e teste Vitest da chamada a `/version`
- [x] 3.2 Funções puras `versionNotice(front, back)` e do texto da data, com testes Vitest: mesma versão com datas diferentes (sem aviso), versões diferentes (aviso), backend sem resposta (sem aviso), data ausente
- [x] 3.3 Rodapé do `AppMenu` com `Agent Server v<versão> · built <data>` e, quando `versionNotice` avisa, a versão e a data do backend em destaque com o aviso; busca a versão do backend ao abrir o menu pela primeira vez. Verificar com `npm run typecheck`, `npm run build` e no navegador com o login ligado e desligado
- [x] 3.4 Teste Vitest de sincronia que compara `version` do `package.json` com `version = '...'` do `backend/build.gradle` (D5). Verificar que passa e que falha ao mudar só um dos dois

## 4. Verificação

- [x] 4.1 Suíte do backend, `npm test`, `npm run typecheck`, `npm run build` e `openspec validate show-version --strict` sem erros
- [x] 4.2 Compose de verdade: `docker compose up -d` (sem `--build`) depois de mudar o código mostra a nova data no menu e em `GET /version`; subir de novo sem mudanças mantém a data

## Workflow follow-up

- Registrar no `CHANGELOG.md`, em `[Unreleased]`, na seção Added.
- Arquivar a change depois do merge e da conferência no navegador.
