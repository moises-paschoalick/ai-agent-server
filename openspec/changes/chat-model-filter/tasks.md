## 1. Modalidades de saída na descoberta

- [ ] 1.1 Acrescentar `outputModalities` a `DiscoveredModel` e `ModelEntry`, e `output_modalities` ao item de `GET /v1/models`, com `null` quando não se sabe. Testar no teste de `/v1/models`, inclusive um modelo declarado com `null`
- [ ] 1.2 Em `OpenAiCompatibleModelLister`, preencher `outputModalities` com `architecture.output_modalities`, deixar fora os modelos sem `text` na saída e acrescentar `imagen` a `NOT_CHAT`. Pelo nome, sem modalidades, marcar `grok-*-image` com `text` e `image`. Testar com saída só `image`, `text` e `image`, só `text` com entrada `text`, `image` e `file` (continua, com as modalidades) e `grok-2-image` sem modalidades
- [ ] 1.3 Em `GeminiModelLister.toModel`, descartar os nomes que começam com `imagen` e marcar `gemini-*-image` com `text` e `image`. Testar com os três modelos do cenário da spec

## 2. Aviso no playground

- [ ] 2.1 Acrescentar `output_modalities` a `ModelInfo`, a etiqueta "image output" nos itens do `ModelSelect` e o aviso "This model also generates images, but only its text reply is used here." com o modelo escolhido. Testar a regra do aviso em `mappers` e conferir com `npm run typecheck` e `npm test`

## 3. Motivo da falha no log

- [ ] 3.1 Criar o `SecretMasker`, com as chaves dos provedores ativos registradas pelo `ProviderRegistry`, a máscara depois de `key=` e `Bearer ` e o corte em 500 caracteres. Testar cada caso, inclusive sem chaves registradas
- [ ] 3.2 Em `LlmFailures`, logar o modelo, o tipo e a mensagem mascarada, com `classify(e, usage, model)` usado pelo `AgentRunner` e pelo `MediaReader`. Testar com `ListAppender` que o log tem o motivo e não tem a chave, e que a resposta ao cliente continua igual

## 4. Documentação e conferência

- [ ] 4.1 Acrescentar `output_modalities` em `docs/collection/generate.py`, regenerar a coleção e citar o aviso no guia do playground (inglês e português)
- [ ] 4.2 Rodar `./gradlew test`, `npm test` e `openspec validate chat-model-filter --strict` sem erros
- [ ] 4.3 Com a OpenRouter real, conferir que `GET /v1/models` lista `google/gemini-nano-banana-3` com `output_modalities` contendo `image`, que um modelo de saída só `image` não aparece e que um modelo que lê imagem continua com `image` na entrada
- [ ] 4.4 Na tela, escolher o nano-banana e conferir o aviso e uma resposta em texto; escolher um modelo que a conta não tem e conferir que o log mostra o motivo do provedor, sem a chave
