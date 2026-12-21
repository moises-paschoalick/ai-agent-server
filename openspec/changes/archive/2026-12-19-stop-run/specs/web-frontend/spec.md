# Spec Delta

## MODIFIED Requirements

### Requirement: Ações sobre a mensagem
Cada linha SHALL oferecer só as ações válidas para o seu estado: **Stop**, quando está em fila ou com run ativa, e tentar de novo, quando a run ou o envio falhou. Com a run em `requires_action`, a linha mostra o nome e os argumentos de cada tool e um campo para o resultado.

#### Scenario: Cancelar
- **WHEN** o usuário aciona **Stop** numa mensagem com run ativa
- **THEN** o botão fica desativado enquanto a run para, a linha passa a `cancelled` e o **Stop** some

#### Scenario: Tentar de novo
- **WHEN** o usuário tenta de novo uma mensagem cuja run falhou
- **THEN** a linha mostra a nova run em andamento

#### Scenario: Resultado de tool
- **WHEN** a run espera duas tools e o usuário informa os dois resultados
- **THEN** o front envia os dois juntos e a run continua

## ADDED Requirements

### Requirement: Parar a resposta no chat
Enquanto a resposta é gerada, o chat SHALL mostrar **Stop** no lugar do botão de enviar, com o streaming ligado ou desligado; Esc no chat faz o mesmo. Depois de parar, o texto recebido continua na tela e a caixa de mensagem volta a aceitar texto.

#### Scenario: Parar com streaming
- **WHEN** o usuário aciona **Stop** enquanto o texto chega
- **THEN** o texto para, continua na tela marcado como interrompido, e o usuário consegue enviar outra mensagem

#### Scenario: Parar sem streaming
- **WHEN** **Stream responses** está desligado e o usuário aciona **Stop** durante a espera
- **THEN** a espera termina e aparece o texto já gerado, ou o aviso de que a resposta foi parada quando não havia texto

#### Scenario: Esc em outra janela
- **WHEN** uma janela está aberta sobre o chat e o usuário aperta Esc durante a geração
- **THEN** só a janela fecha, e a resposta continua

### Requirement: Marca de resposta incompleta
O chat SHALL marcar a resposta interrompida com **Stopped** e a cortada pelo limite com um aviso de que atingiu o limite de tokens, também ao reabrir a conversa.

#### Scenario: Recarregar a página
- **WHEN** o usuário para uma resposta e recarrega a página
- **THEN** o texto recebido aparece com a marca **Stopped**

#### Scenario: Resposta cortada
- **WHEN** a resposta atinge o limite de tokens
- **THEN** a mensagem mostra o texto e o aviso do limite

### Requirement: Parar uma run do playground em Channels
No item **Playground** da tela Channels, cada envio com run em andamento ou esperando uma tool SHALL oferecer **Stop** sem precisar abrir o log.

#### Scenario: Parar pela lista
- **WHEN** o usuário aciona **Stop** num envio em andamento
- **THEN** o log não abre nem fecha, o botão fica desativado e o envio passa a `cancelled`

### Requirement: Opção do texto de falha no canal
A etapa **3. Output** SHALL ter uma opção para enviar ou não o texto de falha ao contato, ao lado do campo do texto. Com ela desligada, o texto continua guardado e a etapa do fluxo mostra que nada é enviado.

#### Scenario: Desligar o aviso
- **WHEN** o usuário desliga a opção e salva
- **THEN** o campo do texto fica desativado, com o conteúdo mantido, e o nó mostra que o contato não recebe aviso
