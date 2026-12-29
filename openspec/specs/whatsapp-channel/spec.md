# whatsapp-channel Specification

## Purpose

Permite que um assistant atenda pessoas em um número do WhatsApp Business pela Cloud API da Meta, sem integrador: o servidor recebe as mensagens por um webhook assinado, executa o assistant, envia a resposta e mostra o estado de cada etapa, inclusive a entrega recusada pela Meta.

## Requirements

### Requirement: Tipo de canal
O sistema SHALL aceitar `type` em `POST /channels`, com `telegram` ou `whatsapp`, e devolvê-lo em todas as respostas de canal. Sem `type`, o canal é `telegram`, também nos canais salvos antes do campo existir. O tipo não muda depois de criado. Os canais Telegram continuam com o mesmo comportamento de hoje.

#### Scenario: Canal antigo
- **WHEN** o servidor lê um canal salvo antes de `type` existir
- **THEN** o canal aparece com `type: "telegram"` e continua recebendo e respondendo como antes

#### Scenario: Tipo desconhecido
- **WHEN** o cliente envia `POST /channels` com `type: "sms"`
- **THEN** a resposta é 400 citando o campo `type`, e nenhum canal é criado

#### Scenario: Trocar o tipo
- **WHEN** o cliente envia `POST /channels/{id}` com outro `type`
- **THEN** a resposta é 400 citando o campo `type`

### Requirement: Cadastro de canal WhatsApp
O sistema SHALL criar um canal `whatsapp` com nome, `assistant_id`, `phone_number_id`, `access_token`, `app_secret`, números permitidos (opcional) e as mesmas opções dos outros canais (textos de recusa e de falha, digitando, mídia). Ao criar, ou ao trocar o token ou o número, o servidor confere o token e o número na Graph API e guarda o número exibido e o nome verificado. Um `phone_number_id` pertence a um canal só. O canal nasce inativo, com um `verify_token` gerado pelo servidor.

#### Scenario: Criar canal WhatsApp
- **WHEN** o cliente envia `POST /channels` com `type: "whatsapp"`, um token aceito pela Graph API, o `phone_number_id` e um assistant existente
- **THEN** a resposta traz o canal com id `chn_...`, o número exibido, o caminho do webhook, o `verify_token` e o estado `inactive`

#### Scenario: Token ou número recusado
- **WHEN** a Graph API recusa o token ou não encontra o `phone_number_id`
- **THEN** a resposta é 400 citando o campo `access_token` ou `phone_number_id`, e nenhum canal é criado

#### Scenario: Número já usado
- **WHEN** o cliente cria um canal com o `phone_number_id` de outro canal
- **THEN** a resposta é 409 e cita o canal que já usa o número

#### Scenario: Campo obrigatório
- **WHEN** falta `phone_number_id`, `access_token` ou `app_secret`
- **THEN** a resposta é 400 citando o campo que falta

### Requirement: Credenciais do WhatsApp
O access token e o app secret SHALL ficar cifrados e nunca sair do servidor. As respostas trazem só uma dica de cada um (começo e fim). Um campo vazio na edição mantém o valor atual. O `verify_token` é mostrado ao operador e pode ser gerado de novo; o anterior deixa de valer.

#### Scenario: Segredos fora das respostas
- **WHEN** o cliente lê ou lista os canais
- **THEN** nenhuma resposta contém o access token nem o app secret, só as dicas

#### Scenario: Gerar outro verify token
- **WHEN** o operador pede um novo `verify_token`
- **THEN** a verificação da Meta com o token anterior passa a ser recusada

### Requirement: Verificação do webhook
O sistema SHALL responder à verificação da Meta em `GET /public/whatsapp/{channelId}/webhook`. Com `hub.mode=subscribe` e `hub.verify_token` igual ao do canal, responde 200 com o valor de `hub.challenge` em texto puro e registra a hora da verificação no canal. Nos outros casos, 403.

#### Scenario: Verificação aceita
- **WHEN** a Meta chama o `GET` com o `verify_token` do canal e `hub.challenge=123`
- **THEN** a resposta é 200 com o corpo `123`, e o canal mostra "webhook verificado" com a hora

#### Scenario: Token errado
- **WHEN** o `GET` chega com outro `verify_token`
- **THEN** a resposta é 403

#### Scenario: Canal inexistente
- **WHEN** o `GET` cita um canal que não existe ou não é WhatsApp
- **THEN** a resposta é 403, sem dizer se o canal existe

### Requirement: Assinatura das notificações
O sistema SHALL aceitar uma notificação em `POST /public/whatsapp/{channelId}/webhook` só com `X-Hub-Signature-256` igual ao HMAC-SHA256 do corpo recebido, sem alteração, com o app secret do canal, comparado em tempo constante. O limite por minuto conta só as notificações com assinatura válida. Corpo acima do limite, assinatura ausente ou errada: nada é gravado.

#### Scenario: Assinatura errada
- **WHEN** chega um `POST` com uma assinatura que não confere
- **THEN** a resposta é 401 e nenhuma mensagem é gravada

#### Scenario: Corpo grande demais
- **WHEN** chega um `POST` acima do limite de tamanho
- **THEN** a resposta é 413 e nada é gravado

#### Scenario: Excesso de notificações
- **WHEN** um canal recebe mais notificações por minuto que o limite
- **THEN** as que passam do limite recebem 429 e nada é gravado

### Requirement: Recebimento de mensagens do WhatsApp
Com a assinatura válida, o sistema SHALL gravar cada mensagem de texto, áudio, imagem ou documento PDF destinada ao `phone_number_id` do canal e responder 200 logo depois de gravar, antes da run. O `wamid` impede que uma notificação repetida grave a mesma mensagem duas vezes. Os outros tipos de mensagem são ignorados. As notificações de status (enviada, entregue, lida, falha) não criam mensagens. Com o canal inativo, a resposta é 200 e nada é gravado.

#### Scenario: Mensagem de texto
- **WHEN** chega uma notificação assinada com uma mensagem de texto
- **THEN** a resposta é 200, e a mensagem aparece no canal com o texto, o contato e o estado `queued`

#### Scenario: Reenvio da Meta
- **WHEN** a mesma notificação chega duas vezes
- **THEN** existe uma mensagem só, respondida uma vez

#### Scenario: Outro número
- **WHEN** a notificação é de outro `phone_number_id`
- **THEN** a resposta é 200 e nada é gravado

#### Scenario: Canal inativo
- **WHEN** chega uma notificação para um canal inativo
- **THEN** a resposta é 200 e nada é gravado

#### Scenario: Tipo não lido
- **WHEN** chega uma localização ou uma figurinha
- **THEN** a resposta é 200 e nada é gravado

### Requirement: Ativação do canal WhatsApp
Ativar um canal WhatsApp SHALL conferir de novo o token e o número na Graph API e passar a gravar as notificações. Desativar para de gravar. As mensagens já recebidas continuam sendo respondidas. O estado do canal mostra se o webhook já foi verificado e a hora da última notificação recebida.

#### Scenario: Ativar com token vencido
- **WHEN** o operador ativa um canal cujo token a Graph API recusa
- **THEN** a resposta é 400 citando `access_token`, e o canal continua inativo

#### Scenario: Estado do webhook
- **WHEN** o canal está ativo e nunca recebeu a verificação da Meta
- **THEN** o estado diz que o webhook ainda não foi verificado

### Requirement: Contato do WhatsApp
O contato SHALL ser identificado pelo identificador do usuário que a Meta manda na mensagem, com o nome do perfil quando vier. A resposta vai para esse mesmo identificador. Cada contato tem uma thread, como no Telegram, com a mesma escolha de thread no painel.

#### Scenario: Contato novo
- **WHEN** um número escreve pela primeira vez
- **THEN** o canal ganha um contato com o nome do perfil e uma thread nova

#### Scenario: Usuário sem número
- **WHEN** a Meta manda a mensagem com um identificador de usuário sem número de telefone
- **THEN** o contato é criado com esse identificador, e a resposta é enviada para ele

### Requirement: Números permitidos
O canal SHALL aceitar uma lista opcional de números permitidos, em formato internacional só com dígitos. Com a lista vazia, todos são atendidos. Um número do Brasil vale com e sem o 9 depois do DDD. Quem esconde o número fica fora de qualquer lista. Fora da lista, a mensagem fica `rejected` e o contato recebe o texto de recusa.

#### Scenario: Número fora da lista
- **WHEN** um número que não está na lista escreve
- **THEN** a mensagem fica `rejected`, nenhuma run é criada e o contato recebe o texto de recusa

#### Scenario: Número inválido na lista
- **WHEN** o operador salva a lista com um valor que não é um número internacional
- **THEN** a resposta é 400 citando o campo da lista

### Requirement: Mídia recebida pelo WhatsApp
Áudio, imagem e PDF SHALL ser lidos com os modelos e os limites que o canal configura, como no Telegram. O arquivo é baixado pela Graph API. Sem o modelo daquele tipo, a mensagem é ignorada. Uma legenda vai junto do que o arquivo diz. Os estados de leitura, os erros e a opção de guardar os arquivos são os mesmos dos outros canais.

#### Scenario: Nota de voz
- **WHEN** um contato manda uma nota de voz e o canal tem modelo de transcrição
- **THEN** a run recebe a transcrição como texto da mensagem

#### Scenario: Download recusado
- **WHEN** a Graph API não entrega o arquivo
- **THEN** a mensagem fica `failed` com o erro da Meta, e o contato recebe o texto de falha conforme a opção do canal

### Requirement: Lido e digitando
Ao aceitar uma mensagem, o sistema SHALL marcá-la como lida e, com a opção de digitando ligada, mostrar "digitando" ao contato, renovado enquanto a run não termina. Uma falha nessas chamadas não interrompe a resposta.

#### Scenario: Run longa
- **WHEN** a run leva mais que a duração do indicador
- **THEN** o indicador é renovado até a resposta ser enviada

#### Scenario: Indicador recusado
- **WHEN** a Graph API recusa a marcação de lido
- **THEN** a run e a resposta seguem normalmente

### Requirement: Resposta no WhatsApp
O sistema SHALL enviar a resposta do assistant como texto, com o markdown convertido para a formatação do WhatsApp (negrito, itálico, riscado, código, listas, títulos em negrito e links como texto e endereço), em partes de até 4096 caracteres, a primeira como réplica da mensagem do contato. Cancelar, tentar de novo, o aviso sem resposta e a contagem de partes enviadas funcionam como no Telegram.

#### Scenario: Resposta formatada
- **WHEN** o assistant responde `**Pedido A-1001**: pago`
- **THEN** o contato recebe `*Pedido A-1001*: pago`

#### Scenario: Resposta longa
- **WHEN** a resposta tem 9.000 caracteres
- **THEN** o contato recebe 3 partes, na ordem, e um reenvio depois de uma falha não repete as partes já enviadas

### Requirement: Erros de envio da Meta
Uma recusa da Meta que não se resolve repetindo, como a janela de 24 horas fechada ou o token inválido, SHALL terminar a saída com o erro da Meta em palavras simples, sem nova tentativa automática. Um 429 ou um erro temporário é repetido poucas vezes antes de falhar.

#### Scenario: Limite de envio
- **WHEN** a Graph API responde 429 ao primeiro envio e aceita o segundo
- **THEN** o contato recebe a resposta uma vez, e a saída fica `sent`

#### Scenario: Janela de 24 horas fechada
- **WHEN** o operador tenta de novo uma mensagem de mais de 24 horas atrás
- **THEN** a saída fica `failed` com um erro que explica que a conversa só pode ser retomada pelo contato

### Requirement: Entrega recusada depois do aceite
A Meta pode aceitar uma mensagem e avisar depois, em um status `failed`, que não a entregou. O sistema SHALL mostrar essa saída como `failed`, com o erro da Meta, e permitir tentar de novo a partir da primeira parte não entregue. Um aviso sem a etiqueta do sistema, ou de mensagem de outro canal, é ignorado.

#### Scenario: Conta restrita no país do contato
- **WHEN** a Meta aceita a resposta e manda um status `failed` com o código 130497
- **THEN** a saída passa de `sent` para `failed`, com o texto e o código do erro, e a mensagem pode ser tentada de novo

#### Scenario: Aviso durante o envio
- **WHEN** o status `failed` da primeira parte chega antes de o sistema enviar as outras
- **THEN** o envio para e a saída termina `failed`

### Requirement: Resposta em áudio no WhatsApp
Com a resposta em áudio ligada, o sistema SHALL enviar, depois do texto, o áudio gerado pelo modelo de voz do canal como arquivo de áudio. Uma falha no áudio é mostrada só ao operador, porque o contato já tem o texto.

#### Scenario: Pergunta em áudio
- **WHEN** a opção é responder em áudio quando a pessoa manda áudio, e o contato manda uma nota de voz
- **THEN** o contato recebe o texto e, em seguida, o áudio

#### Scenario: Envio do áudio recusado
- **WHEN** a Graph API recusa o arquivo de áudio
- **THEN** a mensagem fica com o texto `sent` e o áudio `failed` com o erro da Meta

### Requirement: Simulador local
O projeto SHALL trazer um simulador que permite usar um canal WhatsApp no painel sem conta da Meta. O simulador faz o papel da Graph API para o servidor (conferência do número, envios, lido, digitando, upload e download de mídia) e manda ao webhook mensagens de texto e de áudio assinadas com o app secret do canal. O servidor fala com o simulador quando a URL da Graph API aponta para ele.

#### Scenario: Conversa simulada
- **WHEN** o operador cria um canal WhatsApp com a URL da Graph API apontando para o simulador e manda "oi" pelo simulador
- **THEN** a mensagem aparece no painel, a run responde e o simulador mostra a resposta formatada

#### Scenario: Assinatura do simulador
- **WHEN** o simulador manda uma mensagem com um app secret diferente do canal
- **THEN** o servidor responde 401, como faria com a Meta
