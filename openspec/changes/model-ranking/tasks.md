## 1. Notas na descoberta

- [x] 1.1 Criar `ModelScores(intelligence, popularity)` e acrescentá-lo a `DiscoveredModel` e `ModelEntry` e, como `scores`, ao item de `GET /v1/models` (`null` sem nenhum dos dois). Testar no teste de `/v1/models`, inclusive alias e modelo declarado
- [x] 1.2 No lister compatível com OpenAI, ler `benchmarks.artificial_analysis.intelligence_index` e, para a OpenRouter, buscar `?sort=most-popular` e guardar a posição; falha nessa segunda chamada deixa a popularidade de fora. Testar com o servidor HTTP local dos testes dos listers

## 2. Outros provedores

- [x] 2.1 Criar o `OpenRouterReference`, que lê a lista pública da OpenRouter (e o top semanal) sem chave, em cache com o TTL e o timeout da descoberta, e reaproveita a lista quando a OpenRouter é provedor ativo. Propriedade `agent.llm.model-scores` (`AGENT_MODEL_SCORES`, `openrouter` ou `off`)
- [x] 2.2 Completar os modelos de `openai`, `anthropic`, `gemini` e `xai` com nota, popularidade e, sem preço próprio, o preço da OpenRouter, pelo prefixo do criador. Testar o casamento, o desligado e a falha da consulta

## 3. API

- [x] 3.1 Acrescentar `scores_info` (fontes, com nome e link) à resposta de `GET /v1/models`, `null` quando nenhum item tem notas
- [x] 3.2 Criar `audio-models.json` (transcrição e voz, com `recommended` e `note`) e `GET /models/audio`, recomendados primeiro. Testar a rota

## 4. Seletor

- [x] 4.1 Em `mappers`, ordenar por "Best value", "Quality", "Popular" e "Price", mantendo favoritos e só texto antes de imagem, sem informação no fim. Testar cada ordem
- [x] 4.2 Em `ModelSelect`, o "Sort by" (guardado no navegador, padrão "Best value"), a seção fechada "Free (for testing)" com o aviso, a inteligência no card e o crédito no rodapé
- [x] 4.3 Trocar `TRANSCRIPTION_MODELS` e `SPEECH_MODELS` pela lista de `GET /models/audio` no painel lateral e no canal, recomendados primeiro e marcados, com as constantes como reserva

## 5. Documentação e conferência

- [x] 5.1 Documentar `scores`, `scores_info`, `GET /models/audio` e `AGENT_MODEL_SCORES` na coleção e nos guias (inglês e português)
- [x] 5.2 Rodar `./gradlew test`, `npm test` e `openspec validate model-ranking --strict`
- [ ] 5.3 Com a OpenRouter real, conferir as notas e a popularidade, e um modelo da OpenAI direta com nota e preço; na tela, conferir as quatro ordens, a seção de gratuitos e o crédito
