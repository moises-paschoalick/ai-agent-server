# Design

## Context

- **Descoberta:** cada provedor marca se um modelo é de chat (`DiscoveredModel.chat`).
  - OpenAI e xAI não descrevem os modelos, e a lista `NOT_CHAT` de nomes (`gpt-image`, `dall-e`...) decide.
  - No OpenRouter, que informa `architecture.output_modalities`, basta ter `text` na saída para o modelo contar como de chat. Por isso os modelos de saída só `image` já saem, e os de `text` e `image` (nano-banana, `*-image`) entram sem nenhuma marca.
  - No Gemini, decide o tipo do catálogo do LangChain4j.
- **Modalidades de entrada:** já chegam ao front por `DiscoveredModel.inputModalities`, depois `ModelEntry` e `input_modalities`. O front usa isso nas categorias image e OCR do seletor.
- **Falhas:** `LlmFailures.classify` é estático e loga só `e.getClass().getSimpleName()`, porque a mensagem de alguns clientes pode conter a chave. Ele é chamado em três lugares: `AgentRunner`, `MediaReader` e `ToolGenerator`. Só o `AgentRunner` e o `MediaReader` sabem o modelo.

## Goals / Non-Goals

**Goals:**
- Tirar da descoberta os modelos que só geram imagem, em todos os provedores.
- Manter os que geram texto e imagem, marcados com `output_modalities`, e avisar na tela que só o texto é usado.
- Manter os modelos que leem imagem ou arquivo, como hoje.
- Pôr no log o motivo dado pelo provedor, sem nenhuma chave configurada.

**Non-Goals:**
- Mostrar no chat as imagens que esses modelos geram.
- Classificar modelos declarados.
- Mudar o formato ou o texto dos erros devolvidos ao cliente.

## Decisions

- **`outputModalities` ao lado de `inputModalities`.** Segue o mesmo caminho: `DiscoveredModel`, `ModelEntry` e `output_modalities` no JSON, com `null` quando não se sabe. O OpenRouter informa a saída diretamente. Pelo nome, os modelos `gemini-*-image` e `grok-*-image` ficam com `text` e `image`. Os nomes só de imagem (`gpt-image`, `dall-e`, `imagen`) continuam fora pela lista de nomes, que ganha `imagen`.
  - Alternativa descartada: esconder todos os modelos que geram imagem. Perderia modelos que conversam bem em texto.
- **O aviso fica no front, a partir do dado.** A etiqueta e o aviso aparecem em `ModelSelect` quando `output_modalities` contém `image`. O texto do aviso está na spec, em inglês, como o resto da interface.
- **Mascarar com as chaves reais.** Um `SecretMasker` com as chaves de API dos provedores ativos troca cada ocorrência por `***` e corta o texto em 500 caracteres. Por segurança, também mascara valores depois de `key=` e `Bearer `, para cobrir chaves que o servidor não conhece. O `ProviderRegistry` registra as chaves ao subir.
  - Alternativa descartada: um regex genérico de "parece chave". Deixaria passar formatos novos e apagaria partes úteis da mensagem.
- **Suporte a tools: dado da descoberta mais o que o servidor aprende.** O OpenRouter informa `supported_parameters`; sem `tools` ali, o modelo fica com `supportsTools=false`. Os outros provedores ficam `null`. Como o dado pode estar errado (o `gemini-nano-banana-3` diz aceitar e recusa), uma recusa do provedor que fala de tools ou function calling marca o modelo como sem suporte, em memória, até o servidor reiniciar. A consulta usa só a lista já em cache da descoberta, para não atrasar o chat.
  - Sem suporte e sem tools declaradas: a execução vai sem as tools do sistema e internas; com a recusa vinda do provedor, repete a chamada uma vez assim.
  - Sem suporte e com tools declaradas: falha `tools_not_supported` (HTTP 400), "This model does not support tools. Remove the assistant's tools or choose another model."
  - Alternativa descartada: tirar também as tools declaradas. O assistant pararia de funcionar como foi configurado, sem que o cliente soubesse.
- **Preço em US$ por 1M tokens.** O OpenRouter manda `pricing.prompt` e `pricing.completion` por token, como texto; o servidor converte para 1M tokens, que é como os provedores mostram. Valor negativo (o `openrouter/auto`, de preço variável) ou ausente vira `null`. A ordem usa a soma de entrada e saída; o front decide a ordem, e a API só informa.
- **Modelo no log.** Um `classify(e, usage, model)` passa o modelo para o log; a forma sem modelo continua para o `ToolGenerator`. O log fica `Language model call failed: <modelo> <Tipo>: <mensagem mascarada>`.

## Risks / Trade-offs

- **Nomes novos de modelos de imagem sem modalidade informada** podem escapar da lista de nomes. É o mesmo risco que `NOT_CHAT` já tem: o modelo aparece e falha como hoje, agora com o motivo no log.
- **Um modelo de texto e imagem pode responder só com imagem** a um pedido de imagem. O chat então recebe texto vazio. O aviso deixa isso esperado.
- **Chave que não é de um provedor configurado** (por exemplo, de um proxy na `base-url`) só é mascarada se aparecer depois de `key=` ou `Bearer `. O corte em 500 caracteres limita o resto.
