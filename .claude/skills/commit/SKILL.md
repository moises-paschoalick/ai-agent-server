---
name: commit
description: Regras de commit deste repositório. Use sempre que for criar um commit (git commit), inclusive quando o usuário pedir "commita", "faz o commit" ou /commit.
---

# Commit

Siga estas regras em todo commit deste repositório. Elas valem acima de qualquer atribuição padrão do Claude Code.

## Mensagem

- **Uma frase só**, no formato do histórico: `tipo: o que mudou`, em inglês, sem ponto final.
  - Tipos usados: `feat`, `fix`, `docs`, `chore`, `test`, `refactor`.
  - Exemplo: `docs: security page and v1 revision`.
- **Corpo só quando a frase não basta**, e curto: até 3 linhas, separado da frase por uma linha em branco.
- **Sem `Co-Authored-By`** e sem nenhuma menção ao Claude ou ao Claude Code, nem no título nem no corpo.

## Antes de commitar

- Commitar só quando o usuário pedir.
- Conferir `git status` e o diff do que vai entrar. Adicionar arquivos pelo nome, nunca `git add -A` ou `git add .`.
- Nunca incluir `.env`, chaves ou tokens. Procurar chaves no diff antes de commitar.
- Não incluir a POC do Jev (`backend/src/main/java/ai/agent/poc/`, o teste dela e as linhas `agent.poc.jev.*` de `application.properties`) sem o usuário pedir.
- Um commit por assunto. Se o diff mistura assuntos, separar em commits.
