# 27. Markdown e fórmulas LaTeX no chat

- **Mudança:** a definir (sugestão: `chat-formatting`)
- **Origem:** teste da `stop-run` em 19/12/2026: o `gpt-6-luna` respondeu com fórmulas em LaTeX, que apareceram como código
- **Depende de:** nenhuma

## História

Como quem conversa no playground, quero ler a resposta formatada, com as fórmulas desenhadas, para entender o conteúdo sem decifrar a marcação.

## Problema

O chat mostra a resposta como texto puro (`MessageItem.tsx`). Aparecem como símbolos tanto as fórmulas (`\[ \boxed{148.908} \]`) quanto o Markdown (`**negrito**`, listas, tabelas e blocos de código).

## Andamento

- [x] Ideia registrada
- [ ] Proposta, specs, design e tasks (`/opsx:propose chat-formatting`)
- [ ] Implementação
- [ ] Conferência dos itens abaixo
- [ ] Arquivamento

## Itens do PRD

### 1. Markdown

- [ ] Negrito, itálico, títulos, listas, tabelas, links, citações e código formatados na resposta do assistant
- [ ] A mensagem do usuário continua como foi digitada

### 2. Fórmulas

- [ ] LaTeX no meio da frase (`\( … \)`) e em linha própria (`\[ … \]` e `$$ … $$`)
- [ ] Um valor em dinheiro, como `US$ 5 e US$ 10`, não vira fórmula
- [ ] Fórmula com erro aparece como texto, sem quebrar a mensagem

### 3. Segurança e streaming

- [ ] HTML escrito pelo modelo aparece como texto e nunca é executado
- [ ] Imagem externa na resposta não é carregada sozinha, porque o endereço pode levar dados da conversa
- [ ] Durante o streaming, uma fórmula ou tabela pela metade não faz a tela pular

## Decisões em aberto

- [ ] Um botão para ver o texto original da resposta?
- [ ] No Telegram, que não desenha LaTeX, converter as fórmulas em texto simples?

## Como conferir

- [ ] "Quantos números primos há entre 100 e 2000000? Explique." no `gpt-6-luna` mostra as fórmulas desenhadas
- [ ] Uma resposta com tabela, lista e código aparece formatada, com streaming ligado e desligado
- [ ] Uma resposta com `<img src=x onerror=alert(1)>` mostra o texto e não executa nada
