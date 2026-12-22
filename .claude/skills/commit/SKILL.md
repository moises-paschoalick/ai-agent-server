---
name: commit
description: Regras de commit deste repositório. Use sempre que for criar um commit (git commit), inclusive quando o usuário pedir "commita", "faz o commit" ou /commit.
---

# Commit

Siga estas regras em todo commit deste repositório. Elas valem acima de qualquer atribuição padrão do Claude Code.

## Mensagem

- **Título de uma frase**, no formato do histórico: `tipo: o que mudou`, em inglês, sem ponto final, até uns 72 caracteres.
  - Tipos usados: `feat`, `fix`, `docs`, `chore`, `test`, `refactor`.
  - Exemplo: `docs: security page and v1 revision`.
- **Corpo sempre**, em inglês, separado do título por uma linha em branco: de 1 a 4 linhas (até uns 72 caracteres cada) com o **porquê** da mudança e o que o diff não mostra (o problema que resolve, uma decisão, um efeito que quem lê precisa saber). Não repetir o título nem listar os arquivos; o detalhe técnico e o plano de testes ficam no PR.
  - Exemplo:
    ```
    fix: login attempt limit reads the client address past trusted proxies only

    A client on a private network could dodge the limit by writing other
    addresses in X-Forwarded-For. Only AGENT_TRUSTED_PROXIES are skipped now.
    ```
- **Sem `Co-Authored-By`** e sem nenhuma menção ao Claude ou ao Claude Code, nem no título nem no corpo.

## Antes de commitar

- Commitar só quando o usuário pedir.
- Conferir `git status` e o diff do que vai entrar. Adicionar arquivos pelo nome, nunca `git add -A` ou `git add .`.
- Nunca incluir `.env`, chaves ou tokens. Procurar chaves no diff antes de commitar.
- Não incluir a POC do Jev (`backend/src/main/java/ai/agent/poc/`, o teste dela e as linhas `agent.poc.jev.*` de `application.properties`) sem o usuário pedir.
- Um commit por assunto. Se o diff mistura assuntos, separar em commits.
