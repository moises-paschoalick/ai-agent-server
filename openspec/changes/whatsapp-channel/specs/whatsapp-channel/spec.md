## ADDED Requirements

### Requirement: Cadastro de canal WhatsApp
O sistema SHALL aceitar `type: "whatsapp"` em `POST /channels`, com nome, `assistant_id`, `phone_number_id`, `access_token` e `app_secret`. Ao salvar, o sistema confere o token e o número na Graph API e guarda o número exibido. Token e app secret são gravados cifrados e nunca aparecem inteiros nas respostas. O sistema gera um `verify_token` e mostra a URL do webhook do canal. Um `phone_number_id` pertence a um canal só.

#### Scenario: Criar canal WhatsApp
- **WHEN** o cliente envia `POST /channels` com `type: "whatsapp"`, um token aceito pela Graph API e um assistant existente
- **THEN** a resposta traz o canal com `type: "whatsapp"`, o número exibido, a URL do webhook, o `verify_token`, dicas do token e do app secret, e o estado `inactive`

#### Scenario: Token recusado
- **WHEN** a Graph API recusa o `access_token`
- **THEN** a resposta é 400, cita `access_token` e nada é gravado

#### Scenario: Número já cadastrado
- **WHEN** outro canal já usa o mesmo `phone_number_id`
- **THEN** a resposta é 409

### Requirement: Verificação do webhook
O sistema SHALL responder `GET /public/whatsapp/{channelId}/webhook` com 200 e o valor de `hub.challenge` quando `hub.mode` for `subscribe` e `hub.verify_token` for o do canal, e com 403 nos demais casos.

#### Scenario: Verificação aceita
- **WHEN** a Meta envia o GET com o `verify_token` do canal
- **THEN** a resposta é 200 com o `hub.challenge` em texto

#### Scenario: Verify token errado
- **WHEN** o GET traz outro `verify_token`
- **THEN** a resposta é 403

### Requirement: Recebimento assinado
O sistema SHALL aceitar notificações em `POST /public/whatsapp/{channelId}/webhook` só com `X-Hub-Signature-256` igual ao HMAC-SHA256 do corpo com o app secret do canal. Com a assinatura válida, grava cada mensagem de texto recebida uma única vez (pelo id da mensagem) e responde 200 antes de executar a run.

#### Scenario: Assinatura inválida
- **WHEN** chega um POST sem assinatura ou com assinatura errada
- **THEN** a resposta é 401 e nenhuma mensagem é gravada

#### Scenario: Notificação repetida
- **WHEN** a Meta reenvia a mesma mensagem
- **THEN** ela é gravada e respondida uma vez só

#### Scenario: Canal inativo
- **WHEN** chega uma notificação válida para um canal inativo
- **THEN** a resposta é 200 e nada é gravado

### Requirement: Resposta no WhatsApp
O sistema SHALL responder cada mensagem aceita pelo número do canal, com o texto convertido para a formatação do WhatsApp e dividido em partes de até 4096 caracteres, marcando a mensagem recebida como lida e mostrando o indicador de digitação enquanto a run não termina. Sem resposta da run, envia o texto de falha do canal.

#### Scenario: Pergunta respondida
- **WHEN** o contato envia uma pergunta e a run termina
- **THEN** o contato recebe a resposta como réplica da pergunta, e a mensagem termina com a saída `sent`

#### Scenario: Markdown na resposta
- **WHEN** a resposta tem `**prazo**`
- **THEN** o WhatsApp recebe `*prazo*`

#### Scenario: Número fora da lista
- **WHEN** o canal tem `allowed_numbers` e escreve um número fora da lista
- **THEN** o contato recebe o texto de recusa e nenhuma run é criada

### Requirement: Contatos e threads do WhatsApp
Cada número que escreve ao canal SHALL ser um contato com a sua thread, como no Telegram, com o nome do perfil do WhatsApp; as mensagens aparecem em `GET /channels/{id}/messages` com cancelar e tentar de novo.

#### Scenario: Segunda mensagem do mesmo número
- **WHEN** o mesmo número escreve de novo
- **THEN** a mensagem usa a mesma thread e o assistant tem o contexto anterior
