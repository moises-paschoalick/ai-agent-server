# 06. Portas padrão

- **Mudança:** [`default-ports`](../../openspec/changes/default-ports/proposal.md)
- **Origem:** [08-revision-adjusts-version-01.md](08-revision-adjusts-version-01.md)
- **Ordem sugerida:** 4ª, junto de `zero-config-secrets`
- **Depende de:** nenhuma

## Andamento

- [x] Proposta
- [ ] Specs, design e tasks (`/opsx:propose default-ports`)
- [ ] Implementação (`/opsx:apply default-ports`)
- [ ] Conferência dos itens abaixo
- [ ] Arquivamento (`/opsx:archive default-ports`)

## Itens do PRD

- [ ] trocar as portas do front e do backend, sem deixar a padrão

## Decisões

- [x] A troca entra como complemento de segurança, não como proteção: evita conflito de portas e reduz o ruído de bots simples, mas não resiste a uma varredura de todas as portas (2026-12-09, veja [`docs/security.md`](../security.pt-BR.md#complemento-portas-diferentes-das-padrão))

## Decisões em aberto

- [ ] Confirmar 3900 no front e 8900 no backend

## Como conferir

- [ ] Playground em 3900 e API em 8900, com e sem Docker
- [ ] Os containers continuam se falando em `backend:8080`
- [ ] `PORT`, `AGENT_PORT` e `FRONTEND_PORT` continuam valendo
- [ ] Documentação, exemplos e coleção da API não citam as portas locais antigas
