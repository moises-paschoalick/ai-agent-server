# Design

## Context

Ver proposal.md (Why) e os specs desta change.

- **Mensagem:** `ai.agent.memory.StoredMessage` é um record com um único `content` de texto. O Postgres grava o record inteiro como `json` (`messages.body`, lido com `Json.read(..., StoredMessage.class)`); o store em memória guarda o objeto. Um campo novo no record não exige migration.
- **Entrada:** `POST /chat` → `ChatController` → `ChatService.chat(conversationId, prompt, assistantId[, stream])` → `StoredMessage.user(...)`. No `/v1`, `api.v1.MessageInput.parse` é usado por `POST /v1/threads/{id}/messages`, `POST /v1/threads` (`messages`), `POST /v1/threads/runs` e `additional_messages` (`RunRequests`), e hoje recusa `attachments` e partes que não são `text`. Em `POST /v1/threads`, as mensagens são validadas antes de criar a thread.
- **Saída:** `GET /threads/{id}/history` devolve `HistoryItem(role, content)` (`ThreadController`); o `/v1` usa `api.v1.dto.MessageView` só com partes de texto; o título do resumo vem de `ConversationHistory` (primeiro texto do usuário).
- **Motor:** `engine.MessageMapper` monta `UserMessage.from(text)`. O LangChain4j 1.21 tem `UserMessage.from(List<Content>)` e `ImageContent.from(String base64, String mimeType)`, aceitos pelos três tipos de provedor.
- **Erros:** `engine.LlmFailures` traduz falhas do provedor em `rate_limit_exceeded`, `timeout` ou `server_error`, sem a mensagem original do provedor.
- **Front:** `ChatContainer.tsx` tem o campo de texto e chama `onSendMessage(text)`; `App.tsx` envia por `apiService.sendMessage`/`sendMessageStream` e monta o histórico a partir de `getThreadHistory`; `MessageItem.tsx` mostra a mensagem; existe um `Modal.tsx`.
- **Proxy:** `frontend/nginx.conf.template` não define `client_max_body_size` (padrão do nginx: 1 MB); `docker/single/nginx.conf.template` define 10 MB.

## Goals / Non-Goals

**Goals:**
- Uma única regra de validação de imagem, usada pelo `/chat` e pelo `/v1`.
- Mensagens antigas (sem imagens) continuam lidas e enviadas ao modelo exatamente como hoje.
- O front recusa no cliente o que o backend recusaria, para não subir 20 MB à toa.

**Non-Goals:**
- Reduzir ou converter imagens (redimensionar, recomprimir, converter para JPEG).
- Conferir se os bytes batem com o tipo declarado no data URL (magic bytes). O provedor recusa o que não conseguir ler.
- Endpoint para buscar uma imagem isolada, e arrastar e soltar no front.
- Tirar a imagem dos turnos seguintes para economizar tokens.

## Decisions

### D1. Imagens como lista no `StoredMessage`

`StoredMessage` ganha `List<MessageImage> images`, com `record MessageImage(String mimeType, String data)` (`data` em base64, sem o prefixo `data:`). O construtor compacto troca `null` por `List.of()`, então um `body` antigo sem o campo é lido como sem imagens. `StoredMessage.user(threadId, content, images)` passa a existir ao lado do `user(threadId, content)` atual; `toDataUrl()` em `MessageImage` remonta o data URL para as respostas.

- **Por quê:** mantém `content` como o texto (o que o resto do código já lê: título, `/v1`, histórico) e põe as imagens ao lado.
- **Alternativa:** trocar `content` por uma lista de partes. Mais fiel ao formato da OpenAI, mas mexe em toda leitura de `content` e em todo `body` já gravado.

### D2. Validação única de data URL

Nova classe `ai.agent.memory.ImageInputs` com `List<MessageImage> parse(List<String> dataUrls, String param)`:

1. mais de 4 → `ValidationException("A message accepts at most 4 images.", param)`;
2. cada item precisa casar com `^data:(image/(png|jpeg|webp|gif));base64,(.+)$`; URL `http(s)` → `"Only data URLs (data:image/...;base64,...) are supported for images."`; outro tipo → mensagem com os tipos aceitos;
3. `Base64.getDecoder().decode` (falha → base64 inválido) e tamanho decodificado acima de 5 MB → `"Each image must be at most 5 MB."`.

O `/chat` passa `param` `images`; o `MessageInput` passa `content`. Limites como constantes; não viram configuração agora.

- **Alternativa:** validar no controller de cada rota. Duplicaria as regras entre `/chat` e as quatro entradas do `/v1`.

### D3. `/chat` com `images`

`ChatPromptRequest` ganha `List<String> images`. `ChatController` exige `conversation_id` e `prompt` ou `images` não vazia, e valida as imagens antes de chamar o serviço, então nada é gravado se forem inválidas. `ChatService.chat` recebe a lista já validada (com e sem streaming). `prompt` ausente vira texto vazio.

### D4. Leitura devolve o data URL completo

`HistoryItem` ganha `images: List<String>` (data URLs, sempre presente, vazia quando não há imagem). `MessageView` monta a parte de texto (quando o texto não é vazio) e uma parte `{"type":"image_url","image_url":{"url","detail":"auto"}}` por imagem. `MessageInput` aceita a parte `image_url` (lê `image_url.url`; `detail` é aceito e ignorado) só com `role` `user`.

- **Por quê:** é o que a proposta deixou para o design. Com os limites (4 × 5 MB), uma conversa de playground fica em poucos MB, e o front já precisa dos dados para mostrar a miniatura. Uma referência exigiria uma rota nova e um segundo pedido por imagem.
- **Alternativa:** `images` com uma URL `/threads/{id}/messages/{msg}/images/{n}`. Melhor para conversas longas com muitas imagens; dá para adicionar depois sem quebrar o formato, trocando o data URL por essa URL.

### D5. Mapeamento para o LangChain4j

Em `MessageMapper.toChatMessage`, `USER` sem imagens continua `UserMessage.from(content)`. Com imagens: `UserMessage.from(List<Content>)` com `TextContent.from(content)` (só quando o texto não está em branco) seguido de `ImageContent.from(data, mimeType)` por imagem.

- **Por quê manter o caminho atual sem imagens:** os testes e os provedores continuam recebendo exatamente a mesma mensagem de hoje.

### D6. Título do resumo

`ConversationHistory` usa o texto da primeira mensagem do usuário; quando ele está vazio e a mensagem tem imagem, o título é `[image]`.

### D7. Front

- `services/mappers.ts` ganha funções puras e testáveis: `checkImage(file, current)` (tipo, 5 MB, máximo 4) → motivo ou `null`.
- `ChatContainer.tsx`: estado `attachments: string[]` (data URLs via `FileReader.readAsDataURL`), botão de anexar com `<input type="file" accept="image/png,image/jpeg,image/webp,image/gif" multiple>`, `onPaste` lendo `clipboardData.files`, prévias com botão de remover e mensagem de erro do limite. `onSendMessage(text, images)`; o envio fica habilitado com texto ou imagem.
- `services/api.ts`: `sendMessage` e `sendMessageStream` recebem `images` e só incluem o campo quando a lista não é vazia (o corpo das mensagens só de texto não muda).
- `types.ts`: `Message.images?: string[]`. `App.tsx` preenche na mensagem otimista e ao mapear o histórico.
- `MessageItem.tsx`: miniaturas (altura fixa, `object-cover`); clicar abre o `Modal` com a imagem.

### D8. Limites de tamanho no caminho

- `client_max_body_size 30m;` em `frontend/nginx.conf.template` (bloco `/api/`) e em `docker/single/nginx.conf.template` (hoje 10m).
- Vite dev: o proxy do `vite.config.ts` não limita o corpo; nada a mudar.
- Spring/Tomcat: corpo JSON não passa pelo `maxPostSize` (só formulários). O Jackson limita o tamanho de uma string; um data URL de 5 MB tem ~6,7 M caracteres, abaixo do limite padrão. Um teste com 4 imagens de 5 MB confirma (tasks).

## Risks / Trade-offs

- [Modelo sem visão recebe imagem e o usuário vê só `server_error` genérico, porque a tradução de erros esconde a mensagem do provedor] → aceito nesta change (o spec mantém a tradução de erros); o log do servidor registra o status do provedor. Se incomodar, uma change futura pode criar um código `unsupported_input`.
- [Custo: a imagem é reenviada ao modelo em todo turno seguinte] → documentado no README; o limite de 4 × 5 MB contém o pior caso.
- [Memória e banco: o store em memória guarda as imagens no heap; no Postgres, linhas de até ~27 MB] → limites da D2; para uso em volume, a evolução é a referência da D4 com arquivos fora da mensagem.
- [Histórico pesado no front para threads com muitas imagens] → aceito para o playground; evolução prevista na D4.
- [Data URL com bytes que não são do tipo declarado] → o provedor recusa; cai no mesmo caminho de erro do primeiro risco.

## Migration Plan

Sem migration: mensagens antigas são lidas com `images` vazia. O deploy precisa levar junto a mudança dos `nginx.conf.template`, senão mensagens com imagem acima de 1 MB recebem 413 do proxy do front. Para desfazer, basta voltar a versão: `persistence.Json` ignora campos desconhecidos na leitura, então a versão anterior lê as mensagens gravadas com imagem e só perde as imagens (mensagens só com imagem viram texto vazio).
