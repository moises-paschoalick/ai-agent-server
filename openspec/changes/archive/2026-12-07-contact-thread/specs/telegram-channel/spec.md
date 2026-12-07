# Spec Delta

## MODIFIED Requirements

### Requirement: Thread do contato
O sistema SHALL manter uma thread por contato em cada canal, criada na primeira mensagem aceita quando nenhuma foi escolhida. Trocar o assistant do canal inicia uma thread nova com cada contato na mensagem seguinte, inclusive com os que tinham uma thread escolhida, e as anteriores continuam existindo. As threads de canal são threads comuns, visíveis nas rotas existentes.

#### Scenario: Segunda mensagem
- **WHEN** um contato já atendido envia outra mensagem
- **THEN** o assistant recebe o histórico da conversa anterior

#### Scenario: Assistant trocado
- **WHEN** o assistant do canal é trocado e um contato já atendido envia outra mensagem
- **THEN** o novo assistant responde em uma thread nova, sem o histórico do anterior

#### Scenario: Mesma pessoa em dois canais
- **WHEN** a mesma pessoa escreve para os bots de dois canais
- **THEN** cada canal usa uma thread própria

#### Scenario: Thread apagada
- **WHEN** a thread do contato foi apagada e ele envia outra mensagem
- **THEN** uma thread nova é criada e a mensagem é respondida

## ADDED Requirements

### Requirement: Lista de contatos do canal
`GET /channels/{id}/contacts` SHALL listar quem já escreveu para o canal, com id, nome e `thread_id`, do contato com a mensagem mais recente para o mais antigo, com a mesma paginação das mensagens do canal. `thread_id` é null quando a próxima mensagem vai criar uma thread.

#### Scenario: Contatos atendidos
- **WHEN** duas pessoas escreveram para o canal e o cliente lista os contatos
- **THEN** as duas aparecem com as suas threads, e a que escreveu por último vem primeiro

#### Scenario: Mensagens já apagadas pela retenção
- **WHEN** as mensagens de canal de um contato foram apagadas pela retenção
- **THEN** ele continua na lista, depois dos que têm mensagens

#### Scenario: Canal inexistente
- **WHEN** o canal não existe
- **THEN** a resposta é 404

### Requirement: Escolha da thread do contato
`POST /channels/{id}/contacts/{contactId}` com `thread_id` SHALL definir a thread das próximas mensagens do contato: uma thread existente ou null para começar uma nova. A thread anterior não é alterada. Uma mensagem que já entrou em uma thread termina nela, inclusive ao tentar de novo.

#### Scenario: Thread preparada no playground
- **WHEN** uma thread do playground tem um PDF, é escolhida para um contato e ele pergunta sobre o documento no Telegram
- **THEN** o assistant do canal responde com o conteúdo do PDF, e a pergunta e a resposta ficam nessa thread

#### Scenario: Começar uma thread nova
- **WHEN** o cliente envia `thread_id` null e o contato escreve
- **THEN** a resposta vem de uma thread nova, sem o histórico, e a anterior continua existindo

#### Scenario: Troca durante a execução
- **WHEN** a thread é trocada enquanto a run de uma mensagem está em andamento
- **THEN** essa mensagem é respondida pela thread anterior, e a seguinte usa a escolhida

#### Scenario: Troca enquanto um arquivo é lido
- **WHEN** a thread é trocada enquanto o arquivo enviado pelo contato ainda está sendo lido
- **THEN** a mensagem entra na thread escolhida

#### Scenario: Dados inválidos
- **WHEN** o corpo não tem `thread_id` ou a thread não existe
- **THEN** a resposta é 400 e a thread do contato não muda

#### Scenario: Contato inexistente
- **WHEN** o contato nunca escreveu para o canal
- **THEN** a resposta é 404

### Requirement: Thread de outro contato
O sistema SHALL recusar com 409 a escolha de uma thread que é a atual de outro contato, em qualquer canal, ou que tem mensagens de canal de outra pessoa. A recusa não altera nada.

#### Scenario: Thread em uso
- **WHEN** o cliente escolhe para um contato a thread atual de outro
- **THEN** a resposta é 409 com o nome do contato que a usa

#### Scenario: Conversa antiga de outra pessoa
- **WHEN** a thread não é a atual de ninguém, mas tem mensagens de canal de outra pessoa
- **THEN** a resposta é 409

#### Scenario: Voltar à própria conversa antiga
- **WHEN** o cliente escolhe uma thread que o mesmo contato usou antes
- **THEN** a escolha é aceita e as próximas mensagens continuam nela
