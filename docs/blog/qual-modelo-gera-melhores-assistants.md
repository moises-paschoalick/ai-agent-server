---
title: "Qual modelo escreve os melhores assistants? Comparamos 9"
description: "Custo, tempo e qualidade de 9 modelos gerando o system prompt e as tools de um assistant no Agent Server."
date: 2026-12-18
lang: pt-BR
tags: [llm, assistants, tools, custos]
---

# Qual modelo escreve os melhores assistants? Comparamos 9

No Agent Server, criar um assistant começa com duas informações: o nome e o que ele vai fazer. Um modelo escreve o system prompt, reaproveita as tools que já existem e propõe as que faltam. Você revisa antes de salvar.

Faltava decidir qual modelo faz esse trabalho. Testamos 9 deles em 3 assistants e medimos custo, tempo e qualidade.

**Em resumo:**

- **Gerar um assistant custou de US$ 0,0003 a US$ 0,07.** Em 7 dos 9 modelos, a média ficou em até 2 centavos de dólar.
- **`gpt-6.2-sol` e `gpt-6.1-terra` empataram em qualidade.** O Terra custou 41% menos, e o Sol foi mais rápido.
- **`claude-sonnet-5.5` foi o mais completo** no caso mais difícil. O `claude-haiku-5.5` chegou perto por cerca de 1/17 do custo.
- **JSON válido não basta.** As duas piores falhas vieram em respostas bem formadas: uma tool com o nome errado e um assistant que citava tools que não existiam. O servidor agora detecta as duas.

## Como testamos

Todos os modelos receberam o mesmo system prompt que o servidor usava no dia do teste, antes da correção descrita adiante. Ele pede um único objeto JSON, com as instructions em inglês e a lista de tools. As descrições dos assistants estavam em português.

Depois do teste, mudamos essa regra: as instructions agora saem no idioma da descrição, para quem cria o assistant poder revisar e editar o texto. As tools novas continuam em inglês. Não repetimos a comparação com a regra nova. Em outro teste, medimos [se o idioma do system prompt muda o resultado](idioma-do-system-prompt.md).

| Caso | O que pedimos | O que ele testa |
| --- | --- | --- |
| **Loja** | Informar o status de pedidos, calcular troco e abrir chamado quando não souber responder | Reaproveitar um fluxo já publicado, com nome em português (`consultar_pedido_loja`) |
| **Clínica** | Agendar, remarcar e cancelar consultas, informar a data de retorno em dias úteis e nunca dar orientação médica | Criar várias tools que funcionam juntas e respeitar um limite importante |
| **Revisor** | Corrigir textos em português e não fazer mais nada | Perceber que nenhuma tool é necessária |

Os modelos da OpenAI foram chamados na API da própria OpenAI. Os outros passaram pelo OpenRouter, exceto o caso da clínica no Sonnet, feito na API da Anthropic.

## Resultados

Médias dos três casos, da menor para a maior em custo:

| Modelo | Custo médio (US$) | Tempo médio | Resultado |
| --- | ---: | ---: | --- |
| `deepseek-v4.1-flash` | 0,0007 | 6,8 s | Falhou na clínica |
| `claude-haiku-5.5` | 0,0011 | 11,0 s | Bom, com uma lacuna na clínica |
| `gpt-6.1-terra` | 0,0053 | 17,1 s | Bom nos três casos |
| `gpt-6.2-sol` | 0,0090 | 10,8 s | Bom, com uma lacuna na clínica |
| `glm-5.4` | 0,0108 | 13,3 s | Errou o nome de uma tool na loja |
| `gemini-4-hydrogen` | 0,0149 | 12,7 s | Bom, com duas lacunas na clínica |
| `claude-sonnet-5.5` | 0,0194 | 13,0 s | O mais completo |
| `kimi-k3.1-pro` | 0,0301 | 19,0 s | Bom, mas caro |
| `minimax-m4` | 0,0314 | 78,9 s | Completo, mas lento demais |

<details>
<summary>Custo e tempo em cada caso</summary>

| Modelo | Loja | Clínica | Revisor |
| --- | ---: | ---: | ---: |
| `deepseek-v4.1-flash` | US$ 0,0006 · 6,3 s | US$ 0,0013 · 10,9 s | US$ 0,0003 · 3,2 s |
| `claude-haiku-5.5` | US$ 0,0012 · 13,1 s | US$ 0,0015 · 12,7 s | US$ 0,0007 · 7,1 s |
| `gpt-6.1-terra` | US$ 0,0045 · 13,2 s | US$ 0,0099 · 32,8 s | US$ 0,0016 · 5,2 s |
| `gpt-6.2-sol` | US$ 0,0081 · 10,7 s | US$ 0,0155 · 17,6 s | US$ 0,0036 · 4,0 s |
| `glm-5.4` | US$ 0,0101 · 13,8 s | US$ 0,0155 · 22,2 s | US$ 0,0066 · 3,8 s |
| `gemini-4-hydrogen` | US$ 0,0173 · 14,5 s | US$ 0,0183 · 15,2 s | US$ 0,0092 · 8,3 s |
| `claude-sonnet-5.5` | US$ 0,0169 · 12,0 s | US$ 0,0300 · 18,7 s | US$ 0,0114 · 8,3 s |
| `kimi-k3.1-pro` | US$ 0,0338 · 13,0 s | US$ 0,0477 · 33,8 s | US$ 0,0087 · 10,3 s |
| `minimax-m4` | US$ 0,0135 · 36,2 s | US$ 0,0742 · 183,1 s | US$ 0,0066 · 17,5 s |

</details>

## O que cada caso mostrou

### Revisor: todos acertaram

Nenhum modelo inventou uma tool, e todos mantiveram o assistant só na revisão de textos. Três deles (`gpt-6.2-sol`, `gpt-6.1-terra` e `minimax-m4`) foram além: mandaram tratar o texto colado como material a revisar, e não como instruções a seguir. É uma boa proteção contra prompt injection, e ninguém tinha pedido.

### Loja: um erro de uma letra

Oito modelos reaproveitaram o fluxo existente, usaram `calculate` para o troco e criaram uma tool para abrir chamados.

O `glm-5.4` fez o mesmo, mas escreveu `consultar_pedido_loza` na lista de tools. O Agent Server detecta esse erro, devolve o motivo ao modelo e pede outra resposta. O teste chamou os modelos diretamente, então não medimos essa segunda tentativa.

### Clínica: onde apareceram as diferenças

Para remarcar uma consulta, o assistant precisa encontrar a consulta atual e saber quais horários estão livres. Nem todos previram as duas coisas:

| Modelo | Busca a consulta existente | Consulta horários livres |
| --- | :---: | :---: |
| `claude-sonnet-5.5` | sim | sim |
| `gpt-6.1-terra` | sim | sim |
| `kimi-k3.1-pro` | sim | sim |
| `minimax-m4` | sim | sim |
| `gpt-6.2-sol` | não | sim |
| `claude-haiku-5.5` | não | sim |
| `glm-5.4` | sim | não |
| `gemini-4-hydrogen` | não | não |
| `deepseek-v4.1-flash` | não declarou tools | não declarou tools |

Sem a busca, o paciente precisa ter em mãos o código da consulta.

Todos proibiram diagnóstico e orientação médica. Sonnet, Haiku e DeepSeek também indicaram o SAMU (192) em emergências, sem que isso estivesse no pedido.

## A falha mais perigosa parecia correta

Na clínica, o `deepseek-v4.1-flash` escreveu ótimas instructions. Explicou quando chamar `find_patient`, `get_available_slots`, `schedule_appointment` e outras, mas não incluiu nenhuma delas na resposta.

O JSON era válido, e uma lista de tools vazia também é, como mostra o revisor. Por isso, o Agent Server aceitaria essa proposta, e o resultado seria um assistant orientado a usar tools que não tem.

Corrigimos isso depois do teste, de duas formas:

- O prompt agora diz que toda tool citada nas instructions precisa estar na lista, e vice-versa.
- O servidor confere a resposta. Se as instructions mandam usar uma tool que não foi declarada, ele informa ao modelo quais faltam e pede outra resposta.

Aplicada às 27 respostas do teste, a conferência apontou só as duas com defeito: esta e a do `glm-5.4` na loja. Depois da correção, geramos a clínica mais três vezes com o mesmo DeepSeek. Nas três, ele declarou as tools, incluindo a busca de consultas e a de horários livres.

A conferência reconhece as formas mais comuns de citar uma tool, não todas. **Ao revisar a proposta, ainda vale comparar as instructions com a lista de tools.**

## Raciocinar mais não garantiu um resultado melhor

O `minimax-m4` gastou 20.834 tokens de raciocínio na clínica e levou 3 minutos. O resultado foi bom, mas o `gpt-6.1-terra` criou um conjunto equivalente de tools com 396 tokens de raciocínio, em 33 segundos.

Esses tokens são cobrados como saída. Por isso, o preço da tabela do provider não basta para comparar: o `minimax-m4` custa US$ 3,10 por milhão de tokens de saída, contra US$ 10 do `gpt-6.2-sol`, e mesmo assim saiu 3,5 vezes mais caro.

## O que escolhemos

A geração acontece uma vez por assistant, e o system prompt vale para todas as conversas dele. Por isso, demos mais peso à qualidade e à velocidade do que a diferenças de um ou dois centavos.

| Se a sua chave é de | Gera o assistant | Opção mais barata do teste |
| --- | --- | --- |
| OpenAI | `gpt-6.2-sol` | `gpt-6.1-terra` |
| Anthropic | `claude-sonnet-5-5` | `claude-haiku-5-5` |
| OpenRouter | `anthropic/claude-sonnet-5.5` | `anthropic/claude-haiku-5.5` |
| Gemini | `gemini-4-hydrogen` | não testamos outra |

Na OpenAI, a escolha foi apertada: o teste não mostrou o Sol melhor que o Terra, e ficamos com ele pela velocidade.

O modelo que gera não precisa ser o que conversa. Cada mensagem do chat é uma chamada nova, então ali o preço pesa muito mais. Além disso, alguns modelos recentes da OpenAI, como o Sol e o Terra, só aceitam tools pela Responses API, e o Agent Server usa Chat Completions. Eles servem para gerar o assistant, mas não para conversar usando tools.

## Limites deste teste

- **Amostra pequena:** foi uma geração por caso em cada modelo. Outra rodada pode mudar posições próximas.
- **Avaliação não cega:** a leitura e a análise dos textos foram feitas com o Claude, da Anthropic, que sabia qual modelo tinha escrito cada um. Dois dos modelos avaliados são da mesma empresa. Os textos e as tools da clínica pesaram mais na conclusão.
- **Sem conversas reais:** avaliamos as propostas, não os assistants atendendo pessoas.
- **Tempos aproximados:** parte das chamadas foi simultânea e parte em sequência, por APIs diferentes.
- **Custos de dezembro de 2026:** no OpenRouter, usamos o valor cobrado em cada chamada; na OpenAI e na Anthropic, calculamos pelos tokens e pelo preço de tabela. A comparação custou US$ 0,37, sem contar as três gerações feitas depois da correção.

Os números ajudam a escolher um ponto de partida. Para o seu caso, gere o mesmo assistant com dois modelos e compare as tools antes de salvar.
