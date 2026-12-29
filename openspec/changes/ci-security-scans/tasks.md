# Tasks

## 1. Supply chain do CI

- [x] 1.1 Fixar todas as `uses:` de `ci.yml` e `pages.yml` pelo SHA completo, com `# vX.Y.Z` em comentário. Conferir com `grep -nE 'uses: [^@]+@[0-9a-f]{40}' .github/workflows/*.yml`: todas as linhas `uses:` precisam aparecer
- [x] 1.2 Revisar as permissões de `ci.yml` e `pages.yml`: `contents: read` no topo e escrita só no job que publica o Pages. Conferir lendo os arquivos e com o CI verde na PR
- [x] 1.3 Fixar por digest os `FROM` de `backend/Dockerfile`, `frontend/Dockerfile` e `Dockerfile`, e a imagem do Postgres nos arquivos compose, mantendo a tag para leitura. Conferir com `docker build` das três imagens e `docker compose config`

## 2. Workflow de segurança

- [x] 2.1 Criar `.github/workflows/security.yml` com os gatilhos push, PR contra `main`, `schedule` semanal e `workflow_dispatch`, `contents: read` no topo e actions fixadas por SHA. Conferir com `actionlint` (ou com o workflow rodando na PR)
- [x] 2.2 Job CodeQL em matriz `java-kotlin` (`build-mode: none`) e `javascript-typescript`, consultas `security-extended`, com `security-events: write` só nele. Conferir os resultados das duas linguagens na aba Security da PR
- [ ] 2.3 Job de dependency submission do Gradle (`backend/` e `examples/java`), só em push na `main`, com `contents: write` só nele. Conferir depois do merge em Insights → Dependency graph: as bibliotecas Java transitivas aparecem
- [x] 2.4 Job Trivy: instalar uma versão fixa com checksum conferido, construir as três imagens sem push e rodar `image` (cada imagem), `fs frontend/`, `config .` e `fs --scanners secret .`, enviando SARIF por categoria. Conferir os quatro resultados na aba Security
- [x] 2.5 Criar `.trivyignore.yaml` (vazio, com um comentário explicando `id`, `statement` e `expired_at`) e apontar o Trivy para ele. Conferir com uma exceção de teste local já vencida: o Trivy volta a reportar o CVE
- [x] 2.6 Job DAST: subir o compose com `--wait`, `AGENT_API_KEYS` aleatória gerada no job e login desligado, rodar a baseline do ZAP no playground (3947) e o API scan no backend (8947) com `docs/collection/openapi.yaml` e o header de autenticação, subir os relatórios como artefato, `fail_action: false` e `timeout-minutes`. Conferir no relatório que endpoints protegidos responderam 2xx, e não só 401
- [ ] 2.7 Criar `.zap/rules.tsv` com os falsos positivos da primeira rodada, cada um com comentário. Conferir que o relatório seguinte não os traz mais

## 3. Triagem da primeira rodada

- [x] 3.1 Rodar o workflow na PR e listar os achados de CodeQL, Trivy (imagens, front, config, segredos) e ZAP. Conferir com a lista registrada na descrição da PR
- [x] 3.2 Corrigir o que tem correção simples (atualizar dependência ou imagem, ajustar Dockerfile) ou registrar em `.trivyignore.yaml` com motivo e validade de até 90 dias. Os achados de aplicação do ZAP viram itens no check-list para a change de correções. Conferir que o Trivy fica sem achados bloqueantes
- [x] 3.3 Ligar o bloqueio: `--exit-code 1` nas verificações do Trivy. Conferir com um commit de teste numa branch descartável, com uma dependência vulnerável conhecida: a verificação falha. Depois remover o commit. Conferido em 2026-12-29 rodando `trivy-scan.sh` localmente, sem branch: lodash 4.17.4, um token falso e uma exceção vencida saem com 1; o repositório sai com 0

## 4. Política e documentação

- [ ] 4.1 Criar `SECURITY.md` (EN) com versões suportadas, o canal privado (private vulnerability reporting do GitHub), o que incluir no relato e o prazo de resposta. Conferir que ele aparece em Security → Policy depois do merge
- [x] 4.2 Adicionar a seção "Automated checks" em `docs/security.md` e "Verificações automáticas" em `docs/security.pt-BR.md`: o que cada ferramenta cobre, o que bloqueia, como registrar uma exceção e onde ver os relatórios. Atualizar a frase de que as dependências Java não foram verificadas e o item de CI das prioridades. Conferir com `git grep -n "not been scanned" docs/` sem resultado
- [x] 4.3 Entrada no CHANGELOG [Unreleased] (Added: verificações de segurança no CI e SECURITY.md; Changed: actions fixadas por SHA e imagens por digest). Conferir lendo o arquivo
- [x] 4.4 Criar `docs/prds/35-ci-security-scans.md` e a linha da change em `docs/features/check-list.md`. Conferir que os links funcionam
- [x] 4.5 `openspec validate ci-security-scans --strict` passa

## 5. Configurações do GitHub (usuário)

- [ ] 5.1 Pedir ao usuário que ligue, em Settings → Code security: dependency graph, Dependabot alerts, secret scanning, push protection e private vulnerability reporting. Conferir com `gh api repos/{owner}/{repo} --jq .security_and_analysis`
- [ ] 5.2 Pedir ao usuário a regra de proteção da `main` com as verificações obrigatórias (testes do backend e do front, CodeQL das duas linguagens e Trivy). Conferir com `gh api repos/{owner}/{repo}/branches/main/protection` ou na interface

## Workflow follow-up

- Depois do merge: `/opsx:archive ci-security-scans` numa branch `chore/archive-ci-security-scans`.
- Change futura: corrigir os achados de aplicação (headers do nginx, senha padrão, `/playground/api-key` só com login, chaves com escopo) e depois ligar o bloqueio do ZAP.
