# Proposal

## Why

No Telegram, muita gente manda áudio e foto em vez de digitar, e hoje o canal ignora os dois em silêncio. Quem atende por voz também espera poder ouvir a resposta.

## What Changes

- **Áudio na entrada:** mensagens de voz e arquivos de áudio são transcritos pelo modelo escolhido no canal, e a transcrição segue como a mensagem do contato.
- **Imagem na entrada:** fotos e arquivos de imagem são lidos pelo modelo escolhido no canal (texto da imagem e uma descrição curta). O assistant recebe esse texto, junto com a legenda, e não precisa ter visão.
- **Áudio na saída:** o canal pode enviar a resposta também como mensagem de voz, com modelo e voz escolhidos. São três modos: nunca (padrão), só quando o contato mandar áudio, ou sempre. O texto é sempre enviado.
- **Tela Channels:** os modelos de entrada ficam em **1. Message**, e os de saída, em **3. Output**. A lista mostra o tipo da mensagem e o texto extraído.
- **Custo:** cada transcrição, leitura de imagem e geração de voz aparece na auditoria, e há um limite de duração para o áudio recebido.

Sem modelos configurados, o canal se comporta como hoje.

**Fora do escopo:** vídeo, figurinhas, PDF e outros documentos; imagem na saída; guardar ou tocar na tela os arquivos recebidos e gerados; áudio no chat do playground e no `/v1`; provedores de áudio que não sejam compatíveis com a API de áudio da OpenAI.

## Capabilities

### New Capabilities
- `channel-media`: leitura de áudio e imagem recebidos por um canal e envio da resposta em áudio, com os modelos configurados por canal.

### Modified Capabilities
- `telegram-channel`: o recebimento deixa de ser só de texto.
- `web-frontend`: configuração dos modelos de mídia e exibição da mídia no acompanhamento.
- `audit-log`: registro das chamadas de mídia.

## Impact

- **Dependência de change:** `telegram-channel` precisa ser arquivada antes desta, porque o delta altera um requisito que ela cria.
- **Backend:** `channels` (cliente do Telegram, processamento, configuração), novo acesso a modelos de áudio em `llm`, auditoria. Sem migração: os campos novos ficam no JSON já gravado.
- **API:** campos novos e opcionais em `/channels` e `/channels/{id}/messages`.
- **Front:** formulários das etapas 1 e 3 e a lista de mensagens.
- **Configuração:** `AGENT_CHANNELS_MAX_AUDIO`.
- **Dependências:** nenhuma nova.
- **Privacidade:** o áudio e a imagem do contato são enviados ao provedor do modelo escolhido.
