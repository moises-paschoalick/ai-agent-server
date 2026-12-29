# 06. Portas padrão

- **Mudança:** [`default-ports`](../../openspec/changes/default-ports/proposal.md)
- **Origem:** [08-revision-adjusts-version-01.md](08-revision-adjusts-version-01.md)
- **Ordem sugerida:** 4ª, junto de `zero-config-secrets`
- **Depende de:** nenhuma

## Andamento

- [x] Proposta
- [x] Specs, design e tasks (`/opsx:propose default-ports`)
- [x] Implementação (`/opsx:apply default-ports`)
- [x] Conferência dos itens abaixo
- [x] Arquivamento (`/opsx:archive default-ports`), em 2026-12-26

## Itens do PRD

- [x] trocar as portas do front e do backend, sem deixar a padrão

## Decisões

- [x] Portas 3947 no front e 8947 no backend: começam com 39 e 89 e não terminam em 00, com o mesmo final para lembrar; nenhuma é padrão de ferramenta conhecida (2026-12-24)
- [x] O compose passa a publicar só em `127.0.0.1`, com `AGENT_BIND=0.0.0.0` para expor (risco R1 de [`docs/security.md`](../security.pt-BR.md), 2026-12-24)
- [x] A troca entra como complemento de segurança, não como proteção: evita conflito de portas e reduz o ruído de bots simples, mas não resiste a uma varredura de todas as portas (2026-12-09, veja [`docs/security.md`](../security.pt-BR.md#complemento-portas-diferentes-das-padrão))

## Como conferir

- [x] Playground em 3947 e API em 8947, com e sem Docker
- [x] Os containers continuam se falando em `backend:8080`
- [x] `PORT`, `AGENT_PORT` e `FRONTEND_PORT` continuam valendo
- [x] Documentação, exemplos e coleção da API não citam as portas locais antigas
