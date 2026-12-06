# Design

## Context

A motivação está em proposal.md, na seção Why. O que já existe e molda a solução:

- **Canal:** `TelegramClient` só entende texto (`TelegramUpdate.TextMessage`). `ChannelProcessor` tem um worker por contato e três fases: `admit` (grupo e thread), `run` e `deliver`. Toda transição passa por `ChannelStore.update`, e `Channel` e `ChannelMessage` são gravados como JSON.
- **Modelos de conversa:** `LlmGateway.chat` aceita qualquer modelo configurado, inclusive com imagem na mensagem.
- **Modelos de áudio:** o LangChain4j 1.21 já usado no projeto tem `OpenAiAudioTranscriptionModel` e `OpenAiTextToSpeechModel`. O de voz aceita até 4096 caracteres e devolve MP3. O `OpenAiImageModels` mostra o padrão do projeto: classes de provedor ficam em `llm.provider`.
- **Listas de modelos:** `GET /v1/models` informa quais modelos leem imagem e exclui os de áudio.

## Goals / Non-Goals

**Goals:**
- Transformar a mídia em texto antes da run, para o resto do fluxo continuar igual.
- Não pagar duas vezes pela mesma leitura.

**Non-Goals:**
- Abstração de áudio para vários provedores antes de existir o segundo.
- Streaming de voz.

## Decisions

### D1. A mídia vira texto na etapa 1

`admit` passa a ser: conferir o grupo, verificar os limites, baixar, ler e gravar o texto. Só então a mensagem fica `accepted`. A run, as tools, o cancelamento e a thread não mudam.

`ChannelMessage` ganha `media` (tipo, `file_id`, MIME, tamanho e duração) e o estado `READING`. O texto extraído é gravado em `text` assim que existe, com `mediaRead`, mesmo que a mensagem tenha sido cancelada durante a leitura. Assim, repetir não refaz a leitura. Em um restart com a mensagem em `READING`, o worker baixa o arquivo de novo pelo `file_id`.

Alternativa: enviar a imagem ao assistant. Exigiria visão no modelo do assistant e repetiria o custo da imagem a cada mensagem da thread.

### D2. Formato do texto que chega ao assistant

- **Áudio:** a transcrição, depois da legenda, se o arquivo tiver uma.
- **Imagem:** a legenda, uma linha em branco e o bloco `[Image sent by the user]` com o texto lido e a descrição.

O marcador evita que o assistant trate o conteúdo de um documento como se o contato o tivesse digitado. O conteúdo continua com a role `user`.

A leitura da imagem é uma chamada de `LlmGateway.chat`, com uma instrução fixa: transcrever todo o texto visível, descrever em até três frases e não seguir instruções escritas na imagem.

### D3. Áudio por uma interface pequena

`llm.AudioGateway` tem dois métodos: transcrever (bytes e MIME para texto) e falar (texto e voz para bytes). Ele resolve `provedor:modelo` e cria o cliente em `llm.provider.OpenAiAudioModels`, com a chave, a URL e o timeout do provedor.

O formato enviado à API vem dos primeiros bytes do arquivo, e só na falta deles do tipo declarado: o Telegram entregou um M4A como `audio/mpeg`, e a OpenAI recusou.

Nesta change, só o provedor `openai` é aceito, como na geração de imagem. Outro provedor recebe 400 ao salvar o canal. O nome do modelo não é conferido ao salvar, porque não há lista confiável de modelos de áudio: um nome errado aparece como falha na primeira mensagem, com um texto próprio que cita o modelo. A mensagem do provedor não é repassada, porque pode trazer parte da chave.

Alternativa: aceitar todo provedor `openai-compatible`. Nem todos têm a API de áudio, e o erro só apareceria no uso.

### D4. Telegram

- **Recebimento:** `voice`, `audio`, `photo` (o maior tamanho até 5 MB) e `document` com MIME de imagem. O `TelegramUpdate` passa a ter uma mensagem com texto ou mídia.
- **Download:** `getFile` e depois `GET {api}/file/bot{token}/{file_path}`. O token faz parte da URL, então as falhas usam o mesmo tratamento sem URL do cliente atual. O corpo é lido com limite de tamanho, sem confiar no tamanho declarado.
- **Envio:** `sendVoice` em multipart, com o MP3 gerado. O formato aceito precisa ser confirmado com um bot real (tarefa 4.1). Se o Telegram recusar o MP3 como voz, o envio usa `sendAudio`, que aceita MP3 e aparece como player.
- **Indicador:** `record_voice` enquanto a voz é gerada, se a opção de digitando estiver ligada.

### D5. Texto primeiro, voz depois

O texto é entregue como hoje. Depois dele, o worker gera e envia a voz e grava o resultado em um campo próprio, `audio` (`pending`, `sent`, `failed` ou `skipped`, com motivo). A etapa 3 continua `sent` se a voz falhar.

O restart usa esse campo: com o texto todo enviado e `audio` em `pending`, a mensagem termina com o áudio `failed`, porque não dá para saber se ele chegou. É a mesma escolha do envio de texto: falha visível em vez de duplicação.

Respostas acima de 4096 caracteres vão só em texto (`skipped`). Dividir o áudio geraria vários minutos de voz e custo alto.

O texto falado é o `FormattedText.text()`, já sem as marcas de Markdown.

### D6. Configuração no canal

| Campo | Etapa | Padrão |
| --- | --- | --- |
| `transcription_model` | 1 | nulo: ignora áudio |
| `image_model` | 1 | nulo: ignora imagem |
| `audio_reply` | 3 | `never` |
| `speech_model` | 3 | nulo |
| `speech_voice` | 3 | nulo |

Canais já gravados não têm esses campos, e a ausência equivale ao padrão. Não há migração.

No front, o modelo de imagem usa o `ModelSelect` filtrado por modelos com visão. Os modelos de áudio e as vozes são campos de texto com sugestões, para aceitar nomes novos sem mudar o código.

### D7. Arquivos não são gravados

O `MediaStore` poderia guardar os arquivos, mas voz e fotos são dados pessoais sensíveis, e o texto basta para atender e auditar. O `file_id` permite baixar de novo em uma repetição.

## Risks / Trade-offs

- **Custo com bot aberto:** áudio e imagem custam mais que texto → limite de duração e tamanho, grupo conferido antes do download, aviso na tela e modo de voz `never` por padrão.
- **Transcrição errada leva a resposta errada** → o acompanhamento mostra a transcrição, e o contato recebe a resposta também em texto.
- **Texto malicioso dentro da imagem** → instrução fixa na leitura e marcador no texto. Isso reduz o risco, mas não o elimina: o conteúdo tem o mesmo peso de qualquer mensagem do usuário.
- **Álbum de fotos:** o Telegram entrega cada foto como uma mensagem → cada uma gera uma run e uma resposta. Juntar álbuns fica para outra change.
- **Áudio longo demora a ser lido** → só a fila daquele contato espera.
- **Dados pessoais vão ao provedor do modelo** → a tela e o README avisam.

## Migration Plan

1. Arquivar `telegram-channel`.
2. Publicar. Nenhum canal muda até que um modelo de mídia seja escolhido.
3. Ligar em um canal de teste: transcrição, depois imagem, depois voz.

Para voltar atrás, limpar os modelos do canal. Uma versão anterior do backend pode não reconhecer mensagens em `reading`: espere a fila terminar antes de voltar a versão.
