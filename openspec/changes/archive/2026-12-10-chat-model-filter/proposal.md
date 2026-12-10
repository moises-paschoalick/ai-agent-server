# Proposal

## Why

No playground, o seletor de modelos mostra modelos que geram imagem, como `openrouter:google/gemini-nano-banana-3`. A API só usa a resposta em texto, então quem escolhe um deles espera uma imagem que não vem, e nada na tela explica isso. Quando a chamada falha, o log só diz `InvalidRequestException`, sem o motivo. Foi o que aconteceu com `openai:gpt-5.6-luna`.

## What Changes

- **Modelos que só geram imagem saem da descoberta:** um modelo sem `text` na saída (por exemplo `gpt-image-*`, `dall-e-*`, `imagen-*` ou modelos do OpenRouter com saída só `image`) não entra na lista de modelos de chat.
- **Modelos que geram imagem e texto continuam,** marcados: `GET /v1/models` passa a ter `output_modalities` (por exemplo `["text","image"]`), e `null` quando o provedor não informa.
- **Aviso no playground:** escolhido um modelo com `image` na saída, o seletor avisa que ele também gera imagens, mas que ali só a resposta em texto é usada. A lista marca esses modelos com uma etiqueta.
- **Leitura de imagem e PDF continua:** modelos que recebem imagem ou arquivo e respondem em texto seguem na lista, com as mesmas modalidades de entrada, porque servem para ler imagens, PDFs e fazer OCR.
- **Modelos sem suporte a tools:** a descoberta guarda se o modelo aceita tools (`supports_tools` em `GET /v1/models`, pelo `supported_parameters` do OpenRouter, e `null` quando não se sabe). Com um modelo que não aceita, a execução vai sem as tools do sistema, para que o projeto funcione sem tools. Se o assistant declarou tools, a execução falha com o erro `tools_not_supported`, que diz isso. Quando o provedor recusa tools de um modelo marcado como compatível (o `gemini-nano-banana-3` faz isso), o servidor guarda o modelo como sem suporte e tenta de novo sem as tools do sistema. No playground, o seletor marca esses modelos e avisa.
- **Ordem por texto e preço:** a descoberta guarda o preço por token que o provedor informa (o OpenRouter informa), e `GET /v1/models` ganha `pricing` (`input` e `output` em US$ por 1M tokens, ou `null`). No seletor, depois dos favoritos, vêm primeiro os modelos que respondem só texto e depois os que também geram imagem; em cada grupo, do mais barato (entrada + saída) ao mais caro, e os sem preço no fim. O card mostra o preço.
- **Log da falha:** quando uma chamada ao modelo falha, o log passa a trazer o modelo, o tipo do erro e a mensagem do provedor, sem as chaves de API e cortada num tamanho máximo. A resposta ao cliente não muda.

**Fora do escopo:** devolver as imagens geradas por esses modelos no chat; mudar a ferramenta `generate_image` ou `AGENT_IMAGE_MODEL`; mostrar o motivo da falha na tela.

## Capabilities

### New Capabilities

Nenhuma.

### Modified Capabilities
- `llm-providers`: a descoberta descarta os modelos que só geram imagem e guarda as modalidades de saída dos outros.
- `v1-models`: o objeto de modelo ganha `output_modalities`.
- `web-frontend`: etiqueta e aviso para modelos que também geram imagem.
- `agent-engine`: nova requisição para o motivo da falha do modelo no log, sem segredos, e outra para modelos sem suporte a tools.

## Impact

- **Backend:** `DiscoveredModel` e `ModelEntry` (modalidades de saída), `OpenAiCompatibleModelLister`, `GeminiModelLister`, o controller de `/v1/models` e `LlmFailures`, com os testes de cada um. `docs/collection` regenerada.
- **API:** campo novo em `GET /v1/models`; nenhum campo removido.
- **Front:** `ModelSelect`, o tipo `ModelInfo` e o aviso de tools no editor de assistant e no painel lateral.
- **Engine:** `AgentRunner` deixa as tools do sistema de fora para modelos sem suporte; novo código de falha `tools_not_supported` (HTTP 400).
