# Design

## Context

A motivação está em proposal.md, na seção Why. O estado atual, depois da `image-input`:

- `MessageImage(mimeType, data)` fica dentro de `StoredMessage.images`. Ela é serializada pelo `persistence.Json` no `messages.body` (Postgres) ou mantida como objeto (memória).
- As imagens são validadas e decodificadas em `memory.ImageInputs`. Os lugares que usam os bytes são:
  - `engine.MessageMapper.toUserMessage`: `ImageContent.from(data, mime)`;
  - `api.v1.dto.MessageView.of`: `toDataUrl()`;
  - `controller.ThreadController`: `toDataUrl()` no histórico;
  - `memory.ConversationHistory`: só olha se a lista está vazia.
- `persistence.StoreConfiguration` monta os stores por `AGENT_STORE`, envolvendo cada um num decorador de auditoria (`AuditingConversationStore`, ...).
- No Postgres, `messages` e `runs` referenciam `threads (id) ON DELETE CASCADE`. As migrações vão até `V2__audit_ttft.sql`.
- O front usa `BASE_URL = '/api'`. O proxy (Vite ou nginx) acrescenta a chave de API às chamadas `/api/*`, então um `<img src="/api/...">` funciona sem token no navegador.

## Goals / Non-Goals

**Goals:**
- Um formato só para mídia nova (referência por id) que as changes `internal-tools`, `text-to-speech` e `audio-input` possam reaproveitar sem mexer no modelo de dados.
- Nenhuma mudança visível no `/v1`, nem nas regras de validação, nem no que o modelo recebe.
- Mensagens antigas com imagem embutida continuam funcionando sem migração de dados.

**Non-Goals:**
- Deduplicar arquivos iguais (cada mensagem grava o seu).
- Fazer streaming ou `Range` de arquivos grandes (imagens de até 5 MB cabem na memória).
- Limpar mídia órfã fora da remoção da thread.
- Mover para a mídia as imagens das mensagens antigas.

## Decisions

### D1. Interface `MediaStore` com duas implementações, escolhida por `AGENT_STORE`

`media.MediaStore`:
- `save(threadId, kind, mimeType, bytes) → MediaItem`
- `find(id) → Optional<MediaContent>`
- `deleteThread(threadId)`

`MediaItem` tem `id`, `threadId`, `kind`, `mimeType`, `size` e `createdAt`. `MediaContent` é o `MediaItem` mais os bytes. `kind` é um enum `IMAGE` ou `AUDIO`, gravado em minúsculas.

As implementações:
- **`InMemoryMediaStore`:** um `ConcurrentHashMap` por id, mais um índice por thread para a remoção.
- **`PostgresMediaStore`:** tabela `media (id text PK, thread_id text NOT NULL REFERENCES threads (id) ON DELETE CASCADE, kind text NOT NULL, mime_type text NOT NULL, size integer NOT NULL, bytes bytea NOT NULL, created_at bigint NOT NULL)` (segundos, como as outras tabelas), com índice em `thread_id`, na migração `V3__media.sql`.

Os beans ficam nos blocos `Memory` e `Postgres` do `StoreConfiguration`.

Alternativas consideradas:
- **Arquivos em `AGENT_DATA_DIR/media`:** descartada. Na Railway o disco é efêmero sem volume, e a mídia ficaria separada das conversas.
- **S3:** exagero para o volume atual.

### D2. As imagens saem da mensagem num decorador do `ConversationStore`

O `MediaConversationStore` envolve o store real e fica por baixo do de auditoria: `Auditing(Media(InMemory|Postgres))`.
- **`append`:** se a mensagem tem imagens com `data`, ele grava cada uma no `MediaStore` (tipo `image`, bytes decodificados do base64) e repassa uma cópia da mensagem com as referências.
- **`delete`:** repassa e chama `deleteThread`. No Postgres a cascata já resolve, mas a chamada não faz mal e cobre o modo memória.

Assim, `ChatController`, `MessageInput`, `ChatService` e os caminhos de criação de thread e run do `/v1` continuam passando `MessageImage` com `data` exatamente como hoje. A troca por referência acontece num ponto só, e qualquer rota futura que grave imagem ganha o mesmo comportamento. A validação continua antes de qualquer gravação, então uma imagem recusada não chega ao decorador.

Alternativa considerada: gravar a mídia em cada controller. Descartada, porque são pelo menos quatro caminhos de gravação e seria fácil esquecer um.

### D3. `MessageImage` ganha `mediaId`, com `data` só nas mensagens antigas

O registro passa a ser `MessageImage(mimeType, data, mediaId)`, com exatamente um dos dois preenchido:
- **Mensagens novas:** guardam `mediaId` e `data` nulo.
- **Mensagens antigas no Postgres:** não têm o campo `mediaId`. O `persistence.Json` já ignora campos ausentes, então elas são lidas com `data` preenchido e `mediaId` nulo.

Métodos:
- `MessageImage.inline(mime, data)` cria uma imagem embutida e é usado pelo `ImageInputs`.
- `MessageImage.stored(mime, mediaId)` cria uma referência.
- `inMediaStore()` diz qual dos dois casos é (não se chama `isStored` para não virar campo no JSON).

Alternativa considerada: um campo novo `media` em `StoredMessage`, separado de `images`. Descartada, porque daria duas listas para a mesma coisa e obrigaria a mexer em todos os pontos de leitura.

### D4. Resolução dos bytes na leitura, por um `MediaResolver`

`media.MediaResolver` vira um bean que recebe o `MediaStore` e oferece:
- `bytes(MessageImage)`: devolve o base64, seja a imagem embutida ou guardada;
- `dataUrl(MessageImage)`;
- `historyUrl(MessageImage)`: `/media/{id}` para imagem guardada e data URL para embutida.

Quem usa:
- **`MessageMapper`:** recebe uma função `MessageImage → base64`. Como é estático, ganha um parâmetro em `toChatMessages`, e o `AgentRunner` passa o resolvedor.
- **`MessageView.of`:** passa a receber o resolvedor para montar o data URL.
- **`ThreadController`:** usa `historyUrl`.

Se a mídia de uma referência sumiu, o que não deveria acontecer porque ela só sai junto com a thread, cada ponto age assim:
- o mapper omite a imagem e registra um log em nível warn;
- o `/v1` omite a parte;
- o histórico mantém o caminho, que vai dar 404.

### D5. `GET /media/{id}`

O `MediaController` devolve `ResponseEntity<byte[]>` com:
- `Content-Type` igual ao tipo MIME gravado;
- `Content-Length`;
- `Cache-Control: private, max-age=31536000, immutable`;
- `X-Content-Type-Options: nosniff`;
- `Content-Disposition: inline`.

Um id desconhecido lança `NotFoundException`, e o `ApiErrorAdvice` já responde 404 `not_found`. A autenticação vem do filtro de chave que já cobre todas as rotas menos `/health`. Não há `POST` nem `PUT`: o Spring responde 405, o que atende a "não é 2xx" do spec.

O cache é `private` porque a rota exige chave, então um cache compartilhado não deve guardar a resposta.

### D6. O histórico devolve o caminho relativo, e o front acrescenta `/api`

O histórico devolve `"/media/med_..."`, um caminho relativo à raiz do backend, sem host. Isso funciona atrás de qualquer proxy. No front, uma função `mediaSrc(url)` em `services/mappers.ts` acrescenta `BASE_URL` quando o valor começa com `/media/` e devolve data URLs sem mudança. `App.tsx` aplica essa função ao mapear o histórico. O `MessageItem` não muda, porque já usa o valor como `src`.

As mensagens recém-enviadas continuam mostrando o data URL local até a thread ser recarregada, como hoje.

### D7. Ids com o gerador existente

O id é `Ids.newId("med_")`, com o mesmo formato dos outros ids do projeto, aleatório e difícil de adivinhar. A rota exige chave de qualquer forma.

## Risks / Trade-offs

- **[Cada rodada do motor relê as imagens do Postgres]:** o `AgentRunner` remonta o histórico a cada rodada de tool. → É uma leitura por id com chave primária. Se aparecer no perfil, dá para pôr um cache por execução no resolvedor. Fica fora do escopo agora.
- **[Mídia gravada e mensagem falha ao gravar]:** a mídia fica órfã. → Ela continua ligada à thread e sai junto quando a thread for removida. O caso é raro, porque a validação acontece antes.
- **[Thread removida entre a checagem e o `save`]:** no Postgres, a FK recusa e a requisição responde 500. → A janela é pequena e o resultado não corrompe nada.
- **[Memória]:** no modo `memory`, a mídia ocupa RAM até o restart, como as conversas. → É o mesmo comportamento documentado do modo `memory`.
- **[BREAKING no histórico]:** quem lia data URL de `images` no histórico passa a receber caminhos. → Só o front deste projeto usa esse campo. As mensagens antigas continuam vindo como data URL.

## Migration Plan

1. Deploy: o Flyway cria a tabela `media` (`V3__media.sql`) na subida com `postgres`. O modo `memory` não precisa de nada.
2. Mensagens antigas continuam com a imagem embutida e são lidas pelo caminho de `data` (D3).
3. Rollback: voltar a versão anterior deixa sem imagem as mensagens gravadas depois do deploy. A versão anterior não entende `mediaId`, então lê `data` nulo; o `toUserMessage` antigo faria `ImageContent.from(null, ...)`. A tabela `media` pode ficar, porque não atrapalha. Como a `image-input` ainda não foi publicada, o risco é baixo. Se for preciso, um rollback seguro pede um script que copie os bytes de volta para `data`. Não está previsto.

## Open Questions

Nenhuma.
