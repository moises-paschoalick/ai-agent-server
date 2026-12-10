# Tasks

## 1. Textos em inglês

- [x] 1.1 Em `services/mappers.ts`, trocar "Sem assistant" por "No assistant", "(sem nome)" por "(unnamed)" e "agora" por "now", atualizando `mappers.test.ts`; conferir com `npm test`
- [x] 1.2 Traduzir os textos fixos de `App.tsx`, `ChatContainer.tsx`, `ThreadMenu.tsx`, `MessageItem.tsx`, `AssistantPicker.tsx`, `ChannelEditor.tsx` e `ChannelsView.tsx`; conferir com uma busca por palavras e acentos comuns em português nos `.ts` e `.tsx` fora dos testes, sem resultado em texto de tela

## 2. Seletores

- [x] 2.1 No `AssistantPicker`, mover criar, editar e apagar para a linha do rótulo, deixar o `<select>` com a largura toda e usar nome, modelo e id no `title`; conferir com `npm run typecheck` e, no navegador, que um nome de 30 caracteres aparece inteiro
- [x] 2.2 No `ModelSelect`, mostrar no campo fechado uma etiqueta com o provedor do modelo atual ("Alias" para aliases); conferir com `npm run typecheck` e, no navegador, com um modelo da OpenAI

## 3. Editor de assistant

- [x] 3.1 Em `services/mappers.ts`, criar as listas de temperature e top P e `paramOptions(list, current)`, com testes para "Default", valor da lista, valor fora da lista mantido como texto e comparação numérica (`"0.50"` casa com `0.5`); conferir com `npm test`
- [x] 3.2 No `AssistantEditor`, trocar os dois `<input>` por `<select>` com `paramOptions` e um texto curto explicando cada parâmetro; conferir com `npm run typecheck`
- [x] 3.3 Dar ao `Modal` a prop `closeOnEsc` (padrão `true`) e, no `AssistantEditor`, fechar direto em Cancel e X e passar `closeOnEsc={!isDirty}`; conferir com `npm run typecheck` e, no navegador, Cancel com texto digitado fecha sem perguntar e Esc com texto digitado não fecha

## 4. Documentação

- [x] 4.1 Reescrever a frase "preparada no playground com um PDF" em `README.pt-BR.md` e `docs/guide/telegram.pt-BR.md`, e "prepared in the playground with a PDF" em `README.md` e `docs/guide/telegram.md`; conferir com `git grep` das duas frases sem resultado fora de `docs/prds` e `openspec/`

## 5. Conferência

- [x] 5.1 Rodar `npm run typecheck`, `npm test` e `npm run build` no `frontend/` sem erros
- [x] 5.2 Rodar `openspec validate playground-polish --strict` sem erros
- [x] 5.3 Marcar o andamento e os itens de `docs/prds/02-playground-polish.md` e a situação na tabela de `docs/prds/08-revision-adjusts-version-01.md`

## Workflow follow-up

- Conferir na tela, com o front e o backend rodando, os itens de "Como conferir" de `docs/prds/02-playground-polish.md`.
- Arquivar a change com `/opsx:archive playground-polish` depois da conferência.
