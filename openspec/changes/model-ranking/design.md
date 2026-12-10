# Design

## Context

- **Descoberta:** `OpenAiCompatibleModelLister` já lê de `GET {base}/models` o preço (`ModelPricing`), as modalidades e `supported_parameters`. `ModelDiscovery` guarda a lista de cada provedor em cache (TTL `agent.llm.discovery.ttl`) e serve `GET /v1/models` por `ModelCatalog`.
- **O que a OpenRouter devolve:** cada modelo tem `benchmarks.artificial_analysis` (`intelligence_index` de 0 a 100, preenchido em cerca de metade dos modelos) e `benchmarks.design_arena`. A lista aceita `sort=most-popular` (tokens processados na semana). A rota é pública: responde sem chave.
- **Outros provedores** (OpenAI, Anthropic, Gemini, xAI direto) não informam nota nem preço; os mesmos modelos aparecem na OpenRouter como `<criador>/<nome>`.
- **Front:** `sortModels` já agrupa por favoritos, só texto antes de imagem e preço. As sugestões de áudio são constantes em `flow.ts` (`TRANSCRIPTION_MODELS`, `SPEECH_MODELS`).

## Goals / Non-Goals

**Goals:**
- Nota de inteligência e popularidade por modelo, sem configuração e sem guardar dados de terceiros no repositório.
- Os modelos dos outros provedores com nota e preço, para entrarem no custo-benefício.
- Ordenação por custo-benefício, qualidade, popularidade e preço, com os gratuitos à parte e o crédito às fontes.
- Sugestões de áudio com recomendados, a partir de uma lista do projeto.

**Non-Goals:**
- Nota específica de tools ou de áudio.
- Pesos configuráveis no custo-benefício.

## Decisions

- **Notas ao vivo, pela descoberta, em vez de uma tabela no repositório.** A Artificial Analysis não permite redistribuir os dados; lidos da OpenRouter por cada servidor, como o preço, eles não são redistribuídos pelo projeto. Também dispensa o script de atualização e a ligação manual de nomes.
  - Alternativa descartada: tabela de LMArena e BFCL (licenças abertas). Exigiria script, ligação de nomes e atualização manual; fica como opção para uma nota de tools.
- **`ModelScores(Integer intelligence, Integer popularity)` ao lado de `ModelPricing`**, em `DiscoveredModel` e `ModelEntry`, e `scores` no JSON, `null` sem nenhum dos dois.
- **Popularidade numa segunda chamada** (`?sort=most-popular`) feita pelo lister da OpenRouter junto com a lista: só os ids e a posição. Se ela falhar, a lista sai sem popularidade, sem falhar a descoberta.
- **Outros provedores pela lista pública.** Um `OpenRouterReference` busca `https://openrouter.ai/api/v1/models` (e o top semanal) sem chave, com o mesmo TTL e o mesmo timeout da descoberta, e completa os modelos dos provedores `openai`, `anthropic`, `gemini` e `xai` pelo tipo do provedor: `openai/`, `anthropic/`, `google/`, `x-ai/` mais o nome. Quando a OpenRouter já é um provedor ativo, reaproveita a lista dela, sem segunda consulta. Preço só entra quando o provedor não informa.
  - `AGENT_MODEL_SCORES` (`openrouter` padrão, `off`) desliga a consulta para quem não quer chamada externa a mais.
- **Custo-benefício no front:** `inteligência / preço combinado`, com o combinado em 3 de entrada para 1 de saída, como a Artificial Analysis usa. Sem nota ou sem preço, o modelo vai para o fim do grupo.
- **Gratuitos:** preço de entrada e saída zero. Ficam numa seção fechada no fim, em todas as ordens.
- **Áudio:** `audio-models.json` em `resources`, escrito à mão (só ids, recomendado e uma nota nossa), servido por `GET /models/audio`. O front troca as constantes por essa lista e cai nelas se a rota falhar.
- **Crédito:** `scores_info` lista Artificial Analysis (artificialanalysis.ai) e OpenRouter (openrouter.ai/models); o rodapé do seletor mostra os links.

## Risks / Trade-offs

- **Dado de terceiro pode mudar ou sumir** da lista da OpenRouter. Os campos são lidos com tolerância: sem eles, o seletor ordena como hoje.
- **Nomes diferentes entre o provedor direto e a OpenRouter** (datas, sufixos como `-latest`) deixam alguns modelos sem nota. Sem ligação manual: o modelo só fica sem nota.
- **Inteligência geral não mede tools nem conversa.** É o melhor sinal aberto disponível hoje; a nota de tools fica para depois.
- **Termos:** o uso é exibição com crédito, a partir da API que a própria OpenRouter oferece. Se a OpenRouter ou a Artificial Analysis pedirem outra forma de crédito, muda só o rodapé.
- **Chamada externa a mais** para quem não usa a OpenRouter. Pública, em cache e desligável.
