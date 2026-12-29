# Proposal

## Why

O seletor ordena por preço, mas o mais barato nem sempre responde bem, e um modelo fraco compromete as respostas dos chatbots e o uso das tools. Falta uma nota de qualidade para escolher o modelo de melhor custo-benefício, e os gratuitos, que servem mais para testes, se misturam aos pagos. A lista de modelos da OpenRouter já traz, por modelo, o Intelligence Index da Artificial Analysis e a ordem de popularidade ("top models"), lidos ao vivo pela descoberta: o projeto não grava nem redistribui dados de terceiros, e quem faz o deploy não configura nada.

## What Changes

- **Notas na descoberta:** o lister da OpenRouter lê `benchmarks.artificial_analysis.intelligence_index` de cada modelo e a posição em `sort=most-popular` (uma chamada a mais, no mesmo cache da descoberta).
- **Notas para os outros provedores:** um modelo de outro provedor ativo (por exemplo `openai:gpt-5.4-mini`) recebe a nota e a popularidade do mesmo modelo na lista da OpenRouter (`openai/gpt-5.4-mini`). A lista é pública, então isso funciona mesmo sem chave da OpenRouter; `AGENT_MODEL_SCORES=off` desliga essa consulta.
- **API:** cada item de `GET /v1/models` ganha `scores` (`intelligence` de 0 a 100 e `popularity`, a posição no top semanal, ou `null`), e a listagem ganha `scores_info` com as fontes, para o crédito.
- **Seletor:** "Sort by" com custo-benefício (padrão), qualidade, popularidade e preço; os gratuitos numa seção à parte, "Free (for testing)", fechada; a nota no card; o crédito "Artificial Analysis, via OpenRouter" no rodapé.
- **Áudio:** as sugestões de transcrição e de voz vêm de uma lista curada no projeto (texto próprio, sem dados de terceiros), com os recomendados primeiro, no lugar das listas fixas do front.

**Fora do escopo:** nota específica de tools (a Artificial Analysis deixou de publicar o Agentic Index; uma fonte aberta como o Berkeley Function Calling Leaderboard fica para outra mudança); notas para geração de imagem; ordenar modelos de áudio por nota.

## Capabilities

### New Capabilities
- `model-ranking`: de onde vêm as notas e a popularidade dos modelos, como valem para outros provedores e a lista curada de modelos de áudio.

### Modified Capabilities
- `v1-models`: notas por modelo, informação das fontes na listagem e a lista de modelos de áudio curados.
- `web-frontend`: ordenação por custo-benefício, qualidade, popularidade e preço, seção de gratuitos, nota no card, crédito e sugestões de áudio pela lista curada.

## Impact

- **Backend:** `OpenAiCompatibleModelLister` (benchmarks e popularidade), um `ModelScores` que consulta a lista pública da OpenRouter para os outros provedores, `DiscoveredModel`/`ModelEntry`/`ModelView` com `scores`, controller de `/v1/models` com `scores_info` e a rota de modelos de áudio. Propriedade `AGENT_MODEL_SCORES`.
- **Front:** `ModelSelect`, `mappers` (ordenação), `flow.ts`, `Sidebar` e `ChannelEditor` (sugestões de áudio).
- **Docs:** coleção da API, guia do playground e de configuração.
- **Rede:** uma chamada pública a mais à OpenRouter, a cada expiração do cache da descoberta, quando há provedor ativo e `AGENT_MODEL_SCORES` não está desligado.
