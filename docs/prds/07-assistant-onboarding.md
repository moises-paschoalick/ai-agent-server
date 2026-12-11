# 07. Onboarding de assistants

- **Mudança:** [`assistant-onboarding`](../../openspec/changes/assistant-onboarding/proposal.md)
- **Origem:** [08-revision-adjusts-version-01.md](08-revision-adjusts-version-01.md)
- **Ordem sugerida:** 6ª
- **Depende de:** [provider-keys-in-ui](05-provider-keys-in-ui.md) e [playground-polish](02-playground-polish.md)

## Andamento

- [x] Proposta
- [ ] Specs, design e tasks (`/opsx:propose assistant-onboarding`)
- [ ] Implementação (`/opsx:apply assistant-onboarding`)
- [ ] Conferência dos itens abaixo
- [ ] Arquivamento (`/opsx:archive assistant-onboarding`)

## Itens do PRD

- [ ] onboarding com IA para gerar o assistant automaticamente
- [ ] trocar o "Sem assistant (global)", que confunde, por um assistant de exemplo no onboarding

## Decisões em aberto

- [ ] As tools globais ainda precisam de um lugar na tela, ou ficam só na API?
- [ ] Criar o exemplo só quando a pessoa escolhe, ou já deixar criado? A proposta é só quando ela escolhe

## Como conferir

- [ ] Sem assistants, o playground abre o guia
- [ ] Uma descrição em texto livre gera uma proposta editável, e nada é salvo antes de confirmar
- [ ] O exemplo apagado não volta sozinho
- [ ] O seletor não tem a opção sem assistant, e as threads antigas sem assistant continuam abrindo
- [ ] `POST /chat` sem assistant continua funcionando
