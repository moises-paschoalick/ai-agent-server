# telegram-channel Specification

## Purpose

Permite que um assistant atenda pessoas no Telegram sem um integrador externo: o servidor recebe a mensagem, executa o assistant, envia a resposta e mostra o estado de cada etapa.

## Requirements

### Requirement: Cadastro de canal
O sistema SHALL permitir criar, listar, ler, editar e apagar canais em `/channels`, com nome, token do bot, `assistant_id`, grupo exigido (opcional), texto de recusa, texto de falha e a opção de mostrar o bot digitando (ligada por padrão). Ao criar ou trocar o token, o sistema confere o token no Telegram e guarda o id e o nome de usuário do bot. Todo canal nasce inativo.

#### Scenario: Criar canal
- **WHEN** o cliente envia `POST /channels` com um token válido e um assistant existente
- **THEN** a resposta traz o canal com id `chn_...`, o nome de usuário do bot e o estado `inactive`

#### Scenario: Token recusado
- **WHEN** o Telegram recusa o token informado
- **THEN** a resposta é 400, cita o campo `bot_token` e nenhum canal é criado

#### Scenario: Assistant inexistente
- **WHEN** o `assistant_id` informado não existe
- **THEN** a resposta é 400, cita `assistant_id` e nada é gravado

#### Scenario: Bot já cadastrado
- **WHEN** outro canal já usa o mesmo bot
- **THEN** a resposta é 409 e nenhum canal é criado

#### Scenario: Trocar token com canal ativo
- **WHEN** o cliente envia um token novo para um canal ativo
- **THEN** a resposta é 409 e o canal continua com o token anterior

#### Scenario: Apagar canal
- **WHEN** o cliente apaga um canal
- **THEN** o bot deixa de ser atendido, os contatos e as mensagens do canal são removidos e as threads continuam existindo

### Requirement: Proteção do token do bot
O sistema SHALL gravar o token do bot cifrado com a chave dos segredos do servidor, sem exigir configuração. O token nunca aparece inteiro em respostas da API, nem em mensagens de erro ou logs; a API mostra só o começo (parte do id público do bot) e os 4 últimos caracteres, para reconhecê-lo.

#### Scenario: Leitura do canal
- **WHEN** o cliente lê um canal
- **THEN** a resposta não contém o token inteiro, só a indicação de que ele está configurado e as suas pontas, como `123456…WXYZ`

#### Scenario: Chave ausente
- **WHEN** `AGENT_SECRETS_KEY` não está definida e o cliente cria um canal com um token válido
- **THEN** o canal é criado, e continua funcionando depois de reiniciar o servidor com os mesmos dados

#### Scenario: Chave não pôde ser gravada
- **WHEN** `AGENT_SECRETS_KEY` não está definida, o servidor não consegue gravar a chave e o cliente tenta criar um canal
- **THEN** a resposta é 400 com uma mensagem que cita `AGENT_SECRETS_KEY`, e nada é gravado

#### Scenario: Chave trocada
- **WHEN** o servidor sobe com uma chave diferente da que cifrou o token de um canal ativo
- **THEN** o servidor sobe e esse canal fica em `error`, pedindo o token de novo

#### Scenario: Chave perdida
- **WHEN** há um canal ativo e o servidor sobe sem `AGENT_SECRETS_KEY` e sem a chave gerada antes
- **THEN** o servidor sobe, e esse canal fica em `error`, com uma mensagem que pede para restaurar a chave ou digitar o token de novo

#### Scenario: Token digitado de novo
- **WHEN** o canal está em `error` pela chave perdida, é desativado, recebe o token de novo e é ativado
- **THEN** o canal volta a funcionar com uma chave nova

### Requirement: Ativação do canal
O sistema SHALL ativar e desativar canais por `POST /channels/{id}/activate` e `POST /channels/{id}/deactivate`. Se o bot tiver um webhook registrado, a ativação só o remove com `replace_webhook: true`. Desativar interrompe o recebimento, e as mensagens já recebidas terminam de ser processadas.

#### Scenario: Ativar
- **WHEN** o cliente ativa o canal de um bot sem webhook
- **THEN** o canal passa a receber mensagens e o estado chega a `connected`

#### Scenario: Bot com webhook
- **WHEN** o bot tem um webhook e o cliente ativa o canal sem `replace_webhook`
- **THEN** a resposta é 409, informa que outra integração usa o bot e o webhook continua registrado

#### Scenario: Substituir webhook
- **WHEN** o cliente repete a ativação com `replace_webhook: true`
- **THEN** o webhook é removido, sem descartar as mensagens pendentes, e o canal é ativado

### Requirement: Estado da conexão
Cada canal SHALL informar o estado da conexão: `inactive`, `connecting`, `connected` ou `error`, com a descrição do último erro. Falhas temporárias são repetidas com espera crescente. Um token recusado para as tentativas até que o canal seja ativado de novo.

#### Scenario: Telegram fora do ar
- **WHEN** o Telegram não responde e depois volta
- **THEN** o canal mostra `error` durante a falha e volta a `connected` sem ação do usuário

#### Scenario: Bot em uso por outro processo
- **WHEN** outro processo consulta as mensagens do mesmo bot
- **THEN** o canal mostra `error` com uma descrição que cita o conflito

#### Scenario: Token revogado
- **WHEN** o token é revogado com o canal ativo
- **THEN** o canal fica em `error` e as tentativas param

### Requirement: Recebimento de mensagens
O canal ativo SHALL registrar cada mensagem de texto recebida em chat privado antes de confirmá-la ao Telegram, e processá-la uma única vez. Áudio e imagem são tratados da mesma forma quando o canal tem o modelo correspondente, e PDF, quando a opção está ligada. Mensagens de grupos, edições e os demais conteúdos são ignorados.

#### Scenario: Texto em chat privado
- **WHEN** uma pessoa envia um texto ao bot
- **THEN** a mensagem aparece no acompanhamento do canal e segue para a execução

#### Scenario: Áudio em chat privado
- **WHEN** uma pessoa envia uma mensagem de voz a um canal com modelo de transcrição
- **THEN** a mensagem aparece no acompanhamento do canal e é lida antes da execução

#### Scenario: PDF em chat privado
- **WHEN** uma pessoa envia um PDF a um canal que lê PDF
- **THEN** a mensagem aparece no acompanhamento do canal e é lida antes da execução

#### Scenario: Entrega repetida
- **WHEN** o Telegram entrega a mesma mensagem duas vezes
- **THEN** só um registro e uma resposta são criados

#### Scenario: Mensagem de grupo
- **WHEN** alguém escreve num grupo em que o bot está
- **THEN** nada é registrado nem respondido

### Requirement: Acesso por grupo
Com um grupo exigido, o canal SHALL atender só quem participa dele, conferindo a participação no Telegram e reutilizando o resultado por no máximo 10 minutos. Sem grupo exigido, atende qualquer pessoa.

#### Scenario: Participante
- **WHEN** um participante do grupo envia uma mensagem
- **THEN** a mensagem é aceita e o assistant é executado

#### Scenario: Não participante
- **WHEN** quem não participa do grupo envia uma mensagem
- **THEN** a pessoa recebe o texto de recusa, a etapa 1 fica `rejected` e nenhuma thread ou run é criada

#### Scenario: Consulta impossível
- **WHEN** o Telegram não permite ao bot consultar o grupo
- **THEN** a etapa 1 fica `failed` com o motivo, a pessoa recebe o texto de falha e o assistant não é executado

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

### Requirement: Execução do assistant
Cada mensagem aceita SHALL gerar uma run do assistant do canal na thread do contato. O sistema processa uma mensagem por vez por contato, na ordem de chegada, e contatos diferentes em paralelo. Durante a execução, o Telegram mostra o bot digitando, se a opção do canal estiver ligada.

#### Scenario: Digitando desligado
- **WHEN** a opção está desligada e um contato envia uma mensagem
- **THEN** a resposta chega sem que o bot apareça digitando

#### Scenario: Mensagens seguidas
- **WHEN** um contato envia duas mensagens antes da primeira resposta
- **THEN** a segunda fica `queued` até a primeira terminar, e as duas são respondidas na ordem

#### Scenario: Contatos diferentes
- **WHEN** a run de um contato demora e outro contato envia uma mensagem
- **THEN** o segundo é atendido sem esperar o primeiro

#### Scenario: Thread ocupada por outro cliente
- **WHEN** a thread tem uma run ativa criada pelo `/v1`
- **THEN** a mensagem espera essa run terminar antes de ser executada

#### Scenario: Run esperando tool do cliente
- **WHEN** a run fica em `requires_action` e o resultado é enviado por `submit_tool_outputs`
- **THEN** a run continua e a resposta final é enviada ao contato

#### Scenario: Tool do cliente sem resultado
- **WHEN** nenhum programa envia o resultado em `AGENT_CHANNELS_CLIENT_TOOL_WAIT` (padrão 30 segundos)
- **THEN** o modelo recebe que a tool não está disponível, a run continua sem esperar de novo por outra tool do cliente, e as próximas mensagens do contato são atendidas

### Requirement: Envio da resposta
Quando a run termina `completed`, o canal SHALL enviar ao contato o texto da resposta daquela run, em partes de até 4096 caracteres, na ordem. Negrito, itálico, código, títulos, listas, citações e links em Markdown aparecem com a formatação do Telegram; se ele recusar a formatação, o texto vai sem ela. Quando o Telegram pede espera, o canal aguarda o tempo indicado e tenta de novo, até 3 vezes.

#### Scenario: Resposta com Markdown
- **WHEN** a resposta é `O pedido **A-1001** foi enviado`
- **THEN** o contato vê "A-1001" em negrito, sem asteriscos

#### Scenario: Resposta curta
- **WHEN** a run termina com um texto de 200 caracteres
- **THEN** o contato recebe uma mensagem com esse texto e a etapa 3 fica `sent`

#### Scenario: Resposta longa
- **WHEN** a resposta tem 9000 caracteres
- **THEN** o contato recebe o texto completo em mais de uma mensagem, na ordem

#### Scenario: Contato bloqueou o bot
- **WHEN** o Telegram recusa o envio porque o contato bloqueou o bot
- **THEN** a etapa 3 fica `failed` com o motivo

### Requirement: Aviso quando não há resposta
Quando a run termina em `failed`, `cancelled`, `expired` ou `incomplete`, não pode ser criada ou não produz texto, o canal SHALL enviar ao contato o texto de falha, quando a opção de enviá-lo está ligada. O aviso não traz detalhes técnicos. A exceção é a run `incomplete` pelo limite de tokens com texto: o contato recebe esse texto como resposta.

#### Scenario: Run falhou
- **WHEN** a run termina `failed`
- **THEN** o contato recebe o texto de falha, a etapa 3 fica `notice_sent` e o erro aparece só no acompanhamento

#### Scenario: Assistant apagado
- **WHEN** o assistant do canal foi apagado e chega uma mensagem
- **THEN** o contato recebe o texto de falha e o acompanhamento mostra que o assistant não existe

#### Scenario: Aviso desligado
- **WHEN** a opção de enviar o texto de falha está desligada e a run termina `failed` ou `cancelled`
- **THEN** o contato não recebe nada, a etapa 3 fica `notice_skipped`, o motivo aparece no acompanhamento e a mensagem pode ser tentada de novo

#### Scenario: Resposta cortada pelo limite
- **WHEN** a run termina `incomplete` pelo limite de tokens, com parte do texto gerada
- **THEN** o contato recebe esse texto e a etapa 3 fica `sent`

### Requirement: Acompanhamento das mensagens
`GET /channels/{id}/messages` SHALL listar as mensagens do canal, da mais nova para a mais antiga, com paginação por `limit` e `after`. Cada item traz o contato, o texto, o horário, os ids de thread e run e o estado das três etapas: mensagem, run e saída.

#### Scenario: Mensagem respondida
- **WHEN** uma mensagem foi respondida
- **THEN** o item mostra a etapa 1 `accepted`, a run `completed` e a etapa 3 `sent`

#### Scenario: Run em andamento
- **WHEN** a run ainda está em execução
- **THEN** o item mostra o status atual da run e a etapa 3 `pending`

#### Scenario: Canal inexistente
- **WHEN** o cliente lista as mensagens de um canal que não existe
- **THEN** a resposta é 404

### Requirement: Cancelar mensagem
`POST /channels/{id}/messages/{messageId}/cancel` SHALL cancelar uma mensagem em fila ou com run ativa. A geração em andamento é interrompida, o texto já gerado não é enviado, o contato recebe o texto de falha quando a opção de enviá-lo está ligada, e a próxima mensagem dele segue normalmente.

#### Scenario: Run ativa
- **WHEN** o cliente cancela uma mensagem com run `in_progress`
- **THEN** a run termina `cancelled`, a resposta do modelo não é enviada e, com a opção ligada, o contato recebe o texto de falha

#### Scenario: Mensagem em fila
- **WHEN** o cliente cancela uma mensagem que ainda não tem run
- **THEN** nenhuma run é criada para ela

#### Scenario: Mensagem terminada
- **WHEN** o cliente cancela uma mensagem já respondida
- **THEN** a resposta é 409 e nada muda

### Requirement: Tentar de novo
`POST /channels/{id}/messages/{messageId}/retry` SHALL repetir só a etapa que falhou. Se a run terminou `completed` e o envio falhou, envia as partes que faltam, sem nova run. Se a run não terminou `completed`, cria uma nova run, sem repetir a mensagem do usuário na thread. Nova run só vale para a última mensagem do contato.

#### Scenario: Envio falhou
- **WHEN** a run terminou `completed`, o envio falhou e o cliente tenta de novo
- **THEN** a resposta já gerada é enviada e nenhuma run é criada

#### Scenario: Run falhou
- **WHEN** a run falhou e o cliente tenta de novo
- **THEN** uma nova run é criada, a thread tem a mensagem do usuário uma única vez e o item passa a mostrar a nova run

#### Scenario: Contato já enviou outra mensagem
- **WHEN** a run falhou, o contato enviou outra mensagem depois e o cliente tenta repetir a primeira
- **THEN** a resposta é 409 e nenhuma run é criada

#### Scenario: Mensagem respondida
- **WHEN** o cliente tenta repetir uma mensagem já respondida
- **THEN** a resposta é 409

### Requirement: Retenção das mensagens de canal
O sistema SHALL apagar uma vez por dia as mensagens de canal terminadas há mais tempo que `AGENT_CHANNELS_RETENTION` (padrão 30 dias). Apagar uma thread apaga também as mensagens de canal ligadas a ela.

#### Scenario: Mensagem antiga
- **WHEN** uma mensagem terminou há 31 dias, com a retenção padrão
- **THEN** ela deixa de aparecer no acompanhamento, e a thread do contato continua existindo

#### Scenario: Thread apagada
- **WHEN** o cliente apaga a thread de um contato
- **THEN** as mensagens de canal dessa thread deixam de aparecer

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

### Requirement: Opção de enviar o texto de falha
Cada canal SHALL ter a opção `send_failure_text`, que define se o contato recebe o texto de falha quando não há resposta. O padrão é ligada, inclusive nos canais criados antes da opção. Ela não muda o texto de recusa.

#### Scenario: Canal existente
- **WHEN** o cliente lê um canal criado antes da opção
- **THEN** `send_failure_text` é `true` e o contato continua recebendo o texto de falha

#### Scenario: Desligar a opção
- **WHEN** o cliente edita o canal com `send_failure_text` `false`
- **THEN** a opção fica gravada e o texto de falha configurado não se perde

#### Scenario: Contato sem acesso
- **WHEN** a opção está desligada e um contato fora do grupo exigido escreve
- **THEN** ele recebe o texto de recusa, como antes
