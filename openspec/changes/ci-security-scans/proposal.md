# Proposal

## Why

O projeto é público e roda com chaves de provedores de LLM, mas o CI só roda testes. Nenhum passo procura falhas no código, CVEs nas dependências Java e nas imagens, segredos commitados ou problemas no app rodando. O próprio `docs/security.md` registra que "as dependências Java ainda não foram verificadas" e que nunca houve varredura. Além disso, as actions do CI são referenciadas por tag, que pode ser trocada por quem controla o repositório da action (ataque de supply chain). Queremos que a segurança seja verificada automaticamente desde agora, em toda pull request, e não só em revisões manuais.

## What Changes

- **SAST:** CodeQL analisa o backend (Java) e o frontend (TypeScript) em todo push e pull request contra `main`, além de uma rodada semanal. Os alertas aparecem na aba Security do GitHub e na pull request.
- **Dependências e imagens (SCA):**
  - o grafo de dependências do Gradle passa a ser enviado ao GitHub, para o Dependabot também alertar sobre CVEs nas bibliotecas Java (hoje só abre atualizações de versão);
  - o Trivy verifica as imagens construídas (sistema e jar dentro delas) e o `package-lock.json` do front.
- **Configuração:** o Trivy também verifica Dockerfiles e arquivos compose (usuário root, porta exposta, segredos em `ENV`, etc.).
- **Segredos:** varredura de segredos no repositório a cada push, além de ativar o secret scanning com push protection do GitHub (configuração do repositório).
- **DAST:** o ZAP sobe a stack do compose no CI e ataca o playground (baseline) e a API (a partir do `docs/collection/openapi.yaml`, autenticado). Roda em pull requests contra `main` e semanalmente, de início só como relatório.
- **Política de bloqueio:** a pull request falha em CVE CRITICAL ou HIGH que já tem correção, em configuração HIGH ou CRITICAL e em qualquer segredo encontrado. Exceções vão num arquivo de exceções versionado, cada uma com motivo e data de validade.
- **Supply chain do CI:**
  - todas as actions passam a ser fixadas pelo SHA do commit, com a versão em comentário (o Dependabot continua atualizando);
  - as imagens base dos Dockerfiles e a do compose são fixadas por digest;
  - cada job tem permissões mínimas.
- **Política de divulgação:** um `SECURITY.md` explica como reportar uma vulnerabilidade em privado (private vulnerability reporting do GitHub).
- **Docs:** `docs/security.md` (EN e PT) ganha uma seção sobre as verificações automáticas e a política de exceções.

Fora do escopo:
- corrigir os achados do relatório de segurança (headers do nginx, senha padrão, chaves com escopo); isso fica numa change própria, e o ZAP vai apontá-los;
- SonarQube e Snyk: CodeQL, Trivy e Dependabot cobrem o mesmo sem conta externa.

## Capabilities

### New Capabilities
- `security-scans`: verificações automáticas de segurança do repositório: análise do código, das dependências, das imagens, da configuração, dos segredos e do app rodando, a política de bloqueio e exceções, e a fixação das actions e imagens.

### Modified Capabilities
<!-- Nenhuma: o requisito "CI com os testes" de delivery continua igual; as verificações de segurança ficam num workflow próprio. -->

## Impact

- **CI:** novo workflow `.github/workflows/security.yml`; `ci.yml` e `pages.yml` com actions fixadas por SHA e permissões revistas. As pull requests ficam mais lentas (o DAST sobe a stack inteira).
- **Repositório:** `.trivyignore` (exceções), regras do ZAP, `SECURITY.md`. Configurações no GitHub que só o dono pode ligar: secret scanning, push protection, private vulnerability reporting e as regras de proteção da `main`.
- **Imagens:** `FROM` dos Dockerfiles e `image:` do compose passam a ter digest; o Dependabot atualiza os digests.
- **Primeira rodada:** pode encontrar CVEs e configurações já existentes. Cada um é corrigido ou entra nas exceções com motivo, antes de ligar o bloqueio.
- **Docs:** `docs/security.md` e `.pt-BR.md`, CHANGELOG.
