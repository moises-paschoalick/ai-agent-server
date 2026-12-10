# Design

## Context

Ver `proposal.md` para o motivo. Tudo fica no front (`frontend/`). Os testes do front cobrem só `services/` (vitest), sem testes de componente, então a lógica nova que dá para testar vai para `services/mappers.ts`.

Estado atual de cada ponto:

- **Textos em português:** além de "Sem assistant (global)" e "(sem nome)", há textos em `App.tsx` (erros de fallback e "Sem resposta do servidor."), `ChatContainer.tsx` (placeholder e texto da conversa vazia), `ThreadMenu.tsx` (busca, "Nova thread", "Nova conversa", listas vazias), `MessageItem.tsx` ("Aguardando resultado da tool..."), `ChannelEditor.tsx`, `ChannelsView.tsx` e `mappers.ts` (`groupThreads` e `timeAgo`, que devolve "agora").
- **Seletor de assistant:** a sidebar tem `w-80`. O `<select>` divide a linha com três botões de ação e fica com uns 170 px.
- **Provedor do modelo:** o campo fechado de `ModelSelect` mostra `display_name` e o `id`. Quando há `display_name`, o `id` aparece embaixo e já traz o prefixo (`openai:gpt-4o`), mas em letra pequena; o nome do provedor (`providerLabel(owned_by)`) só aparece na lista aberta, nos cabeçalhos de seção.
- **Temperature e top P:** dois `<input>` de texto livre. `toAssistantForm` guarda o valor como texto (`String(a.temperature)`) e `fromAssistantForm` converte de volta, com vazio virando `null`.
- **Fechar o editor:** `AssistantEditor.close()` pede `window.confirm` quando há alterações. O `Modal` fecha com Esc chamando o mesmo `onClose`. O `ModelPicker` aberto dentro do editor já trata Esc na fase de captura e impede que chegue ao `Modal`.

## Goals / Non-Goals

**Goals:**
- Mudanças pequenas e locais, sem nova dependência e sem tocar no backend.
- A lógica dos valores de temperature e top P testável fora do componente.

**Non-Goals:**
- Um mecanismo de tradução (i18n). Os textos são trocados no lugar.
- Mudar o `Modal` para os outros usos (canal, sidebar, zoom de imagem): o comportamento de Esc deles continua igual.
- Traduzir comentários do código ou textos de teste que não aparecem na tela.

## Decisions

### Ações do assistant na linha do rótulo
Os botões criar, editar e apagar sobem para a linha do rótulo "Assistant", ao lado do recarregar, e o `<select>` passa a ocupar a largura toda da sidebar (~290 px, uns 35 caracteres em `text-sm`). O `title` do seletor passa a ser nome, modelo e id.
- *Alternativa:* alargar a sidebar. Tira espaço do chat em todas as telas por causa de um campo.
- *Alternativa:* seletor próprio no lugar do `<select>` nativo, com duas linhas por opção. Mais código e perde o teclado nativo, para um ganho pequeno.

### Provedor como etiqueta no campo fechado
O campo fechado do `ModelSelect` mostra o nome do provedor numa etiqueta pequena antes da seta, vinda de `providerLabel(current.owned_by)`. Para `alias`, a etiqueta é "Alias". Vale para todos os usos do `ModelSelect` (sidebar, editor de assistant, editor de canal).
- *Alternativa:* juntar ao nome (`OpenAI · GPT-4o`). Corta o nome do modelo mais cedo num campo estreito.
- Isso resolve a questão em aberto da proposta: a lista aberta já mostra o provedor nos cabeçalhos, então o que faltava era o campo fechado.

### Listas de temperature e top P em `mappers.ts`
Constantes com os valores prontos e uma função `paramOptions(list, current)` que devolve as opções do `<select>`: "Default" (valor vazio), os valores da lista e, quando `current` não está vazio nem na lista, o próprio `current` como opção extra. A comparação é numérica (`"0.50"` casa com `0.5`), e a opção extra guarda o texto como está, então salvar não muda o valor.
- Temperature: 0, 0.2, 0.5, 0.7, 1, 1.5, 2.
- Top P: 0.1, 0.5, 0.8, 0.9, 0.95, 1.
- A explicação fica num texto curto embaixo de cada campo, em vez de só um `title`, para aparecer sem passar o mouse.
- *Alternativa:* `<input list>` com `<datalist>`. Continua aceitando texto livre e mostra a lista de forma diferente em cada navegador.

### Esc controlado pelo `Modal`
O `Modal` ganha uma prop opcional `closeOnEsc` (padrão `true`). O `AssistantEditor` passa `!isDirty`, e `close()` vira só `onClose()`. Os outros usos do `Modal` não mudam.
- *Alternativa:* tratar Esc dentro do `AssistantEditor`. Teria de brigar com o listener do `Modal`.

### Textos
Troca direta de cada texto por um equivalente em inglês, no tom dos que já existem ("Failed to ...", "Select a model"). O rótulo do grupo sem assistant e da opção do seletor é "No assistant"; o de assistant sem nome é "(unnamed)"; `timeAgo` devolve "now". Os testes de `mappers.test.ts` que citam os textos antigos são atualizados junto.

### Documentação
A frase "como uma (thread) preparada no playground com um PDF" passa a dizer o que acontece: por exemplo, uma thread em que você já enviou um PDF pelo playground. Muda em `README.pt-BR.md` e `docs/guide/telegram.pt-BR.md` e nas versões em inglês, `README.md` e `docs/guide/telegram.md`, que têm a mesma frase.

## Risks / Trade-offs

- [Nome de assistant maior que a largura da sidebar ainda é cortado] → o `title` mostra o nome inteiro; a spec fala em 30 caracteres.
- [Valor de temperature fora da lista some se o usuário escolher outro e voltar] → a opção extra vem de `current` do formulário, então some depois de trocar. Aceitável: o usuário escolheu trocar, e "Cancel" descarta tudo.
- [Esc não fecha o editor com alterações e não há aviso] → o rodapé já mostra "Not saved yet"; Cancel e X continuam fechando.
- [Algum texto em português passar despercebido] → a conferência final procura palavras e acentos comuns em português nos `.ts` e `.tsx` fora dos testes.
