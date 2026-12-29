# Proposal

## Why

Nem a tela nem a API dizem qual versão está rodando: hoje ela só aparece no log de início do backend (`Starting AgentServerApplication v...`). E um `docker compose up -d` sem `--build` reaproveita a imagem que já existe: depois de um `git pull`, a instalação continua no código antigo sem nenhum aviso. Já aconteceu ao testar numa máquina da empresa: a tela antiga, sem login, e só deu para descobrir pelo comportamento.

## What Changes

- **Compose sempre reconstrói:** os serviços do backend e do frontend no `docker-compose.yml` passam a reconstruir a imagem a cada `docker compose up`, mesmo sem `--build`. Com o código igual, o cache do Docker deixa o build em segundos.
- **Rota `GET /version`:** responde a versão do backend (a do `build.gradle`, hoje `0.1.0`) e a data e hora do build, em UTC. Protegida pela chave, como as outras rotas: um visitante sem chave não descobre a versão.
- **`/health` não muda:** continua aberto e respondendo só `{"status":"UP"}`.
- **Menu do playground:** mostra a versão e a data do build do frontend, no fuso de quem abre a tela, no rodapé do menu (junto de **Settings**). Quando o backend responde outra versão, o menu mostra também a dele, com destaque: é o sinal de que um dos dois não foi reconstruído.
- **Versões em sincronia:** um teste falha quando a versão do `frontend/package.json` difere da do `backend/build.gradle`, para que um release não saia com as duas diferentes.

**Fora do escopo:** o commit ou um número de build (o build Docker não tem o `.git`, então teriam de ser passados no comando); checar se há versão mais nova no GitHub; mostrar a versão na página de login; versão em `/v1/*` ou nos headers das respostas.

## Capabilities

### New Capabilities

- `version-info`: a versão e a data do build, como o backend as informa (`GET /version`), e o compose que não deixa uma imagem antiga no ar.

### Modified Capabilities

- `web-frontend`: o menu mostra a versão e a data do build, e avisa quando frontend e backend diferem.

## Impact

- **Backend:** `build.gradle` (`springBoot.buildInfo`), um controller novo para `GET /version`. Sem migração e sem configuração nova.
- **Compose:** `pull_policy: build` no backend e no frontend do `docker-compose.yml`.
- **Frontend:** `vite.config.ts` embute a versão do `package.json` e a data do build; `AppMenu` mostra; `services/api.ts` com `getVersion`.
- **Docs:** guias de execução e de deploy (en e pt-BR) com como ver a versão (menu, `GET /version`, log de início) e o rebuild do compose; coleção da API (`generate.py`).
- **Testes:** API de `/version` com e sem chave; Vitest da comparação de versões, do formato da data e do teste de sincronia.
