# channel-media Specification

## Purpose

Permite que um canal entenda áudio e imagem enviados pelos contatos e responda também por voz, com os modelos escolhidos em cada canal.

## Requirements

### Requirement: Modelos de mídia do canal
O canal SHALL aceitar, como opções, o modelo de transcrição, o modelo de leitura de imagem, o modo de resposta em áudio (`never`, `on_audio` ou `always`), o modelo de voz e a voz. Cada modelo é informado como `provedor:modelo`, e o provedor precisa estar configurado e servir para aquela função. O modo padrão é `never`.

#### Scenario: Configurar transcrição
- **WHEN** o cliente salva no canal um modelo de transcrição de um provedor configurado
- **THEN** o canal passa a devolver esse modelo e a atender mensagens de áudio

#### Scenario: Provedor sem suporte
- **WHEN** o cliente escolhe para transcrição um modelo de um provedor que não transcreve áudio
- **THEN** a resposta é 400, cita o campo e o canal não muda

#### Scenario: Resposta em áudio sem modelo de voz
- **WHEN** o cliente salva o modo `always` sem modelo de voz
- **THEN** a resposta é 400 e cita o campo que falta

#### Scenario: Canal criado antes
- **WHEN** um canal foi criado antes desta opção existir
- **THEN** ele continua atendendo só texto e respondendo só com texto

### Requirement: Transcrição de áudio
Com um modelo de transcrição, o canal SHALL transcrever cada mensagem de voz ou arquivo de áudio e usar a transcrição como a mensagem do contato na thread. Sem esse modelo, o áudio é ignorado.

#### Scenario: Mensagem de voz
- **WHEN** um contato envia uma mensagem de voz perguntando o horário de funcionamento
- **THEN** a transcrição entra na thread como mensagem do usuário, e o contato recebe a resposta do assistant

#### Scenario: Áudio sem fala
- **WHEN** a transcrição volta vazia
- **THEN** a etapa 1 fica `failed` com o motivo, o contato recebe o texto de falha e o assistant não é executado

#### Scenario: Transcrição desligada
- **WHEN** o canal não tem modelo de transcrição e chega um áudio
- **THEN** nada é registrado nem respondido

### Requirement: Leitura de imagem
Com um modelo de leitura de imagem, o canal SHALL extrair de cada foto ou arquivo de imagem (PNG, JPEG ou WebP) o texto visível e uma descrição curta. O assistant recebe esse resultado identificado como conteúdo de imagem, depois da legenda, se houver, e não recebe a imagem. Sem esse modelo, a imagem é ignorada.

#### Scenario: Foto de um documento com legenda
- **WHEN** um contato envia a foto de um recibo com a legenda "está certo?"
- **THEN** o assistant recebe a legenda e o texto do recibo em uma única mensagem

#### Scenario: Assistant sem visão
- **WHEN** o modelo do assistant não aceita imagens e chega uma foto
- **THEN** a foto é lida pelo modelo do canal e a resposta é enviada normalmente

#### Scenario: Leitura desligada
- **WHEN** o canal não tem modelo de leitura de imagem e chega uma foto
- **THEN** nada é registrado nem respondido

### Requirement: Limites da mídia recebida
O canal SHALL recusar áudio mais longo que `AGENT_CHANNELS_MAX_AUDIO` (padrão 10 minutos), áudio maior que 20 MB e imagem maior que 5 MB, sem chamar nenhum modelo. O acesso por grupo é conferido antes de baixar o arquivo.

#### Scenario: Áudio longo demais
- **WHEN** um contato envia um áudio de 25 minutos com o limite padrão
- **THEN** a etapa 1 fica `failed` com o limite no motivo, o contato recebe o texto de falha e nenhum modelo é chamado

#### Scenario: Não participante do grupo
- **WHEN** quem não participa do grupo exigido envia um áudio
- **THEN** a pessoa recebe a recusa, e o arquivo não é baixado nem transcrito

### Requirement: Estado da leitura
Enquanto a mídia é baixada e lida, a etapa 1 SHALL mostrar `reading`. Uma falha nessa fase deixa a etapa 1 `failed` com o motivo, envia o texto de falha e permite tentar de novo. A ordem das mensagens do contato é mantida, e a leitura não é refeita quando o texto já foi extraído.

#### Scenario: Provedor fora do ar
- **WHEN** a transcrição falha e o operador tenta de novo depois que o provedor volta
- **THEN** o áudio é transcrito e a resposta é enviada

#### Scenario: Run falhou depois da leitura
- **WHEN** a transcrição deu certo, a run falhou e o operador tenta de novo
- **THEN** uma nova run usa a mesma transcrição, sem transcrever outra vez

#### Scenario: Texto enviado logo depois do áudio
- **WHEN** um contato envia um áudio e, em seguida, um texto
- **THEN** o texto só é processado depois da resposta ao áudio

#### Scenario: Cancelar durante a leitura
- **WHEN** o operador cancela uma mensagem em `reading`
- **THEN** nenhuma run é criada e o contato recebe o texto de falha

#### Scenario: Restart durante a leitura
- **WHEN** o servidor reinicia com `postgres` e uma mensagem em `reading`
- **THEN** a leitura é refeita e a mensagem é respondida

### Requirement: Resposta em áudio
Conforme o modo do canal, o sistema SHALL enviar, depois do texto da resposta, a mesma resposta como mensagem de voz, sem ler marcas de formatação. Em `on_audio`, isso vale só para mensagens recebidas em áudio. Avisos de falha e de recusa vão só em texto.

#### Scenario: Responder áudio com áudio
- **WHEN** o modo é `on_audio` e o contato envia uma mensagem de voz
- **THEN** ele recebe a resposta em texto e em voz

#### Scenario: Texto no modo on_audio
- **WHEN** o modo é `on_audio` e o contato envia um texto
- **THEN** ele recebe só o texto

#### Scenario: Resposta longa
- **WHEN** a resposta tem mais de 4096 caracteres
- **THEN** ela vai só em texto, e o acompanhamento informa por que não houve áudio

### Requirement: Falha do áudio de saída
Uma falha ao gerar ou enviar a voz SHALL manter a etapa 3 como `sent`, porque a resposta em texto já chegou, e aparecer no acompanhamento com o motivo. O áudio não é repetido sozinho.

#### Scenario: Geração de voz falhou
- **WHEN** o texto foi enviado e o modelo de voz falha
- **THEN** a etapa 3 fica `sent`, com a indicação de que o áudio falhou, e o contato não recebe aviso de falha

#### Scenario: Restart antes do áudio
- **WHEN** o servidor reinicia depois de enviar o texto e antes de enviar a voz
- **THEN** o texto não é enviado de novo e o áudio aparece como não enviado

### Requirement: Arquivos não são guardados
Por padrão, o sistema SHALL guardar só o texto extraído da mídia recebida e o texto da resposta. Os arquivos recebidos só são gravados quando a opção de guardar do canal está ligada e a leitura deu certo. Os áudios gerados não são gravados, e o conteúdo dos arquivos não aparece nos logs.

#### Scenario: Depois da resposta
- **WHEN** um áudio foi transcrito e respondido em um canal com a opção desligada
- **THEN** a thread e o acompanhamento têm a transcrição, e o servidor não tem o arquivo de áudio

#### Scenario: Opção ligada
- **WHEN** um áudio foi transcrito em um canal com a opção ligada
- **THEN** o servidor tem a transcrição e o arquivo original

#### Scenario: Leitura que falhou
- **WHEN** a opção está ligada e a leitura do arquivo falha
- **THEN** o arquivo não é guardado

### Requirement: PDF no canal
O canal SHALL ter uma opção para ler PDF, desligada por padrão. Com ela, o assistant recebe o texto do PDF, identificado pelo nome do arquivo, depois da legenda, se houver. As páginas escaneadas usam o modelo de leitura de imagem do canal. O PDF tem até 10 MB. Estados, repetição e cancelamento seguem as regras de áudio e imagem.

#### Scenario: PDF com legenda
- **WHEN** um contato envia um PDF com a legenda "qual é o vencimento?" a um canal que lê PDF
- **THEN** o assistant recebe a legenda e o texto do PDF em uma única mensagem

#### Scenario: Opção desligada
- **WHEN** um contato envia um PDF a um canal que não lê PDF
- **THEN** nada é registrado nem respondido

#### Scenario: PDF protegido
- **WHEN** um contato envia um PDF protegido por senha
- **THEN** a etapa 1 fica `failed` com o motivo, e o contato recebe o texto de falha

### Requirement: Acesso aos arquivos guardados do canal
Com a opção de guardar ligada, cada item de `GET /channels/{id}/messages` SHALL trazer o endereço do arquivo original, se ele existir. Quando a mensagem do canal é apagada, pela retenção ou junto com o canal ou a thread, o arquivo também é apagado.

#### Scenario: Ouvir o áudio
- **WHEN** um canal que guarda os arquivos recebeu uma mensagem de voz
- **THEN** o item traz um endereço que devolve o áudio original

#### Scenario: Retenção
- **WHEN** uma mensagem com foto guardada passa do prazo de retenção
- **THEN** a mensagem e a foto são apagadas, e a thread continua com o texto

#### Scenario: Canal apagado
- **WHEN** o cliente apaga um canal que guardou arquivos
- **THEN** os arquivos recebidos por ele são apagados, e as threads continuam

#### Scenario: Opção desligada depois
- **WHEN** a opção é desligada
- **THEN** os próximos arquivos não são guardados, e os já guardados seguem a retenção
