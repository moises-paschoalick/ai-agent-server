# 10. Escolher o modelo pelo melhor custo-benefício

- **Mudança:** [`model-ranking`](../../openspec/changes/model-ranking/proposal.md)
- **Origem:** conferência da [`chat-model-filter`](../../openspec/changes/archive/2026-12-10-chat-model-filter/proposal.md), que ordenou o seletor por preço
- **Ordem sugerida:** a próxima, já que a `chat-model-filter` foi arquivada
- **Depende de:** `chat-model-filter` (preço e modalidades na descoberta), já arquivada

## História

Como quem configura um assistant ou chatbot, quero ver os modelos ordenados por custo-benefício, qualidade, popularidade e preço, com os gratuitos à parte, para escolher um modelo barato que responda bem e não comprometa a qualidade das entregas e das respostas dos chatbots.

## Andamento

- [x] Proposta
- [x] Specs, design e tasks (`/opsx:propose model-ranking`)
- [x] Implementação (`/opsx:apply model-ranking`)
- [ ] Conferência dos itens abaixo
- [ ] Arquivamento (`/opsx:archive model-ranking`)

## Itens do PRD

- [x] Nota de inteligência (Artificial Analysis) e popularidade (top semanal) de cada modelo, lidas da OpenRouter pela descoberta
- [x] Modelos da OpenAI, Anthropic, Gemini e xAI diretos com a nota e o preço do mesmo modelo na OpenRouter
- [x] Seletor com "Sort by": Best value (padrão), Quality, Popular e Price
- [x] Gratuitos numa seção "Free (for testing)", fechada, com aviso
- [x] Nota no card e crédito às fontes no rodapé
- [x] Sugestões de modelos de transcrição e de voz por uma lista curada do projeto, com recomendados

## Decisões

- [x] Sem chave da Artificial Analysis no projeto: quem faz o deploy não configura nada
- [x] Sem tabela de notas no repositório: os dados da Artificial Analysis não podem ser redistribuídos, e a OpenRouter já os entrega ao vivo com a lista de modelos
- [x] A lista pública da OpenRouter dá nota e preço aos outros provedores, sem chave; `AGENT_MODEL_SCORES=off` desliga essa consulta
- [x] Custo-benefício = inteligência ÷ preço combinado (3 de entrada para 1 de saída)
- [x] Áudio por lista curada: não há nota aberta confiável para transcrição e voz
- [ ] Nota de tools: fica para outra mudança (o Agentic Index foi descontinuado; o Berkeley Function Calling Leaderboard, Apache 2.0, é a opção aberta)

## Como conferir

- [x] `GET /v1/models` traz `scores` para os modelos da OpenRouter e `scores_info` com as fontes
- [x] Um modelo da OpenAI direta (e os da Anthropic) aparece com nota e preço vindos da OpenRouter
- [ ] Com `AGENT_MODEL_SCORES=off`, os modelos diretos ficam sem nota e o servidor não chama a OpenRouter por eles
- [ ] Na tela, as quatro ordens funcionam, os gratuitos ficam na seção à parte e o rodapé credita as fontes
- [x] As sugestões de transcrição e de voz mostram os recomendados primeiro
