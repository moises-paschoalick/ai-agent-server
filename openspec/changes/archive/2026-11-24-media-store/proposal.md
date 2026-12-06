# Proposal

## Why

As imagens da change `image-input` ficam em base64 dentro do corpo de cada mensagem (`messages.body` no Postgres, ou na memória). Isso já pesa: o histórico do `/chat` devolve os dados completos a cada abertura de thread, e cada mensagem com imagem pode passar de 20 MB de JSON. As próximas changes planejadas (`internal-tools` com `generate_image`, `text-to-speech` e `audio-input`) vão produzir mais mídia, como imagens geradas e áudio, e precisam que uma ferramenta cite um arquivo por id em vez de carregar os bytes no texto. Um armazenamento de mídia próprio resolve as duas coisas antes que mais mídia entre no sistema.

## What Changes

- **Armazenamento de mídia:** cada arquivo de mídia é gravado uma vez, com id `med_...`, tipo (`image` ou `audio`), tipo MIME, tamanho e a thread a que pertence. Ele segue `AGENT_STORE`: fica em memória no modo `memory` e numa tabela nova do PostgreSQL no modo `postgres`.
- **`GET /media/{id}`:** devolve os bytes com o `Content-Type` do arquivo e cache longo, porque o conteúdo de um id nunca muda. A rota exige a mesma chave de API das outras. Não há rota de upload: a mídia entra pelas mensagens e, nas próximas changes, pelas ferramentas.
- **Imagens enviadas pelo usuário vão para o armazenamento:** `POST /chat` e as mensagens do `/v1` continuam aceitando data URL, com as mesmas regras de validação. A mensagem gravada passa a guardar só a referência (`id`, tipo MIME) em vez dos dados.
- **Leitura:**
  - **`GET /threads/{id}/history`:** `images` passa a trazer o caminho `/media/{id}` de cada imagem, em vez do data URL. **BREAKING** para quem lia data URLs desse campo. O campo foi criado pela `image-input` e, até agora, só o front deste projeto o usa.
  - **Objeto `thread.message` do `/v1`:** continua devolvendo a parte `image_url` com data URL, agora montada a partir do armazenamento. Clientes compatíveis com OpenAI não percebem mudança.
- **Motor:** carrega os bytes do armazenamento ao montar a mensagem para o modelo. O comportamento é o mesmo de hoje: a imagem é reenviada em todos os turnos seguintes.
- **Mensagens antigas:** as que já guardam a imagem embutida continuam sendo lidas, enviadas ao modelo e exibidas como antes. Não há migração de dados.
- **Ciclo de vida:** apagar uma thread apaga a mídia dela.
- **Front:** as miniaturas e a ampliação carregam a imagem pelo caminho `/media/{id}` através do proxy `/api`, que já acrescenta a chave.

Fora desta change:
- upload direto de mídia e `/v1/files`;
- áudio de qualquer origem (o tipo `audio` só fica previsto no modelo de dados);
- ferramentas que produzem mídia;
- armazenamento externo (S3 e similares);
- cota ou limpeza por idade.

## Capabilities

### New Capabilities

- `media-store`: armazenamento de arquivos de mídia por id, ligado a uma thread. Cobre a rota `GET /media/{id}`, os tipos aceitos (`image` e `audio`), o vínculo com a thread e a remoção junto com ela.

### Modified Capabilities

- `sync-api`: o histórico (`GET /threads/{id}/history`) devolve em `images` o caminho `/media/{id}` em vez do data URL.
- `persistence`: a mídia entra na lista do que fica em memória no modo `memory` e do que sobrevive ao restart no modo `postgres`.

O `/v1` (`v1-threads-messages`), o motor (`agent-engine`) e o front (`web-frontend`) mudam só por dentro. Seus contratos e comportamentos continuam os mesmos, então não têm delta.

## Impact

- **Backend:**
  - **Novo:** pacote de mídia com a interface do armazenamento, as implementações em memória e no Postgres, e o controller de `GET /media/{id}`.
  - **`MessageImage` e `StoredMessage`:** passam a ter uma referência por id além dos dados embutidos.
  - **Gravação:** um decorador do `ConversationStore` (como o `AuditingConversationStore`) tira as imagens embutidas para o armazenamento ao gravar e apaga a mídia junto com a thread.
  - **Leitura dos bytes:** `MessageMapper` (envio ao modelo), `api.v1.dto.MessageView` (data URL) e `ThreadController` (caminho no histórico).
  - **Configuração:** `StoreConfiguration` nos dois modos.
- **Banco:** migração `V3__media.sql` com a tabela `media`, referência para `threads (id)` e `ON DELETE CASCADE`.
- **Front:** `MessageItem.tsx` e o mapeamento do histórico em `App.tsx`, que precisa acrescentar o prefixo `/api` ao caminho.
- **Docs:** `docs/collection/`: `GET /media/{id}` e o novo formato de `images` no histórico.
- **Ordem:** os deltas desta change partem dos requisitos acrescentados pela `image-input`, então a `image-input` precisa ser arquivada antes.
