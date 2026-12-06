# Proposal

## Why

O chat do playground só aceita imagem: não dá para testar um assistant com um áudio ou um PDF. No Telegram, o PDF é ignorado, e quem opera o canal não consegue ouvir o áudio nem ver a foto original para conferir o que o modelo leu.

## What Changes

- **Áudio no chat:** anexar um arquivo de áudio ou gravar pelo microfone. O áudio é transcrito, e o assistant recebe o texto.
- **PDF no chat:** anexar um PDF. O assistant recebe o texto do documento. As páginas escaneadas são lidas por um modelo de imagem.
- **Modelos no painel:** o modelo de transcrição e o de leitura de páginas são escolhidos no painel da esquerda.
- **PDF no Telegram:** opção do canal, desligada por padrão.
- **Guardar os arquivos recebidos no Telegram:** opção do canal, desligada por padrão. Com ela ligada, a tela Channels toca o áudio e abre a foto ou o PDF.
- **Histórico:** cada mensagem do chat mostra os arquivos enviados, com o texto extraído de cada um.

Imagens no chat continuam indo direto para o assistant, como hoje.

**Fora do escopo:** resposta em voz no playground; Word, planilhas, vídeo e outros formatos; enviar arquivos pelo `/v1`; busca em documentos grandes (RAG); guardar os arquivos fora do banco, como em S3; guardar a voz gerada para o Telegram.

## Capabilities

### New Capabilities
- `chat-files`: envio de áudio e PDF em uma mensagem do chat, leitura e uso do texto pelo assistant.
- `pdf-reading`: extração do texto de um PDF, inclusive de páginas escaneadas, com os seus limites. Vale para o chat e para os canais.

### Modified Capabilities
- `channel-media`: PDF no canal e opção de guardar os arquivos recebidos.
- `telegram-channel`: o PDF passa a ser recebido quando o canal permite.
- `media-store`: novo tipo `document`.
- `sync-api`: arquivos no histórico da conversa.
- `v1-threads-messages`: texto das mensagens que têm arquivos.
- `web-frontend`: anexar áudio e PDF, gravar, escolher os modelos e abrir os arquivos guardados.
- `audit-log`: leitura de arquivos feita pelo chat.

## Impact

- **Dependência de changes:** `telegram-channel` e `channel-media` precisam ser arquivadas antes desta.
- **Backend:** `POST /chat`, gravação e conversão de mensagens, leitura de mídia (hoje só dos canais, passa a ser compartilhada), `media`, `channels`.
- **API:** campos novos e opcionais em `POST /chat`, no histórico, em `/channels` e em `/channels/{id}/messages`.
- **Banco:** mais uso de espaço, porque os arquivos do chat ficam guardados. Sem migração.
- **Dependência nova:** Apache PDFBox.
- **Privacidade e custo:** áudio e páginas escaneadas vão ao provedor do modelo escolhido, e cada leitura é paga.
