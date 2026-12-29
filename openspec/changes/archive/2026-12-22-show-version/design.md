# Design

## Context

- A versão existe em dois lugares, mantidos à mão no release: `version = '0.1.0'` no `backend/build.gradle` e `"version": "0.1.0"` no `frontend/package.json`. Nenhum dos dois chega à tela ou à API; o backend só a escreve no log de início.
- `GET /health` (`HealthController`) é aberto e responde `{"status":"UP"}`; as specs `api-auth` e `delivery` dependem dessa resposta exata.
- No `docker-compose.yml`, backend e frontend têm `build:` e `image:` (`agent-server:local`, `agent-server-frontend:local`). Sem `--build`, o Compose só constrói quando a imagem não existe: uma imagem antiga é reaproveitada depois de um `git pull`.
- Os builds Docker não têm o `.git` (contextos `./backend` e `./frontend`; o `.dockerignore` da raiz exclui `.git/`), por isso o commit ou uma contagem de commits ficaram fora (proposal).
- O frontend fala com o backend por `/api/*` (proxy do nginx ou do Vite, que põe a chave do playground). Uma rota protegida nova já fica acessível pela tela sem mudar o proxy.
- O menu do canto superior esquerdo é o `AppMenu` (Settings e, com o login, Sign out), mostrado com o login ligado ou desligado.

## Goals / Non-Goals

**Goals:**
- Uma fonte única por lado: o backend lê a versão do `build.gradle`, o frontend a do `package.json`, sem uma terceira cópia.
- Nada a passar no comando nem no `.env`.

**Non-Goals:**
- Identificar o código exato (commit) de uma imagem.
- Atualização automática ou aviso de versão nova.

## Decisions

**D1. Compose com `pull_policy: build`.** Nos serviços `backend` e `frontend`. Com esse valor, o Compose constrói a imagem a cada `up`, como se tivesse `--build`, e nunca tenta baixá-la. Sem mudança no código, todas as camadas vêm do cache e o build termina em segundos; com mudança, só as camadas a partir do `COPY` do código são refeitas.
- *Alternativa:* só documentar o `--build`. Foi o que falhou na prática.
- *Alternativa:* `docker compose watch`. É para desenvolvimento, não para uma instalação que sobe e fica.
- O `postgres` não tem `build:` e não muda.

**D2. Versão e data do backend pelo `buildInfo` do Spring Boot.** `springBoot { buildInfo() }` gera o `META-INF/build-info.properties` com `build.version` e `build.time`, e o Spring expõe um `BuildProperties` (`getVersion()`, `getTime()`). O `time` fica: é a informação que se quer. O custo é a tarefa nunca estar em dia, o que faz o Gradle refazer o `build-info` e o jar a cada build local; no Docker, quando o código não muda, a camada do build vem do cache e a data fica a do build anterior, que é a correta.
- *Alternativa:* `getClass().getPackage().getImplementationVersion()`. Só existe dentro do jar (não no `bootRun` nem nos testes) e não traz a data.
- *Alternativa:* `spring-boot-starter-actuator` com o endpoint `info`. Traz uma dependência e um conjunto de rotas para expor dois campos.
- Sem o `BuildProperties` (uma IDE que não roda a tarefa), a rota responde `version` `"dev"` e `built_at` `null`.

**D3. `GET /version` protegido, `/health` intocado.** A versão ajuda quem ataca a escolher uma falha conhecida, e o `/health` é aberto. A tela usa a rota pelo proxy, que já tem a chave; quem opera tem o `curl` com a chave e o log de início. `built_at` sai em ISO 8601 UTC (`Instant`), para o cliente converter no fuso dele.
- *Alternativa:* incluir a versão no `/health`. Mais simples para o `curl`, mas expõe a versão sem chave e muda a resposta exata que duas specs fixam.

**D4. Frontend embute versão e data no build pelo Vite.** O `vite.config.ts` lê a versão do `package.json` e a hora do build (`new Date().toISOString()`) e os passa por `define` (`__APP_VERSION__`, `__APP_BUILT_AT__`), com as declarações de tipo. O `AppMenu` busca `GET /api/version` ao abrir pela primeira vez e guarda o resultado; uma falha não mostra erro.
- A data sai no fuso do navegador, sempre como `2026-12-22 15:40`: com o formato do idioma do navegador, 12/22 ou 22/12 dependeriam de quem abre a tela.
- A comparação fica numa função pura, `versionNotice(front, back)`, que compara só a versão: frontend e backend são construídos separadamente, e a hora dos dois nunca coincide.

**D5. Teste de sincronia no Vitest.** Um teste lê `../backend/build.gradle`, extrai `version = '...'` e compara com o `version` do `package.json`. Roda no `npm test` local e na CI, que têm o repositório inteiro; o build Docker do frontend não roda testes.

## Risks / Trade-offs

- [A data é a do relógio da máquina que construiu] → É o que responde "reconstruí depois do pull?"; gravada em UTC e mostrada no fuso de quem abre a tela, não depende do fuso do servidor.
- [Toda subida do compose passa pelo build] → Com o cache, leva segundos; a primeira subida, que já construía, não muda.
- [Duas instalações da mesma versão com códigos diferentes parecem iguais] → A data do build mostra qual é mais recente; o commit ficou fora de propósito (proposal).
- [Alguém troca a versão só num arquivo] → O teste de sincronia (D5) falha.

## Migration Plan

Sem migração de dados nem configuração nova. Quem já tem as imagens passa a vê-las reconstruídas na próxima subida. Para voltar atrás, reverter o commit: nada é gravado.
