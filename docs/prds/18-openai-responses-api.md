# 18. Tools nos modelos GPT-5.6 e GPT-6

- **Mudança:** a definir (sugestão: `openai-responses-api`)
- **Origem:** teste da `main` em 18/12/2026, com o `gpt-5.6-terra`

## Problema

Com raciocínio ligado, o GPT-5.6 e o GPT-6 só aceitam tools pela Responses API, e o servidor usa a Chat Completions. Hoje, com esses modelos:

- sem tools declaradas, a conversa segue sem as tools do sistema e dos fluxos;
- com tools declaradas no assistant, ela falha com `tools_not_supported`.

## Andamento

- [x] Problema confirmado na API da OpenAI
- [ ] Proposta, specs, design e tasks (`/opsx:propose openai-responses-api`)
- [ ] Implementação
- [ ] Arquivamento

## Itens do PRD

- [ ] Chamar esses modelos pela Responses API, com tools, streaming e contagem de tokens
- [ ] Manter a Chat Completions para os outros modelos e para os provedores compatíveis
- [ ] Até lá, avisar no seletor de modelos que eles ficam sem tools

## Alternativa descartada

Desligar o raciocínio (`reasoning_effort: none`) quando houver tools. É menor, mas tira o raciocínio, e `gpt-6.1-sol`, `gpt-6.2-sol` e os Astra não aceitam.

## Como conferir

- [ ] `gpt-5.6-terra` e `gpt-6.2-sol` chamam `calculate` e uma tool de fluxo no playground
- [ ] `gpt-5.4-mini` e um modelo da OpenRouter continuam funcionando com tools
