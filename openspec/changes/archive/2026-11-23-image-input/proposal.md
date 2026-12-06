# Proposal

## Why

Modelos como `google/gemini-3-flash-preview` (via OpenRouter) leem imagens, mas o servidor só trata texto: `POST /chat` recebe apenas `prompt`, a mensagem gravada tem um único `content` de texto, o motor monta `UserMessage.from(texto)`, e o `/v1` recusa de propósito partes de imagem e `attachments`. Não há como testar visão pelo playground nem pela API. O LangChain4j já aceita `UserMessage` com texto e imagem (inclusive base64) nos três tipos de provedor, e a mensagem é gravada como `json` no Postgres, então a imagem cabe no modelo atual sem migration.

## What Changes

- **Imagem inline na mensagem do usuário:** a mensagem passa a carregar, além do texto, uma lista de imagens (tipo MIME e dados em base64), gravada no próprio corpo da mensagem. Não há armazenamento de arquivos separado.
- **Limites:** PNG, JPEG, WebP e GIF; até 5 MB por imagem e até 4 imagens por mensagem. Fora disso, 400 `invalid_request` com o motivo.
- **`POST /chat`** aceita `images` ao lado de `prompt`, também com `stream: true`. Uma mensagem pode ter só imagem.
- **`POST /v1/threads/{id}/messages`** passa a aceitar partes `{"type":"image_url","image_url":{"url":"data:<mime>;base64,..."}}`. URLs `http(s)` e `attachments` continuam recusados. **BREAKING** só para quem dependia do 400 em partes de imagem.
- **Leitura:** o objeto `thread.message` e o histórico do contrato síncrono devolvem as imagens da mensagem. Se o histórico leva os dados completos ou uma referência para buscar sob demanda fica para o design.
- **Motor:** a mensagem do usuário com imagem vai ao modelo como texto mais imagens, em todas as chamadas seguintes da conversa (o histórico inteiro é reenviado, como hoje).
- **Modelo sem visão:** o erro do provedor chega ao cliente pela tradução de erros que já existe. Não há verificação prévia.
- **Front:** botão de anexar e colar imagem (Ctrl+V) na caixa de mensagem, prévia removível antes do envio e miniatura na mensagem do histórico.
- **Validação:** smoke real com `openrouter:google/gemini-3-flash-preview` descrevendo uma imagem.

Fora desta change: armazenamento de arquivos (`/v1/files`, `image_file`), imagens por URL externa, imagens geradas pelo modelo, imagem em resultado de tool e marcação de modelos com visão no catálogo.

## Capabilities

### New Capabilities

Nenhuma. Imagem é parte da mensagem, já coberta pelas capabilities abaixo.

### Modified Capabilities

- `sync-api`: `POST /chat` aceita imagens, e o histórico de conversa as devolve.
- `v1-threads-messages`: criação de mensagem aceita partes `image_url` com data URL; o objeto `thread.message` devolve as partes de imagem.
- `agent-engine`: a mensagem do usuário é enviada ao modelo com texto e imagens.
- `web-frontend`: anexar, colar e pré-visualizar imagens no envio, e mostrá-las no histórico.

## Impact

- **Backend:** `StoredMessage` (lista de imagens), `MessageMapper` (`TextContent` + `ImageContent`), `ChatPromptRequest` e `ChatService`, `api.v1.MessageInput` e o mapeamento do objeto de mensagem, as três implementações de `ConversationStore` (o corpo `json` absorve o campo novo, sem migration).
- **Front:** `ChatContainer.tsx` (entrada), `MessageItem.tsx` e `HistoryView.tsx` (exibição), `services/api.ts`, `services/sse.ts`, `types.ts`.
- **Proxy:** o `frontend/nginx.conf.template` não define `client_max_body_size`, então vale o padrão do nginx de 1 MB, abaixo do limite planejado. A imagem única (`docker/single/nginx.conf.template`) está em 10 MB. Os dois precisam comportar 4 imagens de 5 MB em base64. O limite de tamanho de requisição do Spring também precisa ser conferido.
- **Custo e armazenamento:** cada imagem é reenviada ao modelo em todos os turnos seguintes e ocupa espaço no corpo da mensagem gravada.
- **Docs:** `docs/collection/` (OpenAPI, Postman, referência) e o exemplo de `/chat` com imagem.
- **Independência:** não depende da change `model-discovery`.
