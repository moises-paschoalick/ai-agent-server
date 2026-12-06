# Tasks

## 1. Armazenamento de mídia

- [x] 1.1 Criar `media.MediaStore` (`save`, `find`, `deleteThread`), `MediaItem`, `MediaContent` e o enum de tipo (`image`, `audio`), mais a `InMemoryMediaStore` (design D1, D7); verificar com um contrato de testes compartilhado (gravar e ler os mesmos bytes e MIME, id `med_...`, ids diferentes para bytes iguais, `deleteThread` remove só a mídia da thread)
- [x] 1.2 Criar `V3__media.sql` e `PostgresMediaStore` (design D1); verificar rodando o mesmo contrato com Testcontainers e conferindo que apagar a linha da thread apaga a mídia em cascata
- [x] 1.3 Registrar os beans nos blocos `Memory` e `Postgres` do `StoreConfiguration`; verificar que a aplicação sobe nos dois modos (testes de contexto existentes e um teste com `AGENT_STORE=postgres`)

## 2. Imagens das mensagens como referência

- [x] 2.1 `MessageImage(mimeType, data, mediaId)` com `inline`, `stored` e `inMediaStore` (design D3); `ImageInputs` passa a usar `inline`; verificar com `JsonFormatTest` (ida e volta com `mediaId`) e com o teste do store Postgres lendo um `body` da `image-input` sem `mediaId` como imagem embutida
- [x] 2.2 `MediaConversationStore` (decorador): grava as imagens embutidas como mídia no `append` e chama `deleteThread` no `delete`; encaixar por baixo do de auditoria nos dois modos (design D2); verificar com testes do decorador (mensagem com 2 imagens vira 2 referências na ordem e 2 mídias da thread; mensagem sem imagem passa igual; `delete` remove a mídia) e com o `ConversationStoreContract`
- [x] 2.3 `MediaResolver` com `bytes`, `dataUrl` e `historyUrl` (design D4); verificar com testes unitários para imagem guardada, embutida e referência sem mídia

## 3. Leitura e envio ao modelo

- [x] 3.1 `MessageMapper` resolve os bytes pelo resolvedor e o `AgentRunner` o repassa (design D4); verificar com `MessageMapperTest` (imagem guardada e embutida viram o mesmo `ImageContent`) e com o teste do `AgentRunner` que confere a imagem no turno seguinte
- [x] 3.2 `MessageView` monta o data URL pelo resolvedor; verificar que os testes do `/v1` com imagem (`ThreadsAndMessagesControllerTest`, `RunsControllerTest`) passam sem mudar as expectativas e que a imagem ficou gravada como mídia
- [x] 3.3 Histórico devolve `/media/{id}` para imagem guardada e data URL para embutida (design D6); verificar com `ThreadControllerTest` cobrindo os cenários "Mensagem com imagem" e "Mensagem antiga com imagem embutida" do spec `sync-api`
- [x] 3.4 Documentar em `docs/collection/generate.py` o novo formato de `images` no histórico e regenerar; verificar que o `openapi.yaml` tem as `$ref` resolvidas e que o exemplo do histórico traz um caminho `/media/...`

## 4. Rota de mídia

- [x] 4.1 `MediaController` com `GET /media/{id}` e os cabeçalhos do design D5; verificar com teste MockMvc: 200 com os mesmos bytes, `Content-Type`, `Cache-Control` com `private` e `immutable` e `nosniff`; 404 `not_found` para id desconhecido; 401 sem chave; `POST /media` não é 2xx; 404 depois de `DELETE /threads/{id}` e de `DELETE /v1/threads/{id}`
- [x] 4.2 Teste de restart com Postgres: imagem enviada, store reaberto, `GET /media/{id}` devolve a mesma imagem e o motor envia a imagem de novo (cenário "Imagem depois do restart" do spec `persistence`)
- [x] 4.3 Documentar `GET /media/{id}` em `docs/collection/generate.py` (resposta binária, 404, cache) e regenerar; verificar como na 3.4

## 5. Front

- [x] 5.1 `mediaSrc(url)` em `services/mappers.ts` e o seu uso no mapeamento do histórico em `App.tsx` (design D6); verificar com `mappers.test.ts` (`/media/med_x` vira `/api/media/med_x`, data URL fica igual) e `npm run typecheck`
- [x] 5.2 Conferir no navegador: enviar uma imagem, recarregar a thread e ver a miniatura e a ampliação vindo de `/api/media/...`

## 6. Verificação integrada

- [x] 6.1 Rodar `openspec validate media-store --strict`, `cd backend && ./gradlew test` e `cd frontend && npm test && npm run typecheck && npm run build`; todos devem passar
- [x] 6.2 Rodar o E2E e confirmar que os flows existentes passam sem mudança
- [x] 6.3 Smoke real com `openrouter:google/gemini-3-flash-preview` e `AGENT_STORE=postgres`: enviar uma imagem, perguntar de novo sem imagem, reiniciar o backend e perguntar mais uma vez; o modelo continua respondendo sobre a imagem e o histórico a mostra

## Workflow follow-up

- Arquivar a `image-input` antes desta change, porque os deltas de `sync-api` partem dos requisitos que ela acrescenta.
- Arquivar com `/opsx:archive media-store`, atualizando `media-store` (novo), `sync-api` e `persistence`.
