# Spec Delta

## ADDED Requirements

### Requirement: API na tela de Channels
A lista da tela **Channels** SHALL ter, logo abaixo do **Playground** e separado dos canais, um item fixo **API**, que mostra as runs que chegaram pela API, mais recentes primeiro, com filtro por assistant e por chave e **Load more**. Cada run é uma linha como a do Playground (input, assistant, hora, status, tools e o começo da resposta ou o erro), com a entrada (`/chat` ou `/v1`) e os últimos caracteres do hash da chave, ou `playground key` quando a run foi criada com a chave do playground.

#### Scenario: Integração que chama o /v1
- **WHEN** um programa cria uma run pelo `/v1` com a mensagem "busque o pedido A1002" e o usuário abre **Channels** › **API**
- **THEN** a linha mostra a mensagem, `/v1`, o final do hash da chave, o status e `consultar_pedido`

#### Scenario: Filtrar por chave
- **WHEN** dois programas, com chaves diferentes, criaram runs e o usuário escolhe a chave de um deles no filtro
- **THEN** a lista mostra só as runs desse programa

### Requirement: Log e Stop da run da API
Clicar numa linha da API SHALL expandir o log da run, o mesmo do Playground e dos canais, e uma run em andamento ou esperando uma tool SHALL oferecer **Stop**. A lista se atualiza enquanto está aberta e a aba do navegador está visível. Uma run em `requires_action` mostra que espera o resultado da tool do programa cliente; a tela não envia o resultado.

#### Scenario: Run esperando o programa
- **WHEN** uma run do `/v1` está em `requires_action` esperando a tool do cliente
- **THEN** a linha mostra que espera o resultado do programa e oferece **Stop**, e o log mostra a tool pedida com os argumentos

### Requirement: Mensagens anteriores na linha da API
Quando uma run da lista **API** responde a mais de uma mensagem do usuário, a linha SHALL mostrar, junto do input, quantas vieram antes dele ("+2 messages"), e a linha aberta SHALL mostrar o texto delas acima do input, mais antiga primeiro.

#### Scenario: Três mensagens e uma run
- **WHEN** um programa adiciona três mensagens a uma thread, cria uma run e o usuário abre **Channels** › **API**
- **THEN** a linha mostra a terceira mensagem e "+2 messages", e aberta mostra também a primeira e a segunda
