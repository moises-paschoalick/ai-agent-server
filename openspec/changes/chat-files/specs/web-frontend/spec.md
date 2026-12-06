# Spec Delta

## ADDED Requirements

### Requirement: Anexar áudio e PDF
A caixa de mensagem SHALL aceitar áudio e PDF pelo mesmo botão de anexar imagens e por arrastar e soltar. Cada arquivo aparece com nome, tamanho e ação de remover até o envio. O front recusa antes do envio o que passa dos limites, com o motivo, e mantém o texto e os outros anexos.

#### Scenario: Anexar e enviar
- **WHEN** o usuário anexa `nota.pdf`, escreve "qual é o total?" e envia
- **THEN** a conversa mostra a pergunta com o arquivo e, depois, a resposta

#### Scenario: Arquivo não aceito
- **WHEN** o usuário tenta anexar uma planilha
- **THEN** o arquivo não é anexado, e o front diz quais tipos são aceitos

#### Scenario: Falha na leitura
- **WHEN** o servidor não consegue ler o arquivo
- **THEN** o motivo aparece, e o texto e os anexos voltam para a caixa de mensagem

### Requirement: Gravar áudio
A caixa de mensagem SHALL permitir gravar pelo microfone, com o tempo visível e as ações de parar e descartar. A gravação vira um anexo, que pode ser ouvido antes do envio. Sem permissão ou sem microfone, o front diz o motivo.

#### Scenario: Gravar e enviar
- **WHEN** o usuário grava, para, ouve e envia
- **THEN** o áudio é transcrito e o assistant responde

#### Scenario: Permissão negada
- **WHEN** o navegador nega o acesso ao microfone
- **THEN** o front explica que o acesso foi negado, e o resto da tela continua funcionando

### Requirement: Modelos de leitura no painel
O painel da esquerda SHALL permitir escolher o modelo de transcrição e o modelo que lê páginas escaneadas. A escolha vale para todas as conversas daquele navegador. A tela avisa que o arquivo é enviado ao provedor do modelo e que cada leitura tem custo.

#### Scenario: Áudio sem modelo escolhido
- **WHEN** o usuário anexa um áudio sem ter escolhido o modelo de transcrição
- **THEN** o front pede a escolha antes de enviar

### Requirement: Arquivos na conversa
Cada mensagem SHALL mostrar os seus arquivos: um player para o áudio e um link que abre o PDF. O texto extraído fica recolhido, e o usuário pode abri-lo.

#### Scenario: Abrir a thread de novo
- **WHEN** o usuário abre uma thread que tem um áudio
- **THEN** ele consegue ouvir o áudio e ler a transcrição

### Requirement: PDF e arquivos guardados na tela Channels
A etapa **1. Message** SHALL ter as opções de ler PDF e de guardar os arquivos recebidos, com o aviso de que os arquivos dos contatos ficam no banco até o fim da retenção. Na lista de mensagens, um arquivo guardado pode ser ouvido ou aberto.

#### Scenario: Conferir a transcrição
- **WHEN** o usuário seleciona uma mensagem de voz de um canal que guarda os arquivos
- **THEN** a tela mostra o player e a transcrição

#### Scenario: Arquivo não guardado
- **WHEN** a mensagem veio de um canal que não guarda os arquivos
- **THEN** a tela mostra só o texto extraído, como hoje
