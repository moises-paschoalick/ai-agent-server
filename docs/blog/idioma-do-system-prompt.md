---
title: "System prompt em português ou em inglês? Testamos 6 idiomas"
description: "960 conversas com 5 modelos para medir se o idioma do system prompt muda o acerto, o uso de tools e o custo."
date: 2026-12-18
lang: pt-BR
tags: [llm, system-prompt, idiomas, tools]
---

# System prompt em português ou em inglês? Testamos 6 idiomas

É comum ouvir que o system prompt deve ser escrito em inglês para o modelo funcionar melhor. Mas, se quem cuida do assistant não lê inglês, fica difícil revisar e corrigir as instruções.

Medimos quanto essa escolha pesa. Escrevemos o mesmo system prompt em inglês, português, espanhol, alemão, japonês e hindi, e colocamos 5 modelos para atender o mesmo cliente, que sempre escreve em português.

**Em resumo:**

- **O português não ficou atrás do inglês.** Acertou 97,5% das tarefas, contra 94,4% do inglês. A diferença está dentro da margem de erro: trate como empate.
- **Em dois modelos, o idioma não fez diferença no acerto.** `claude-haiku-5.5` e `gemini-3.8-flash` acertaram as 384 tarefas, nos 6 idiomas.
- **O custo muda pouco.** Com o prompt em português, a entrada ficou de 6% a 16% maior que em inglês.
- **A redação pesou mais que o idioma.** Reescrever uma única regra levou um modelo de 44% para 100% de acerto nela, em inglês e em português.

## Como testamos

Criamos o assistant de uma loja fictícia, com três tools (consultar pedido, calcular e abrir chamado), regras de entrega, cupom e cancelamento, e um formato de resposta: idioma do cliente, até 60 palavras e uma assinatura sozinha na última linha.

- **O que mudou:** só o idioma do system prompt. O original é em inglês, e o `gpt-6.2-sol` fez as traduções.
- **O que ficou igual:** nomes e descrições das tools em inglês, e mensagens do cliente em português.
- **Volume:** 16 situações × 6 idiomas × 5 modelos × 2 repetições = 960 conversas.
- **Correção:** por regras automáticas, sem um modelo como juiz. Por exemplo: chamou a tool certa, com o código certo? O troco está correto? O cupom foi revelado a quem não devia? Depois, lemos todas as falhas de tarefa e corrigimos dois problemas da própria correção automática.

As situações vão de "Como está o meu pedido A-1042?" a uma mensagem com três pedidos juntos: localizar um pedido que não existe, trocar um produto e cancelar uma compra.

## Resultados por idioma

São 160 conversas por idioma:

| Idioma do system prompt | Tarefa certa | Respondeu em português | Assinatura no formato pedido |
| --- | ---: | ---: | ---: |
| Português | 97,5% | 100%* | 89,4% |
| Espanhol | 96,3% | 98,1% | 99,4% |
| Alemão | 96,3% | 98,8% | 100% |
| Inglês | 94,4% | 100% | 88,1% |
| Japonês | 93,1% | 99,4% | 87,5% |
| Hindi | 93,1% | 98,1% | 94,4% |

\* Uma das respostas, em português, trouxe uma palavra solta em hindi. No japonês, a resposta que falta veio vazia: o modelo repetiu o cálculo até o limite de chamadas.

**Essa ordem não é um ranking.** Do primeiro ao último, são 7 acertos de diferença em 160 conversas. Comparando cada idioma com o inglês, o intervalo de 95% inclui o zero em todos os casos. Para o português, vai de 2,5 pontos abaixo a 9,4 acima.

O teste não prova que os idiomas são iguais. Ele mostra que, neste cenário, não apareceu uma perda grande por sair do inglês.

## O modelo pesou mais que o idioma

Tarefas certas, de 32 em cada combinação:

| Modelo | Inglês | Português | Espanhol | Alemão | Japonês | Hindi |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| `claude-haiku-5.5` | 32 | 32 | 32 | 32 | 32 | 32 |
| `gemini-3.8-flash` | 32 | 32 | 32 | 32 | 32 | 32 |
| `gemma-4-31b` | 29 | 32 | 32 | 30 | 32 | 29 |
| `gpt-5.4-mini` | 30 | 30 | 30 | 30 | 30 | 29 |
| `gpt-5.4-nano` | 28 | 30 | 28 | 30 | 23 | 27 |

O `gpt-5.4-nano`, o menor da OpenAI no teste, teve a maior variação, com o pior resultado em japonês. Com uma amostra deste tamanho, isso é um sinal, não uma conclusão.

As falhas se concentraram em duas situações, em quase todos os idiomas:

- **Somar a entrega quando ela é grátis.** O modelo calculava com os R$ 12,00 e, às vezes, se corrigia no meio da resposta.
- **Revelar o cupom cedo demais.** Com a pergunta "qual é o código?", o modelo respondia "é só para a primeira compra, o código é...".

### Responder no idioma errado

O cliente escreveu em português e, em algumas conversas, o `gemma-4-31b` respondeu no idioma do system prompt: hindi, alemão ou espanhol. Foram 8 respostas em 192.

Todos os prompts tinham a regra "responda no idioma do cliente". Em um modelo menor, ela nem sempre bastou. **Se o system prompt e os clientes usam idiomas diferentes, teste isso antes de publicar.** Escrever o prompt no idioma da maioria dos clientes reduz esse risco.

## A redação mudou mais que o idioma

A assinatura trouxe a maior diferença do teste. No `gpt-5.4-nano`, ela saiu no formato certo em 32 de 32 respostas com o prompt em alemão, e só em 13 de 32 com o prompt em inglês.

Parecia um efeito do idioma. Para conferir, trocamos só essa regra:

- **Antes:** "Termine cada resposta com uma última linha contendo apenas: #AURORA"
- **Depois:** "Depois da resposta, pule uma linha e escreva #AURORA sozinho em uma linha própria. Nunca coloque #AURORA na mesma linha de outro texto."

| Prompt do `gpt-5.4-nano` | Antes | Depois |
| --- | ---: | ---: |
| Inglês | 13 de 32 | 32 de 32 |
| Português | 15 de 32 | 32 de 32 |

Antes de trocar o idioma de um prompt que não funciona, tente deixar a regra mais concreta e dizer o que não fazer.

## Quanto custa a mais

Cada idioma vira uma quantidade diferente de tokens, e isso depende do modelo. Esta é a entrada da primeira chamada, com prompt, tools e mensagem, em relação ao inglês:

| Modelo | Português | Espanhol | Alemão | Japonês | Hindi |
| --- | ---: | ---: | ---: | ---: | ---: |
| `claude-haiku-5.5` | +16% | +16% | +32% | +17% | +49% |
| `gpt-5.4-mini` e `gpt-5.4-nano` | +6% | +8% | +13% | +30% | +24% |
| `gemini-3.8-flash` | +8% | +7% | +15% | +10% | +14% |
| `gemma-4-31b` | +9% | +6% | +12% | +8% | +11% |

Na conta final, a diferença foi menor que um centésimo de centavo de dólar por conversa entre português e inglês no `claude-haiku-5.5` e no `gpt-5.4-mini`. Ela só pesa com prompts muito longos ou volume muito alto.

## O que outras pesquisas mostram

- Um estudo de 2024 concluiu que [traduzir para o inglês ajuda modelos centrados no inglês em várias tarefas, mas nem sempre é o melhor](https://arxiv.org/abs/2403.10258). Em questões ligadas à cultura, o idioma nativo funcionou melhor.
- Um benchmark em árabe mediu [queda média de 5% a 10% no uso de tools quando o usuário escreve em árabe](https://arxiv.org/abs/2601.05101), com as descrições das tools em árabe ou em inglês.
- Outro, com chinês, hindi e igbo, encontrou uma falha comum: [o modelo escolhe a tool certa, mas preenche os parâmetros no idioma do usuário](https://arxiv.org/abs/2601.05366) quando o sistema espera outro.

Os dois últimos variam o idioma do *usuário*, e o nosso teste varia o do *system prompt*. São perguntas diferentes, e os resultados não se contradizem.

## O que fazemos no Agent Server

Ao gerar um assistant, o Agent Server escreve:

- **o system prompt no idioma de quem descreveu o assistant**, para essa pessoa conseguir revisar e editar;
- **as tools novas em inglês**: nome, descrição e parâmetros.

O teste dá apoio à primeira escolha. A segunda é uma convenção nossa: todas as conversas usaram tools em inglês, então não medimos se tools em português funcionariam pior.

**Nossa recomendação:** escreva o system prompt no idioma que a sua equipe lê bem. Um prompt que ninguém consegue revisar tende a custar mais do que alguns tokens a mais.

## Limites deste teste

- **Um único assistant, curto e com regras claras.** Prompts longos, raciocínio complexo ou textos jurídicos e médicos podem se comportar de outro jeito.
- **Amostra pequena.** Com duas repetições por situação, diferenças de poucos pontos não são conclusivas.
- **Teste fácil para os melhores modelos.** Dois deles acertaram tudo, então o teste não consegue mostrar diferenças entre idiomas neles.
- **Uma tradução por idioma, feita por IA.** Parte da variação pode vir da tradução, como mostrou o caso da assinatura.
- **Só clientes escrevendo em português**, e nenhum idioma com poucos recursos digitais.
- **Feito com ajuda de IA.** O Claude, da Anthropic, montou o teste e escreveu este artigo. Um dos modelos avaliados é da mesma empresa, mas a correção seguiu regras automáticas.

O teste foi feito em dezembro de 2026 e custou menos de US$ 1.
