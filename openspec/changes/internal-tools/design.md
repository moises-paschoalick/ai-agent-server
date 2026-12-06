# Design

## Context

A motivação está em proposal.md, na seção Why. O estado atual relevante:

- **System tools:**
  - O executor fica em `tools.SystemToolExecutor`, com uma lista fixa de `SystemTool` que recebem `String argumentsJson` e devolvem `String`.
  - O `AgentRunner` executa as system tools dentro do loop de rodadas e grava o resultado com `StoredMessage.toolResult`. Uma exceção vira `"Error: <mensagem>"`.
  - Quais system tools cada execução recebe é decidido por `RunConfig.systemTools` (`SystemToolSelection`). Para assistants, o `AssistantToolPolicy` resolve isso: uma function com o nome de uma system tool é uma declaração, não uma tool do cliente.
- **Mídia:**
  - Fica em `media.MediaStore`, com `save(threadId, kind, mime, bytes)`.
  - `MessageImage.stored(mime, mediaId)` faz a referência dentro da mensagem.
  - `MediaResolver.historyUrl` monta o caminho `/media/{id}` do histórico.
  - O `/v1` já transforma imagens de qualquer mensagem em partes `image_url`.
- **Envio ao modelo:** o `MessageMapper` só manda imagens nas mensagens `USER`. As do assistente vão como texto.
- **Respostas e front:**
  - `dto.ChatReply.MessageReply(type, content, metadata)` é a resposta `message` do `/chat` e o evento `message` do streaming.
  - No front, `finishStream` e a resposta sem streaming em `App.tsx` copiam `content` e `metadata`.
  - `MessageItem` já mostra `images` em qualquer mensagem.
- **Provedores:**
  - `AgentLlmProperties` tem os provedores (`openai` com chave e `base-url`).
  - O `OpenAiImageModel` do `langchain4j-open-ai` 1.21.0 já está no classpath.
  - Os modelos `gpt-image-*` sempre devolvem base64 e ignoram `responseFormat`. O `size` é configurado no builder, não por chamada.
- **Proxy:** o nginx das duas imagens tem `proxy_read_timeout 300s` em `/api/`.

## Goals / Non-Goals

**Goals:**
- Um contrato de ferramenta interna que `text_to_speech` e `transcribe_audio` possam reaproveitar sem mexer no motor.
- O caminho atual das system tools sem mudança. O comportamento e o texto de erro delas continuam os mesmos.
- O custo sob controle: sem configuração, nada muda; com ela, há limite por mensagem e opt-in para assistants.

**Non-Goals:**
- Mostrar progresso durante a geração (o streaming fica parado até a ferramenta terminar).
- Repetir a chamada ao provedor de imagem automaticamente (fica `maxRetries` 0).
- Mandar ao modelo, como imagem, as imagens que ele mesmo gerou.

## Decisions

### D1. `InternalTool` separada de `SystemTool`, com resultado em texto mais mídia

`tools.internal.InternalTool`:
- `definition()` devolve um `ToolDefinition`.
- `execute(InternalToolCall call) → InternalToolResult`.

`InternalToolCall` traz `threadId`, `argumentsJson` e `priorImagesThisMessage`, que diz quantas imagens já foram geradas desde a última mensagem do usuário. Isso permite que a ferramenta aplique o limite sem ler o store.

`InternalToolResult(String text, List<GeneratedMedia> media)`, em que `GeneratedMedia(kind, mimeType, bytes)`.

A ferramenta não grava nada. O motor grava a mídia e completa o texto com os ids (D3). Assim a ferramenta fica testável sem store, e o formato do texto com ids fica num lugar só.

`tools.internal.InternalToolExecutor`:
- É um bean com as ferramentas ativas (só `generate_image`, e só quando configurada).
- Oferece `definitions()`, `isInternal(name)` e `execute(...)`.
- Oferece também `reservedNames()`: os nomes de todas as ferramentas internas conhecidas, ativas ou não, para a regra de nome reservado do catálogo.

Alternativa considerada: ampliar `SystemTool` para devolver um objeto. Descartada, porque mudaria as quatro system tools e o contrato delas ("sem rede, sem efeitos colaterais") deixaria de valer.

### D2. Seleção por execução: `InternalToolSelection` em `RunConfig`

`RunConfig` ganha `internalTools`, um `InternalToolSelection` com os mesmos formatos do `SystemToolSelection`: `all()` ou `only(names)`. O valor padrão no construtor é `none()`, para que nenhum caminho existente passe a receber a ferramenta por acidente.

Quem monta a seleção:
- **`ChatService`, sem assistant:** `all()`.
- **`AssistantToolPolicy.resolve`:** separa as declarações. Uma function cujo nome está em `reservedNames()` vira declaração interna, nunca tool do cliente, mesmo que a ferramenta esteja inativa. O resultado é `only(declaradas)`, qualquer que seja o modo de system tools. `ExecutionTools` ganha esse campo.
- **`RunWorker` e `ChatService` com assistant:** repassam a seleção.

O `AgentRunner` oferece `internal.definitions()` filtradas por `config.internalTools().allows(name)`. Ao receber uma chamada, testa nesta ordem: system, depois interna permitida, depois dinâmica, e por fim desconhecida.

### D3. O motor grava a mídia e completa o texto com os ids

Para cada chamada interna permitida, o `AgentRunner`:

1. Conta `priorImagesThisMessage`: são as imagens nos resultados de tool desde a última mensagem `USER`.
2. Chama `execute`. Um `RuntimeException` vira `InternalToolResult.failure("Error: ...")`, no mesmo formato das system tools.
3. Grava cada `GeneratedMedia` com `media.save(threadId, kind, mime, bytes)`.
4. Grava o resultado da tool com o texto mais a linha `Generated: med_a (image/png)`. O resultado também guarda as imagens como `MessageImage.stored`, porque `StoredMessage.toolResult` ganha uma sobrecarga com `images`.
5. Registra auditoria com o tipo `internal` e a duração.

O `MessageMapper` não muda: em mensagens `TOOL`, ele ignora as imagens, então o modelo vê só o texto.

### D4. Anexar à resposta: imagens dos resultados de tool desde a última mensagem visível

Ao gravar a resposta em texto (`MessageOutcome`), o motor junta as imagens das mensagens `TOOL` que vêm depois da última mensagem visível (do usuário, ou resposta em texto do assistente) e cria `StoredMessage.assistantText(..., images)`.

A regra depende só do histórico, por isso cobre também a retomada depois de uma tool do cliente (`POST /tools/result` chama `run()` de novo) e a run do `/v1` que volta de `requires_action`.

O aviso de limite de rodadas (`IncompleteOutcome`) não leva imagens. As imagens continuam ligadas aos resultados de tool e aparecem na próxima resposta em texto, se houver.

O `MessageMapper` já manda só o texto nas mensagens `ASSISTANT`, o que atende ao cenário "Turno seguinte" sem mudança.

### D5. `generate_image` com `OpenAiImageModel`, uma instância por tamanho

`GenerateImageTool` recebe `ImageSettings`, que vem das chaves `agent.image.*`:

| Chave | Variável | Padrão |
|---|---|---|
| `model` | `AGENT_IMAGE_MODEL` | vazio, ferramenta desligada |
| `size` | `AGENT_IMAGE_SIZE` | `1024x1024` |
| `max-per-message` | `AGENT_IMAGE_MAX_PER_MESSAGE` | `2` |
| `timeout` | `AGENT_IMAGE_TIMEOUT` | `120s` |

- **Modelo:** `AGENT_IMAGE_MODEL` usa o formato `provider:model`. Nesta change só o provedor `openai` é aceito; outro prefixo impede a subida com mensagem. A chave e a `base-url` vêm de `agent.llm.providers.openai`. Sem chave, a subida falha com mensagem que cita `AGENT_IMAGE_MODEL` (D7).
- **Instâncias:** o `OpenAiImageModel` é criado sob demanda, uma instância por tamanho (no máximo 3), guardadas num `ConcurrentHashMap`, porque `size` é do builder. Cada uma usa `maxRetries(0)` e o `timeout` configurado. O builder do 1.21.0 não tem `responseFormat`: os `gpt-image-*` sempre devolvem base64, e o `dall-e-*` pode devolver um link. Nesse caso, a ferramenta baixa a imagem do link `https`, com o mesmo tempo limite e no máximo 20 MB.
- **Validação:** antes de chamar o provedor, a ferramenta checa:
  - `prompt` presente, sem só espaços, e com até 4.000 caracteres;
  - `size` dentro do enum;
  - `priorImagesThisMessage < maxPerMessage`.

  Em qualquer falha, devolve `failure`.
- **Resposta:** se a imagem vem sem `base64Data` e sem um link que dê para baixar, é falha ("the image provider returned no image data"). O tipo MIME é o de `image.mimeType()` ou, sem ele, `image/png` (o padrão de saída dos `gpt-image-*`).
- **Erros do provedor:** uma `RuntimeException` do provedor vira texto genérico por tipo, sem a mensagem bruta, que pode trazer o prompt ou detalhes da conta:
  - `TimeoutException`: "Image generation timed out."
  - `InvalidRequestException`: "The image provider refused the request (for example, content policy)."
  - qualquer outro: "Image generation failed."

  O detalhe vai só para o log, sem a chave.
- **Teste:** o modelo de imagem é obtido por uma `Function<String size, ImageModel>`, que os testes substituem por um falso. Os testes não chamam a OpenAI.

### D6. `images` na resposta do chat

`MessageReply` ganha `List<String> images`, com `@JsonInclude(NON_EMPTY)`: sem imagem, o campo não aparece, como pede o spec. `RunOutcome.MessageOutcome` passa a levar as imagens da mensagem gravada. O `ChatService` converte com `MediaResolver.historyUrl`. O streaming usa o mesmo objeto no evento `message`.

No front:
- **Streaming:** `finishStream` copia `reply.images` aplicando `mediaSrc`.
- **Sem streaming:** a mensagem do assistente também recebe `images`.

O histórico já devolve `images` para respostas do assistente, porque o `ThreadController` lê `m.images()` de toda mensagem visível.

### D7. Checagem na subida

A configuração de imagem é validada na criação do bean, como faz o `AgentLlmProperties`:
- prefixo de provedor diferente de `openai`;
- provedor sem chave;
- `size` fora do enum;
- `max-per-message` menor que 1.

Em qualquer um desses casos, a aplicação não sobe e a mensagem cita a variável `AGENT_IMAGE_*`.

### D8. Catálogo

- O `ToolKind` ganha `INTERNAL` (`"internal"` no JSON).
- O `ToolService.list` acrescenta `internal.definitions()` com esse tipo.
- `create` usa `internal.reservedNames()` na checagem de conflito.
- `update` e `delete` respondem 409 quando o nome é de ferramenta interna, como para system tools.
- A geração de tool pelo modelo (`POST /tools/generate`) já recusa nomes do catálogo e passa a recusar também os reservados.

## Risks / Trade-offs

- **[Custo]:** um modelo em loop poderia gerar muitas imagens. → Limite por mensagem (padrão 2), 1 imagem por chamada, `maxRetries(0)` e opt-in para assistants. O limite de rodadas continua valendo.
- **[Streaming parado]:** durante a geração (10 a 60 s) nenhum evento é enviado. → O `proxy_read_timeout` é de 300 s e o padrão de `AGENT_IMAGE_TIMEOUT` é 120 s. Um evento de progresso fica para uma change futura.
- **[Modelo indisponível na conta]:** um modelo de imagem pode não existir na conta ou exigir a organização verificada. No smoke, o `gpt-image-1` respondeu "does not exist". → O erro vira texto para o modelo (D5), o usuário recebe uma resposta explicando, e basta trocar `AGENT_IMAGE_MODEL` por um modelo que a conta liste, como o `gpt-image-2`.
- **[Thread de requisição ocupada]:** o `/chat` sem streaming segura a thread do servidor durante a geração. → É o mesmo comportamento que já existe nas chamadas ao modelo. As runs do `/v1` rodam no worker, fora da requisição.
- **[Tamanho do banco]:** cada imagem gerada tem de 1 a 3 MB na tabela `media`. → Ela sai junto com a thread. Cota fica fora do escopo.
- **[Prompt em log]:** o prompt de imagem pode ter dados do usuário. → Os logs registram só o tamanho e o tipo do erro, nunca o prompt nem a chave.

## Migration Plan

1. **Deploy sem `AGENT_IMAGE_MODEL`:** nada muda. O catálogo não lista a ferramenta, mas o nome `generate_image` já fica reservado. Se existir uma tool dinâmica com esse nome, ela continua lá (D8 só bloqueia criações novas), e o `AssistantToolPolicy` passa a tratar a function como declaração interna.
2. **Para ativar:** `AGENT_IMAGE_MODEL=openai:gpt-image-2` (ou outro modelo de imagem que a conta liste), com `OPENAI_API_KEY` (ou `LLM_API_KEY`) já preenchida.
3. **Rollback:** voltar a versão deixa as respostas com imagens gravadas com o campo `images`, que a versão anterior já lê. As imagens continuam em `/media/{id}` e no histórico. As mensagens de tool com imagens são lidas sem problema, porque o mapper antigo ignora imagens em `TOOL`.

## Open Questions

Nenhuma.
