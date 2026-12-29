# Design

## Context

- `ci.yml` roda os testes do backend e do front em todo push e PR. As actions são referenciadas por tag (`actions/checkout@v7`), e o workflow já declara `permissions: contents: read`.
- O Dependabot (`.github/dependabot.yml`) já atualiza npm, Gradle, imagens Docker, compose e actions. O Gradle não tem lockfile, então o GitHub não conhece as dependências Java transitivas e não gera alertas de CVE para elas.
- As imagens (`backend/Dockerfile`, `frontend/Dockerfile`, `Dockerfile` único) usam tags (`eclipse-temurin:25-jre`, `nginx:1.31-alpine`, `node:26-alpine`) e já rodam com `USER app` onde há backend.
- `docs/collection/openapi.yaml` descreve a API inteira e é gerado pelo repositório. O compose sobe backend, front e Postgres sem chave de provedor.
- O repositório é público: CodeQL, secret scanning e o grafo de dependências são gratuitos.

## Goals / Non-Goals

**Goals:**
- Toda PR passa por SAST, SCA, verificação de configuração, de segredos e DAST, sem conta em serviço externo.
- Bloquear só o que tem ação clara (CVE com correção, configuração grave, segredo), para o CI não virar ruído ignorado.
- Fechar o vetor de supply chain do próprio CI.

**Non-Goals:**
- Corrigir os achados de aplicação (headers, senha padrão, escopo das chaves): change própria.
- Teste de intrusão manual, fuzzing e verificação de licenças.
- Ligar o bloqueio do DAST nesta change.

## Decisions

### 1. Workflow separado: `security.yml`
As verificações ficam num workflow próprio, com gatilhos `push`, `pull_request` contra `main`, `schedule` semanal e `workflow_dispatch`. O `ci.yml` continua só com os testes. Assim, uma falha de segurança é identificada pelo nome da verificação, e a rodada semanal não roda os testes à toa.
*Alternativa:* jobs novos dentro do `ci.yml`. Mistura os assuntos, e o `schedule` rodaria tudo.

### 2. SAST: CodeQL
Linguagens `java-kotlin` e `javascript-typescript`, com o conjunto de consultas `security-extended`. O Java usa `build-mode: none`, que analisa sem compilar e evita duplicar o build do Gradle; se a cobertura sair baixa, passa para `autobuild`. Os resultados vão para o code scanning (SARIF), e a regra de proteção da `main` exige "sem alertas novos de severidade alta ou crítica".
*Alternativas:* Semgrep CE (regras mais fáceis de escrever, mas sem a análise de fluxo do CodeQL para Java no plano gratuito); SonarQube Cloud (forte em qualidade, mais fraco em segurança, e exige conta externa).

### 3. Dependências Java: dependency submission + Trivy na imagem
- `gradle/actions/dependency-submission` envia o grafo resolvido do Gradle ao GitHub, e o Dependabot passa a gerar alertas de CVE para Java, inclusive depois do merge.
- O Trivy verifica as imagens construídas no CI, o que cobre o jar dentro delas (bibliotecas Java) e os pacotes do sistema.
*Alternativa:* ligar o lockfile do Gradle para o Trivy ler o repositório. Funciona, mas cada atualização de dependência passaria a mexer no lockfile, e o envio do grafo já resolve.

### 4. Trivy: imagens, front, configuração e segredos
Um job constrói as três imagens (sem push) e roda:
- `trivy image` em cada uma: `--severity CRITICAL,HIGH --ignore-unfixed --exit-code 1`;
- `trivy fs frontend/` (lê o `package-lock.json`) com a mesma política;
- `trivy config .` (Dockerfiles e compose), falhando em HIGH e CRITICAL;
- `trivy fs --scanners secret .` em todo o repositório, falhando em qualquer achado.

Os resultados também sobem como SARIF para o code scanning, com categorias separadas. O Trivy é instalado por uma versão fixa com checksum conferido, em vez de baixar o binário mais recente.
*Alternativa:* gitleaks para segredos. Bom, mas seria mais uma ferramenta: o scanner de segredos do Trivy cobre os mesmos padrões, e o push protection do GitHub barra o push antes do CI.

### 5. Exceções: `.trivyignore.yaml`
Usa o formato YAML do Trivy, que aceita `id`, `statement` (o motivo) e `expired_at` por entrada. Uma entrada vencida deixa de valer sozinha. O canário do front (`ci-canary-key-do-not-ship`) não segue nenhum padrão de chave, então não deve precisar de exceção. Se precisar, entra com o motivo. No CodeQL, um alerta dispensado na interface do GitHub exige um motivo.

### 6. DAST: ZAP contra o compose
Um job sobe a stack com `docker compose up --build --wait` e define, só no runner:
- `AGENT_API_KEYS` com uma chave aleatória gerada no próprio job (nunca versionada);
- `FRONTEND_USER` vazio, para a baseline ver as páginas.

Depois roda:
- **baseline** (passiva) contra o playground (`http://localhost:3947`);
- **API scan** (ativa) contra o backend (`http://localhost:8947`), lendo `docs/collection/openapi.yaml`, com o header de autenticação injetado pela configuração do ZAP.

Os relatórios HTML e JSON sobem como artefato. Nesta change o job não falha a PR (`fail_action: false`). As regras ficam em `.zap/rules.tsv`, para marcar falsos positivos com comentário.
*Alternativas:* Nuclei (bom para CVEs conhecidos, fraco em app próprio); Burp Pro (pago e manual).

### 7. Fixar actions por SHA e imagens por digest
- Toda `uses:` vira `owner/repo@<sha40> # vX.Y.Z`, inclusive no `ci.yml` e no `pages.yml`. O Dependabot de `github-actions` atualiza o SHA e o comentário.
- `FROM imagem:tag@sha256:...` nos Dockerfiles e `image: ...@sha256:...` no compose. A tag fica para leitura e o digest manda. O Dependabot de `docker` e `docker-compose` atualiza os digests.
- Permissões: `contents: read` no topo do workflow. Só os jobs que enviam SARIF ganham `security-events: write`, e o de dependency submission ganha `contents: write`, exigido pela API do grafo.

### 8. Configurações do GitHub (dono do repositório)
Secret scanning, push protection, private vulnerability reporting, alertas do Dependabot e a regra de proteção da `main` (verificações obrigatórias: testes, CodeQL, Trivy) são configurações, não código. Ficam como tarefas para o usuário, com o caminho na interface. O `gh api` pode ligar parte delas, mas só com o pedido explícito do usuário.

## Risks / Trade-offs

- [A primeira rodada encontra CVEs já existentes e trava todas as PRs] → a primeira PR roda com o bloqueio desligado, cada achado é corrigido ou vira exceção com validade, e só então o `exit-code` passa a 1 (tarefa própria).
- [O DAST deixa as PRs bem mais lentas] → o job roda em paralelo com os outros, não bloqueia e tem tempo máximo (`timeout-minutes`). Se passar de ~15 minutos, a PR passa a rodar só a baseline, e o API scan ativo fica no semanal e no manual.
- [Falsos positivos do ZAP e do CodeQL viram ruído] → `.zap/rules.tsv` e dispensa com motivo no CodeQL. O bloqueio do ZAP só será ligado numa change futura.
- [Digest fixo atrasa correções de segurança da imagem base] → o Dependabot abre PRs semanais de digest, e o Trivy avisa se a imagem fixada tiver CVE com correção.
- [O `build-mode: none` do Java perde fluxos] → conferir a cobertura no primeiro resultado e passar para `autobuild` se for baixa.
- [Envio do grafo exige `contents: write`] → só nesse job, que roda só em push na `main` e não em PRs de forks.

## Migration Plan

Tudo numa PR, em commits separados e nesta ordem:
1. Fixar as actions existentes por SHA e as imagens por digest, sem mudar nenhum comportamento.
2. Subir o `security.yml` com todos os jobs, sem bloqueio.
3. Fazer a triagem da primeira rodada: corrigir ou registrar exceções.
4. Ligar o bloqueio (Trivy `exit-code 1`). Depois do merge, pedir ao usuário as configurações e as regras de proteção da `main`, que incluem os alertas altos do CodeQL.

Rollback: remover o `security.yml` ou desligar o bloqueio. Nada muda no app.
