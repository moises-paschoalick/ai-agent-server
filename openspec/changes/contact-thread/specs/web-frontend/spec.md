# Spec Delta

## ADDED Requirements

### Requirement: Contato do Telegram no menu de threads
A thread em uso por um contato do Telegram SHALL mostrar a marca do Telegram e o nome dele, no menu de threads e no botão do cabeçalho do chat.

#### Scenario: Thread de um contato do Telegram
- **WHEN** o assistant tem uma thread do playground e outra em uso por um contato
- **THEN** só a do contato mostra a marca do Telegram e o nome dele, e abri-la mostra o mesmo no cabeçalho

### Requirement: Thread de cada contato na tela Channels
A configuração de **2. Run** de um canal existente SHALL listar os contatos, cada um com a sua thread e as opções de escolher outra, com busca por título e id, de começar uma nova e de abrir a atual no chat. As threads em uso por outro contato aparecem desabilitadas, com o nome dele. As escolhas valem ao salvar. A tela avisa que o contato pode receber qualquer informação da thread escolhida.

#### Scenario: Escolher uma thread
- **WHEN** o usuário escolhe uma thread do playground para um contato e salva
- **THEN** a lista mostra essa thread para o contato, e a próxima mensagem dele aparece nela

#### Scenario: Começar uma nova
- **WHEN** o usuário escolhe começar uma thread nova e salva
- **THEN** o contato aparece sem thread até a próxima mensagem dele

#### Scenario: Nenhum contato
- **WHEN** ninguém escreveu para o canal
- **THEN** a tela explica que o contato aparece depois da primeira mensagem

#### Scenario: Assistant trocado no mesmo formulário
- **WHEN** o usuário troca o assistant sem ter salvado
- **THEN** a escolha de threads fica desabilitada, com o aviso de que cada contato vai começar uma conversa nova

#### Scenario: Escolha recusada
- **WHEN** o backend recusa a thread ao salvar
- **THEN** o formulário continua aberto com o motivo e o nome do contato

### Requirement: Thread reaberta ao recarregar
O front SHALL lembrar no navegador a thread aberta e reabri-la ao recarregar a página. "Nova thread" apaga essa lembrança.

#### Scenario: Recarregar a página
- **WHEN** o usuário recarrega a página com uma thread aberta e envia um PDF
- **THEN** a conversa volta à tela, e o PDF entra nessa mesma thread

#### Scenario: Conversa nova
- **WHEN** o usuário aciona nova thread e recarrega a página
- **THEN** o chat fica em uma conversa nova vazia

#### Scenario: Thread apagada
- **WHEN** a thread lembrada não existe mais
- **THEN** o chat abre em uma conversa nova, sem mensagem de erro

#### Scenario: Envio antes de a conversa carregar
- **WHEN** a página foi recarregada e a thread lembrada ainda está carregando
- **THEN** o envio fica desabilitado até ela abrir
