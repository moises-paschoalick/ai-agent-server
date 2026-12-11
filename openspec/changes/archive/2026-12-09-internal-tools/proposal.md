# Proposal

## Why

Pedir ao assistente "gere uma imagem de..." não produz imagem nenhuma. Os modelos de chat só devolvem texto, e as ferramentas que o servidor executa (system tools) são, por contrato, determinísticas, rápidas, sem acesso à rede e só devolvem texto. Gerar imagem precisa do contrário: uma chamada paga a um provedor, que leva segundos e devolve um arquivo. Com o armazenamento de mídia pronto (change `media-store`), já existe onde guardar esse arquivo e como citá-lo por id. Falta uma segunda categoria de ferramenta que o motor execute e que possa devolver mídia. É a base para as próximas changes, `text-to-speech` e `audio-input`.

## What Changes

- **Ferramentas internas:** uma nova categoria, ao lado das system tools.
  - O servidor executa a ferramenta, que pode chamar um provedor externo, levar segundos e ter custo.
  - O resultado tem duas partes: um texto curto para o modelo, que cita a mídia pelo id `med_...`, e os arquivos de mídia, gravados no armazenamento da thread. Os bytes nunca vão para o modelo como texto.
  - Uma falha da ferramenta (provedor recusou, tempo esgotado, limite atingido) volta ao modelo como texto, como nas system tools, e a conversa segue.
- **`generate_image`:** a primeira ferramenta interna.
  - Parâmetros: `prompt` obrigatório e `size` opcional (`1024x1024`, `1536x1024` ou `1024x1536`).
  - Usa a API de imagens da OpenAI, com o modelo de `AGENT_IMAGE_MODEL` (por exemplo `openai:gpt-image-2`) e a chave e o endereço do provedor `openai` que já existem.
  - Gera 1 imagem por chamada e no máximo `AGENT_IMAGE_MAX_PER_MESSAGE` (padrão 2) por mensagem do usuário. Passando disso, devolve ao modelo um aviso de limite, sem chamar o provedor.
- **Ativação opcional, por causa do custo:**
  - Sem `AGENT_IMAGE_MODEL`, a ferramenta não existe para ninguém.
  - Com a variável preenchida, é oferecida no `/chat` sem assistant. Para assistants (runs do `/v1` e `/chat` com `assistant_id`), só quando o assistant a declara como uma function `generate_image`, mesmo com `AGENT_SYSTEM_TOOLS_MODE=all`.
- **A imagem aparece na resposta:**
  - A resposta em texto do assistente que vem depois da ferramenta leva as imagens geradas.
  - `POST /chat` (com ou sem streaming) passa a ter `images` na resposta `message` quando houver imagem, com os caminhos `/media/{id}`.
  - O histórico mostra as imagens na mensagem do assistente.
  - O `/v1` devolve as imagens como partes `image_url` da mensagem do assistente.
- **Catálogo:** `GET /tools` lista `generate_image` com `kind` `internal` quando ela está ativa. O nome fica reservado: não pode ser usado por uma tool dinâmica e não pode ser editado nem removido.
- **Front:** a imagem gerada aparece na resposta assim que ela chega, com a mesma miniatura e ampliação das imagens enviadas.

Fora desta change:
- outros provedores de imagem (OpenRouter, Gemini);
- editar imagem e variações a partir de uma imagem enviada;
- texto para voz e transcrição (as changes `text-to-speech` e `audio-input` vão usar esta base);
- cota de custo por período;
- marcar no catálogo de modelos quais geram imagem.

## Capabilities

### New Capabilities

- `internal-tools`:
  - O que é uma ferramenta interna: execução no servidor com provedor externo, resultado em texto mais mídia, falha devolvida ao modelo.
  - Quando ela é oferecida: só com a configuração preenchida, no `/chat` sem assistant e para assistants que a declaram.
  - A ferramenta `generate_image`: parâmetros, limites e configuração.

### Modified Capabilities

- `tool-registry`: a listagem do catálogo passa a incluir as ferramentas internas ativas, com `kind` `internal`. O nome de uma ferramenta interna fica reservado, como os das system tools.
- `agent-engine`: o motor executa as ferramentas internas, guarda a mídia que elas devolvem e a anexa à resposta em texto que vem depois.
- `sync-api`: a resposta `message` do `POST /chat` e do `POST /tools/result`, com e sem streaming, traz `images` quando a resposta tem imagem.
- `web-frontend`: as imagens da resposta do assistente aparecem assim que ela chega.

O objeto de mensagem do `/v1` (`v1-threads-messages`) já devolve uma parte `image_url` por imagem de qualquer mensagem, e o histórico do `/chat` já devolve `images` para toda mensagem visível. Os dois passam a mostrar as imagens do assistente sem mudar de requisito.

## Impact

- **Backend:**
  - **Novo pacote de ferramentas internas:** a interface, o executor, `generate_image` e um resultado com mídia.
  - **Configuração:** em `application.properties`, as chaves `agent.image.*`, ligadas a `AGENT_IMAGE_MODEL`, `AGENT_IMAGE_MAX_PER_MESSAGE`, `AGENT_IMAGE_SIZE` e `AGENT_IMAGE_TIMEOUT`.
  - **Arquivos alterados:**
    - `AgentRunner`: executa a ferramenta, grava a mídia e anexa as imagens à resposta.
    - `RunConfig` e `AssistantToolPolicy`: definem quais ferramentas internas a execução pode usar.
    - `ChatService` e `RunWorker`: passam essa seleção adiante.
    - `ToolService` e `ToolKind`: listagem e nome reservado.
    - `StoredMessage`: resposta do assistente com imagens.
    - `ChatReply`: campo `images`.
- **Dependência:** nenhuma nova. O `OpenAiImageModel` está no `langchain4j-open-ai`, que o projeto já usa.
- **Front:** `finishStream` e o tratamento da resposta sem streaming em `App.tsx` passam a levar `images`. `MessageItem.tsx` já mostra imagens em qualquer mensagem.
- **Custo:** cada imagem gerada é uma chamada paga à OpenAI. Alguns modelos de imagem exigem a organização verificada na OpenAI. O `gpt-image-1` não existe mais na conta usada no smoke; o `gpt-image-2` funcionou.
- **Tempo de resposta:** gerar uma imagem leva de 10 a 60 segundos. O proxy já tem `proxy_read_timeout 300s` nas duas imagens, e o padrão de `AGENT_IMAGE_TIMEOUT` (120 s) fica abaixo disso.
- **Docs:** `docs/collection/` (o `images` na resposta do `/chat`, o `kind` `internal`) e `.env.example` (as variáveis `AGENT_IMAGE_*`).
