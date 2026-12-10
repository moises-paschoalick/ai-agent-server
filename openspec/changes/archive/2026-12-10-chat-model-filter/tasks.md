## 1. Modalidades de saída na descoberta

- [x] 1.1 Acrescentar `outputModalities` a `DiscoveredModel` e `ModelEntry`, e `output_modalities` ao item de `GET /v1/models`, com `null` quando não se sabe. Testar no teste de `/v1/models`, inclusive um modelo declarado com `null`
- [x] 1.2 Em `OpenAiCompatibleModelLister`, preencher `outputModalities` com `architecture.output_modalities`, deixar fora os modelos sem `text` na saída e acrescentar `imagen` a `NOT_CHAT`. Pelo nome, sem modalidades, marcar `grok-*-image` com `text` e `image`. Testar com saída só `image`, `text` e `image`, só `text` com entrada `text`, `image` e `file` (continua, com as modalidades) e `grok-2-image` sem modalidades
- [x] 1.3 Em `GeminiModelLister.toModel`, descartar os nomes que começam com `imagen` e marcar `gemini-*-image` com `text` e `image`. Testar com os três modelos do cenário da spec

## 2. Aviso no playground

- [x] 2.1 Acrescentar `output_modalities` a `ModelInfo`, a etiqueta "image output" nos itens do `ModelSelect` e o aviso "This model also generates images, but only its text reply is used here." com o modelo escolhido. Testar a regra do aviso em `mappers` e conferir com `npm run typecheck` e `npm test`

## 3. Motivo da falha no log

- [x] 3.1 Criar o `SecretMasker`, com as chaves dos provedores ativos registradas pelo `ProviderRegistry`, a máscara depois de `key=` e `Bearer ` e o corte em 500 caracteres. Testar cada caso, inclusive sem chaves registradas
- [x] 3.2 Em `LlmFailures`, logar o modelo, o tipo e a mensagem mascarada, com `classify(e, usage, model)` usado pelo `AgentRunner` e pelo `MediaReader`. Testar com `ListAppender` que o log tem o motivo e não tem a chave, e que a resposta ao cliente continua igual

## 5. Modelos sem suporte a tools

- [x] 5.1 Acrescentar `supportsTools` a `DiscoveredModel` e `ModelEntry` e `supports_tools` ao item de `GET /v1/models` (`null` quando não se sabe), preenchido pelo `supported_parameters` do OpenRouter. Testar no lister e no teste de `/v1/models`
- [x] 5.2 Criar o `ToolSupport`, que diz se um modelo (ou alias) recusa tools pela lista em cache da descoberta ou por uma recusa já vista, e reconhece a recusa do provedor pela mensagem. Testar cada caso
- [x] 5.3 No `AgentRunner`, mandar sem as tools do sistema e internas quando o modelo recusa tools; com tools declaradas, falhar com `tools_not_supported` (HTTP 400); numa recusa do provedor, guardar o modelo e repetir sem as tools do sistema, ou falhar se houver tools declaradas. Testar os três casos
- [x] 5.4 No front, acrescentar `supports_tools` a `ModelInfo`, a etiqueta "no tools" no `ModelSelect` e o aviso, que pede para tirar as tools quando o assistant ou a configuração global tem tools. Testar a regra em `mappers`
- [x] 5.5 Documentar `supports_tools` e `tools_not_supported` na coleção e no guia

## 6. Ordem por texto e preço

- [x] 6.1 Acrescentar `pricing` (`input` e `output` em US$ por 1M tokens) a `DiscoveredModel`, `ModelEntry` e ao item de `GET /v1/models`, preenchido pelo `pricing` do OpenRouter, com `null` sem preço ou com preço negativo. Testar no lister e no teste de `/v1/models`
- [x] 6.2 No front, ordenar cada provedor por favoritos, depois só texto antes de quem também gera imagem, depois preço (entrada + saída) do menor ao maior, sem preço no fim, e mostrar o preço no card. Testar em `mappers`
- [x] 6.3 Documentar `pricing` na coleção e a ordem no guia

## 4. Documentação e conferência

- [x] 4.1 Acrescentar `output_modalities` em `docs/collection/generate.py`, regenerar a coleção e citar o aviso no guia do playground (inglês e português)
- [x] 4.2 Rodar `./gradlew test`, `npm test` e `openspec validate chat-model-filter --strict` sem erros
- [x] 4.3 Com a OpenRouter real, conferir que `GET /v1/models` lista `google/gemini-nano-banana-3` com `output_modalities` contendo `image`, que um modelo de saída só `image` não aparece e que um modelo que lê imagem continua com `image` na entrada
- [x] 4.4 Na tela, escolher o nano-banana e conferir o aviso e uma resposta em texto; escolher um modelo que a conta não tem e conferir que o log mostra o motivo do provedor, sem a chave
