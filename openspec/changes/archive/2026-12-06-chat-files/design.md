# Design

## Context

A motivação está em proposal.md, na seção Why. O que já existe e molda a solução:

- **Leitura de mídia:** `ChannelMedia` baixa do Telegram, transcreve, lê imagens, confere limites e audita. Tudo isso, menos o download, serve também ao chat.
- **Chat:** `POST /chat` recebe `images` como data URLs, valida antes de gravar e guarda os originais no `MediaStore` por meio de `MediaConversationStore`. O proxy aceita 30 MB por requisição.
- **Mensagens:** `StoredMessage` é gravada como JSON, e `MessageMapper` a converte para o modelo a cada chamada.
- **`MediaStore`:** toda mídia pertence a uma thread. Só há remoção por thread.
- **Imagem Docker:** `eclipse-temurin:21-jre` (Ubuntu).

## Goals / Non-Goals

**Goals:**
- Uma única leitura de arquivos para o chat e os canais.
- Ler cada arquivo uma vez e usar o texto em toda a conversa.

**Non-Goals:**
- Enviar o PDF inteiro ao modelo do assistant.
- Preservar o layout de tabelas e colunas do PDF.

## Decisions

### D1. O arquivo vira texto antes do assistant

É o mesmo princípio da `channel-media`. Funciona com qualquer modelo, e o texto fica na thread.

Alternativa: `PdfFileContent` do LangChain4j, que manda o PDF ao modelo. Só parte dos provedores aceita, e o PDF inteiro seria reenviado e cobrado a cada mensagem da conversa.

As imagens do chat continuam indo direto ao modelo, porque esse caminho já existe e preserva mais informação.

### D2. `MediaReader` compartilhado

O que hoje está em `ChannelMedia` e não depende do Telegram passa para `media.MediaReader`: transcrever, ler imagem, ler PDF e auditar. Ele recebe bytes, tipo, modelos e o contexto da auditoria. `ChannelMedia` fica com o download, o limite de duração e a voz. O comportamento dos canais não muda, e os testes atuais cobrem isso.

### D3. Arquivos em `StoredMessage`

Novo campo `files`: nome, tipo, MIME, id da mídia e texto extraído. O texto fica fora do `content` para o chat mostrar só o que a pessoa escreveu. `MessageMapper` e o `/v1` montam o texto completo com a mesma função: o `content` e, para cada arquivo, `[File sent by the user: nome]` seguido do texto.

O nome do arquivo vem do cliente: perde quebras de linha e fica com até 100 caracteres.

Mensagens antigas não têm o campo, e a ausência equivale a uma lista vazia. Não há migração. A coluna `kind` de `media` é texto e aceita `document`.

Nos canais, o texto continua no `content`, como em áudio e imagem.

### D4. Ordem em `POST /chat`

1. Validar formato, limites e modelos: 400 sem gravar nada.
2. Conferir a thread, o assistant e se há run ativa, para não pagar por uma leitura que seria recusada.
3. Ler os arquivos, um por vez, fora do lock da thread.
4. Seguir o fluxo atual, que confere tudo outra vez dentro do lock, grava e executa.

Com streaming, nada é escrito antes do primeiro pedaço de texto. Por isso uma falha no passo 3 é um erro JSON comum, como os outros erros desse momento.

### D5. Modelos na requisição

`transcription_model` e `image_model` vão em cada `POST /chat`, e o front os guarda no navegador. Assim não há mais uma configuração global no servidor, e outro cliente da API pode usar os seus.

Alternativa: variáveis de ambiente. Trocar de modelo exigiria reiniciar o servidor.

### D6. PDF com Apache PDFBox

PDFBox 3 extrai o texto por página e desenha as páginas escaneadas. Uma página é tratada como escaneada em dois casos: tem menos de 10 caracteres visíveis e contém alguma imagem, ou não tem texto mas tem algo desenhado, como letras em curvas. O segundo caso é conferido com um desenho pequeno da página. Páginas em branco são puladas.

- **Desenho:** JPEG com até 2000 px no maior lado, uma página por vez. Cada página é uma chamada ao modelo, com a instrução de leitura que já existe.
- **Proteção:** o cache de trabalho usa arquivo temporário com limite de 200 MB, só 2 PDFs são processados ao mesmo tempo, e há um limite de 30 s fora das chamadas aos modelos. O Java não interrompe o PDFBox no meio de uma página, então um PDF abandonado ocupa uma das 2 vagas até terminar.
- **Descompressão:** o PDFBox descomprime em memória, e um PDF de poucos MB pode virar gigabytes e derrubar o servidor (confirmado em teste). Cada bloco tem um teto de 128 MB. A biblioteca não tem essa opção, então os filtros dela são substituídos por reflexão, e o servidor não sobe se isso deixar de funcionar.
- **Contagem:** o total de páginas escaneadas é contado antes da primeira chamada.
- **Docker:** PDFs sem fontes embutidas dependem das fontes do sistema. A leitura é testada dentro das duas imagens.

Alternativa: o parser de PDF do LangChain4j. Ele usa o mesmo PDFBox, mas devolve só o texto do documento inteiro, sem as páginas.

### D7. Guardar os arquivos do canal

Duas opções novas no canal, com padrão falso: `read_pdf` e `keep_files`.

O tipo de um arquivo guardado vem do conteúdo, e não do que o remetente declarou: ele é servido na mesma origem do playground, e um "áudio" declarado como HTML executaria código ali.

O arquivo é gravado depois da leitura e da criação da thread, porque a mídia precisa de uma thread. O id fica em `ChannelMessage`. Se o servidor parar entre a leitura e a gravação, a mensagem é respondida e o arquivo não é guardado: não vale baixar de novo.

`MediaStore` ganha a remoção por id. A retenção e a remoção do canal apagam os arquivos junto com as mensagens, para o dado pessoal não ficar no banco sem aparecer na tela.

### D8. Front

- **Anexos:** o botão atual passa a aceitar os três tipos. Áudio e PDF vão em `files`, e imagens continuam em `images`.
- **Gravação:** `MediaRecorder`, no formato do navegador (WebM ou MP4). O reconhecimento de formato do `AudioGateway` passa a incluir WebM. O microfone só funciona em HTTPS ou localhost, e o botão explica isso nos outros casos.
- **Player:** o áudio é baixado como blob, para permitir avançar e voltar sem que `GET /media/{id}` precise aceitar `Range`.
- **PDF:** abre em outra aba pelo endereço da mídia.

## Risks / Trade-offs

- **PDF longo encarece a conversa inteira:** o texto volta ao modelo a cada mensagem → corte em 100 mil caracteres, e a tela mostra o tamanho do texto extraído.
- **O banco cresce com os arquivos** → limites por arquivo, `keep_files` desligado por padrão e remoção com a thread ou a retenção.
- **PDF malicioso consome memória ou CPU** → limites de D6.
- **Tabelas e colunas podem sair fora de ordem** → o texto extraído fica visível para conferência.
- **Texto do arquivo tenta dar ordens ao assistant** → marcador com a origem. Isso reduz o risco, mas não o elimina.
- **`keep_files` guarda dados pessoais de contatos** → aviso na tela e no README, e a retenção apaga.

## Migration Plan

1. Arquivar `telegram-channel` e `channel-media`.
2. Publicar. Os canais não mudam até que uma opção seja ligada.

Para voltar atrás, a versão anterior mostra as mensagens com arquivos só com o que o usuário escreveu, e o assistant deixa de receber o texto dos arquivos.
