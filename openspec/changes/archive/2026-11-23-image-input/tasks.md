# Tasks

## 1. Modelo e validação de imagem

- [x] 1.1 Adicionar `MessageImage(mimeType, data)` com `toDataUrl()` e o campo `images` em `StoredMessage`, com `null` → lista vazia e o factory `user(threadId, content, images)` (design D1); verificar com teste de ida e volta pelo `persistence.Json` (com e sem `images`) e com o teste do store Postgres lendo um `body` antigo sem o campo
- [x] 1.2 Criar `ImageInputs.parse(dataUrls, param)` com as regras de quantidade, tipo, data URL, base64 e 5 MB (design D2); verificar com testes unitários cobrindo cada cenário de "Validação de imagens da mensagem" do spec `sync-api`

## 2. Envio ao modelo

- [x] 2.1 Mapear `USER` com imagens para `UserMessage` com `TextContent` + `ImageContent` em `MessageMapper`, sem mudar o caminho sem imagens (design D5); verificar com testes do mapper (texto + imagem, só imagem, sem imagem igual a hoje) e com um teste do motor que confere a imagem de novo no turno seguinte (spec `agent-engine`)
- [x] 2.2 Confirmar que a recusa do provedor numa chamada com imagem segue a tradução de erros existente e mantém a mensagem do usuário gravada; verificar com teste do motor usando um provedor falso que falha com 400

## 3. Contrato síncrono

- [x] 3.1 Aceitar `images` em `ChatPromptRequest`/`ChatController`, validar antes de gravar e repassar ao `ChatService` com e sem streaming (design D3); verificar com testes de controller dos cenários "Só imagem", "Sem prompt e sem imagem" e de imagem inválida sem alterar o histórico
- [x] 3.2 Devolver `images` em `GET /threads/{id}/history` e usar `[image]` no título do resumo para a primeira mensagem só com imagem (design D4, D6); verificar com os testes de `ThreadController` e de `ConversationHistory` para os cenários novos do spec `sync-api`
- [x] 3.3 Teste de corpo grande: `POST /chat` com 4 imagens de quase 5 MB passa pelo Spring sem erro de tamanho (design D8); verificar com teste de integração do controller
- [x] 3.4 Documentar `images` no `/chat` e no histórico em `docs/collection/` (OpenAPI, referência, Postman via `generate.py`), com exemplo; verificar que o `openapi.yaml` é válido e a coleção regenerada traz o exemplo

## 4. Contrato /v1

- [x] 4.1 Aceitar partes `image_url` em `MessageInput` só para `role` `user`, recusando URL externa, `image_file`, imagem em mensagem `assistant` e partes inválidas (design D4); verificar com testes de `MessagesController`, `ThreadsController` (thread não criada com imagem inválida) e de run com `additional_messages` com imagem
- [x] 4.2 Montar as partes `image_url` em `MessageView` depois da parte de texto, sem parte de texto quando a mensagem só tem imagem; verificar com testes de `GET /v1/threads/{id}/messages` para os cenários do spec `v1-threads-messages`
- [x] 4.3 Atualizar a documentação do `/v1` em `docs/collection/` (parte `image_url` aceita e devolvida); verificar como na 3.4

## 5. Front

- [x] 5.1 Adicionar `images` em `Message`, em `sendMessage`/`sendMessageStream` (só quando não vazia) e no mapeamento do histórico, e a função `checkImage` (design D7); verificar com `api.test.ts` (corpo sem `images` quando não há imagem, com `images` quando há) e `mappers.test.ts` (tipo, 5 MB, quinta imagem)
- [x] 5.2 Anexar, colar, prévias removíveis, mensagem de limite e envio só com imagem no `ChatContainer.tsx` (design D7); verificar com `npm run typecheck` e manualmente no navegador os cenários de "Anexar imagens à mensagem" e "Limites de imagem checados no front"
- [x] 5.3 Miniaturas em `MessageItem.tsx` e ampliação no `Modal`, na mensagem enviada e ao reabrir a thread; verificar manualmente os cenários de "Imagens no histórico da conversa"
- [x] 5.4 `client_max_body_size 30m` em `frontend/nginx.conf.template` e `docker/single/nginx.conf.template` (design D8); verificar subindo a imagem do front e a imagem única e enviando 4 imagens de quase 5 MB sem 413

## 6. Verificação integrada

- [x] 6.1 Rodar `openspec validate image-input --strict`, `cd backend && ./gradlew test` e `cd frontend && npm test && npm run typecheck && npm run build`; todos devem passar
- [x] 6.2 Rodar o E2E e confirmar que os flows só de texto passam sem mudança
- [x] 6.3 Smoke real com `OPENROUTER_API_KEY`: pelo front, com o modelo `openrouter:google/gemini-3-flash-preview`, enviar uma imagem com "descreva a imagem", receber uma descrição coerente, mandar uma pergunta de seguimento sem imagem e ver que o modelo ainda responde sobre ela; repetir uma vez com `stream` desligado

## Workflow follow-up

- Arquivar com `/opsx:archive`, atualizando `sync-api`, `v1-threads-messages`, `agent-engine` e `web-frontend`.
