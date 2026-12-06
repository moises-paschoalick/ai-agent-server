# Spec Delta

## ADDED Requirements

### Requirement: Tela de canais
O front SHALL ter uma tela **Channels**, aberta por um botão no cabeçalho do chat, com a lista de canais e, para cada um, o nome, o bot, o assistant e o estado da conexão. Voltar ao chat mantém a thread e o assistant que estavam abertos.

#### Scenario: Abrir e voltar
- **WHEN** o usuário abre a tela de canais e volta ao chat
- **THEN** a conversa aberta antes continua na tela

#### Scenario: Nenhum canal
- **WHEN** não há canais cadastrados
- **THEN** a tela explica o que é um canal e oferece a ação de criar

### Requirement: Chat acompanha outros clientes
Com o chat visível, o front SHALL atualizar a lista de threads e a conversa aberta quando outro cliente, como um canal, escrever nelas. A atualização não interrompe uma resposta que está chegando nem remove da tela chamadas de tool e métricas.

#### Scenario: Mensagem do Telegram com a conversa aberta
- **WHEN** a thread de um contato está aberta no chat e ele envia uma mensagem
- **THEN** a mensagem e a resposta aparecem sem recarregar a página

### Requirement: Configuração de canal pelo front
A tela SHALL permitir criar, editar, ativar, desativar e apagar canais. Na edição, o token salvo aparece só com o começo e o fim, e um botão permite trocá-lo com o canal inativo. A lista de assistants é lida de novo ao abrir o formulário. A etapa **1. Message** tem a opção de mostrar o bot digitando. Apagar pede confirmação, citando o nome do canal.

#### Scenario: Criar canal
- **WHEN** o usuário informa nome, token e assistant e salva
- **THEN** o canal aparece na lista, inativo, com o nome de usuário do bot

#### Scenario: Token salvo
- **WHEN** o usuário abre a etapa **1. Message** de um canal existente
- **THEN** vê as pontas do token salvo, e salvar sem trocá-lo mantém o token

#### Scenario: Assistant criado em outra aba
- **WHEN** um assistant é criado fora da tela e o usuário abre a etapa **2. Run**
- **THEN** o assistant aparece na lista

#### Scenario: Erro do backend
- **WHEN** o backend recusa o token
- **THEN** o formulário continua aberto, com o que foi digitado, e mostra a mensagem do backend

#### Scenario: Bot em uso por outra integração
- **WHEN** o usuário ativa um canal cujo bot tem webhook
- **THEN** o front avisa que a outra integração deixará de receber mensagens e só substitui o webhook depois da confirmação

### Requirement: Fluxo visual do canal
A tela do canal SHALL mostrar um fluxo com os nós **1. Message**, **2. Run** e **3. Output**, ligados nessa ordem. A estrutura é fixa: o usuário pode navegar e dar zoom, mas não criar, ligar ou apagar nós. Acionar um nó, com o mouse ou o teclado, abre a configuração da etapa.

#### Scenario: Configurar a etapa da run
- **WHEN** o usuário aciona o nó **2. Run**, escolhe outro assistant e salva
- **THEN** o nó mostra o novo assistant, que responde a próxima mensagem recebida

#### Scenario: Configurar o acesso
- **WHEN** o usuário aciona o nó **1. Message** e informa um grupo exigido
- **THEN** o nó mostra que o acesso é restrito ao grupo

#### Scenario: Uso pelo teclado
- **WHEN** o usuário navega até um nó com Tab e pressiona Enter
- **THEN** a configuração da etapa abre

#### Scenario: Estrutura fixa
- **WHEN** o usuário seleciona um nó e pressiona Delete ou Backspace
- **THEN** o fluxo continua com os três nós e as ligações

### Requirement: Mensagem selecionada no fluxo
Ao escolher uma mensagem na lista, o fluxo SHALL mostrar em cada nó o estado daquela mensagem e destacar o caminho percorrido. Sem mensagem escolhida, os nós mostram só a configuração.

#### Scenario: Run que falhou
- **WHEN** o usuário escolhe uma mensagem cuja run falhou
- **THEN** o nó **1. Message** mostra `accepted`, o **2. Run** mostra `failed` e o **3. Output** mostra `notice_sent`

#### Scenario: Mensagem em andamento
- **WHEN** a run da mensagem escolhida termina com a tela aberta
- **THEN** os nós passam ao novo estado sem recarregar a página

### Requirement: Acompanhamento das três etapas
Abaixo do fluxo, a tela do canal SHALL listar cada mensagem em uma linha com três etapas, **1. Message**, **2. Run** e **3. Output**, cada uma com o seu estado em texto, e não só em cor. A lista se atualiza sozinha enquanto a tela está visível e carrega mensagens mais antigas sob demanda.

#### Scenario: Nova mensagem
- **WHEN** um contato envia uma mensagem com a tela aberta
- **THEN** a linha aparece e as etapas avançam sem recarregar a página

#### Scenario: Detalhe do erro
- **WHEN** uma run falhou
- **THEN** a linha mostra `failed` e o usuário consegue ler o motivo

#### Scenario: Abrir a conversa
- **WHEN** o usuário aciona abrir a thread em uma linha
- **THEN** o chat abre com o histórico dessa thread

### Requirement: Ações sobre a mensagem
Cada linha SHALL oferecer só as ações válidas para o seu estado: cancelar, quando está em fila ou com run ativa, e tentar de novo, quando a run ou o envio falhou. Com a run em `requires_action`, a linha mostra o nome e os argumentos de cada tool e um campo para o resultado.

#### Scenario: Cancelar
- **WHEN** o usuário cancela uma mensagem com run ativa
- **THEN** a linha passa a `cancelled` e a ação de cancelar some

#### Scenario: Tentar de novo
- **WHEN** o usuário tenta de novo uma mensagem cuja run falhou
- **THEN** a linha mostra a nova run em andamento

#### Scenario: Resultado de tool
- **WHEN** a run espera duas tools e o usuário informa os dois resultados
- **THEN** o front envia os dois juntos e a run continua
