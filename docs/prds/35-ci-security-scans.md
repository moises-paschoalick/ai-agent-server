# 35. Verificações de segurança no CI

- **Mudança:** [`ci-security-scans`](../../openspec/changes/ci-security-scans/proposal.md)
- **Origem:** [`docs/security.md`](../security.pt-BR.md) e a [sequência combinada em 2026-12-26](../features/check-list.md), fase 2
- **Branch:** `feat/ci-security-scans`

## Problema

O projeto é público e guarda chaves de provedores, mas o CI só roda testes. Ninguém é avisado de uma falha no código, de uma biblioteca vulnerável ou de uma chave commitada.

## História

Como quem mantém o Agent Server, quero que cada pull request passe por verificações de segurança, para não depender de lembrar de fazer uma revisão.

## Andamento

- [x] Proposta, specs, design e tasks
- [ ] Implementação
- [ ] Triagem da primeira rodada
- [ ] Bloqueio ligado
- [ ] Arquivamento

## Fora do escopo

- Corrigir os achados do app (headers do nginx, senha padrão, chaves com escopo): mudança própria.
