# Proposal

## Why

O playground mistura português e inglês, corta o nome do assistant no seletor e pede temperature e top P em campos livres, sem explicar o que fazem. São atritos pequenos, mas aparecem logo no primeiro uso.

## What Changes

- **Idioma:** os textos da interface que ainda estão em português passam para inglês. "Sem assistant (global)" vira "No assistant" no seletor e no menu de threads, e "(sem nome)" também é traduzido.
- **Seletor de assistant:** mais espaço, para o nome aparecer completo.
- **Provedor do modelo:** o campo fechado do seletor de modelo mostra o nome do provedor, inclusive quando só há um ativo. A lista aberta já mostra.
- **Temperature e top P:** listas com valores prontos, a opção de usar o padrão e uma explicação curta de cada um. Um valor já salvo que não está na lista continua aparecendo e não muda ao salvar.
- **Cancelar o editor de assistant:** Cancel e X fecham direto, sem a pergunta "Close without saving?". Esc não fecha quando há algo digitado, para não perder texto sem querer.
- **Documentação:** reescrever a frase "preparada no playground com um PDF" em `README.pt-BR.md` e `docs/guide/telegram.pt-BR.md`.

**Fora do escopo:** tradução da interface para outros idiomas; tirar a opção "No assistant" (mudança `assistant-onboarding`); outras confirmações, como a de apagar.

## Capabilities

### New Capabilities

Nenhuma.

### Modified Capabilities
- `web-frontend`: textos em inglês, nome completo do assistant, provedor no campo de modelo, escolha de temperature e top P e fechamento do editor.

## Impact

- **Front:** `AssistantPicker`, `AssistantEditor`, `ModelSelect`, `ThreadMenu`, `Modal` e `services/mappers.ts`, com os testes que citam "Sem assistant".
- **Documentação:** duas páginas em português.
- **Backend, API e banco:** nada muda.

## Open Questions

- O pedido original diz que falta o nome do provedor "em choose a model" quando só há OpenAI. Pelo código, a lista aberta já mostra, então a proposta trata do campo fechado. Confirmar na tela antes das specs.
