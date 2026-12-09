# 02. Ajustes do playground

- **Mudança:** [`playground-polish`](../../openspec/changes/playground-polish/proposal.md)
- **Origem:** [08-revision-adjusts-version-01.md](08-revision-adjusts-version-01.md)
- **Ordem sugerida:** 2ª
- **Depende de:** nenhuma

## Andamento

- [x] Proposta
- [x] Specs, design e tasks (`/opsx:propose playground-polish`)
- [ ] Implementação (`/opsx:apply playground-polish`)
- [ ] Conferência dos itens abaixo
- [ ] Arquivamento (`/opsx:archive playground-polish`)

## Itens do PRD

- [ ] colocar em inglês "Sem assistant (global)" e aumentar a caixa para aparecer o nome completo
- [ ] em "Choose a model", mostrar o nome do provider quando só há OpenAI
- [ ] temperature e top P com dropdown e explicação
- [ ] tirar o aviso "Close without saving?" ao cancelar a criação do assistant
- [ ] arrumar a frase "preparada no playground com um PDF" na doc

## Decisões em aberto

- [x] Confirmar onde falta o nome do provider: a lista aberta já mostra, a proposta trata do campo fechado (decidido pelo código, ver design.md; conferir na tela)

## Como conferir

- [ ] Não há texto em português na interface
- [ ] Um nome longo de assistant aparece completo
- [ ] Um valor de temperature fora da lista não muda ao salvar o assistant
- [ ] Cancel e X fecham direto, e Esc não descarta o que foi digitado
- [ ] A frase foi reescrita no README e no guia do Telegram em português
