## ADDED Requirements

### Requirement: Log da run na lista de mensagens
Clicar numa mensagem da lista do canal que tem run SHALL expandir a linha com o log da run: o resumo (modelo, duração e tokens) e, em ordem, cada chamada ao modelo com as tools que pediu (nome, tipo, duração e estado). Clicar de novo recolhe o log.

#### Scenario: Ver as tools de uma mensagem
- **WHEN** o usuário clica numa mensagem cuja run chamou `buscar_pedido` e respondeu
- **THEN** a linha expande com a chamada ao modelo, a tool `buscar_pedido` com tipo, duração e estado, e a resposta

### Requirement: Detalhes de uma tool no log
Abrir uma tool no log SHALL mostrar os argumentos e o resultado. Uma tool que é um fluxo SHALL mostrar também os nós por onde passou (tipo, porta, duração, erro), e abrir um nó mostra a entrada e a saída.

#### Scenario: Passos de um fluxo
- **WHEN** o usuário abre a tool `buscar_pedido`, que é um fluxo
- **THEN** aparecem os argumentos, o resultado e os nós por onde o fluxo passou, e abrir o nó Postgres mostra o que ele recebeu e devolveu

#### Scenario: Run em andamento
- **WHEN** o log está aberto e a run passa de `in_progress` para `completed`
- **THEN** o log se atualiza com os passos novos, sem o usuário clicar de novo

#### Scenario: Mensagem sem run
- **WHEN** o usuário clica numa mensagem recusada no passo 1, que não criou run
- **THEN** a linha expande só com os detalhes de hoje, sem log
