## ADDED Requirements

### Requirement: Playground na tela de Channels
A lista da tela **Channels** SHALL ter, no topo e separado dos canais, um item fixo **Playground** em violeta, que mostra os envios do playground, mais recentes primeiro, com filtro por assistant (todos, cada um, sem assistant) e **Load more**. Cada envio é uma linha com uma caixa violeta com o input (e quantas imagens e arquivos), o assistant, a hora, o status da run, as tools chamadas com as falhas em vermelho (ou "no tools") e o começo da resposta ou o erro.

#### Scenario: Ver se a tool funcionou
- **WHEN** o usuário manda "busque o pedido A1002" no playground e depois abre **Channels** › **Playground**
- **THEN** a linha mostra a caixa violeta com a mensagem, o status `completed` e `consultar_pedido`; ao clicar, o log mostra os argumentos, o resultado e os nós do fluxo

### Requirement: Log da run do playground
Clicar numa linha do Playground SHALL expandir o log da run, o mesmo das mensagens dos canais. A lista se atualiza enquanto está aberta e a aba do navegador está visível. Uma run em `requires_action` mostra que espera o resultado da tool no playground; a tela não envia o resultado.

#### Scenario: Tool que falhou
- **WHEN** uma tool de fluxo devolve erro numa mensagem do playground
- **THEN** a linha mostra a contagem de falhas em vermelho, e o log mostra a tool com o erro
