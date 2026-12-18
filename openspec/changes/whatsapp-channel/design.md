# Design: canal WhatsApp

## D1. Mais um tipo de canal

`ChannelType.WHATSAPP` e `WhatsAppSettings` no `Channel`: `phoneNumberId`, `displayPhone` (para o painel), `encryptedAccessToken`, `encryptedAppSecret`, `verifyToken`, `allowedNumbers` (vazio = todos) e `graphVersion` (padrão do servidor). Os campos do Telegram ficam vazios, como no canal Web (`botId = 0`, sem grupo). Um `phone_number_id` pertence a um canal só (409 se repetido), como o bot do Telegram.

No Postgres, `channels.body` já guarda o JSON; a unicidade do `phone_number_id` é conferida pelo serviço. Se a conferência em memória não bastar com várias instâncias, uma coluna `external_id` com `UNIQUE` (migração) fica para depois.

## D2. Webhook

| Rota | Uso |
|---|---|
| `GET /public/whatsapp/{channelId}/webhook` | Verificação: com `hub.mode=subscribe` e `hub.verify_token` igual ao do canal, responde 200 com `hub.challenge` em texto; senão 403 |
| `POST /public/whatsapp/{channelId}/webhook` | Notificações da Meta |

Uma URL por canal: o canal é conhecido antes de abrir o corpo, e cada canal confere a assinatura com o seu app secret.

O `POST`:

1. Lê o corpo como bytes (até 1 MB) e confere `X-Hub-Signature-256: sha256=<hex>` = HMAC-SHA256(app secret, corpo), em tempo constante. Assinatura errada ou ausente: 401, nada é gravado.
2. Percorre `entry[].changes[].value`: confere que `metadata.phone_number_id` é o do canal; para cada item de `messages[]` do tipo `text`, grava uma `ChannelMessage` com o `wamid` como chave de deduplicação, `from` como contato e `contacts[].profile.name` como nome. Tipos ainda não lidos (imagem, áudio...) são ignorados nesta change, ou respondidos com um aviso configurável. `statuses[]` (entregue, lido, falhou) só atualizam o estado de saída da mensagem correspondente, quando houver.
3. Responde 200 logo depois de gravar. A run acontece no worker, como no Telegram, porque a Meta reenvia notificações que não recebem 200 a tempo.

Canal inativo: 200 sem gravar (a Meta não deve ficar reenviando), com o motivo no log.

Deduplicação: hoje `channel_messages` é único por `(channel_id, bot_id, update_id)` com `update_id` numérico. O `wamid` é texto, então a mensagem ganha `externalId` no `body` e a chave usa um hash estável do `wamid` em `update_id` (64 bits de SHA-256) com `bot_id = 0`. Colisão em 64 bits dentro de um canal é desprezível; se preocupar, uma coluna `external_id` com `UNIQUE (channel_id, external_id)` resolve.

## D3. Transporte no processador

`ChannelProcessor` hoje tem os ramos Telegram e Web. Com o terceiro, os pontos que variam passam para uma interface `ChannelTransport` (`allowed`, `showBusy`, `send`, `sendNotice`, `maxText`, `format`), com uma implementação por tipo, escolhida pelo `ChannelType`. As três etapas e o estado gravado não mudam.

WhatsApp:

- **Acesso**: número em `allowedNumbers`, quando houver; senão todos. Recusado: texto de recusa do canal.
- **Ocupado**: ao aceitar, `POST /messages` com `status: read`, `message_id` e `typing_indicator: {type: text}`. O indicador some depois de 25 segundos ou quando a resposta chega, então é reenviado a cada 20 segundos enquanto a run não termina.
- **Envio**: `type: text`, partes de até 4096 caracteres, `context.message_id` na primeira parte (a resposta aparece como réplica da pergunta). Erros 429 e 5xx com nova tentativa curta; 4xx terminam a saída com o erro da Meta (por exemplo, janela de 24 horas fechada numa nova tentativa tardia).
- **Formatação**: `WhatsAppText` converte o markdown da resposta: `**x**` → `*x*`, `*x*`/`_x_` → `_x_`, `~~x~~` → `~x~`, código mantido, links como texto e URL, títulos em negrito, listas mantidas.

## D4. Cliente da Graph API

`WhatsAppClient` com `java.net.http`, base `https://graph.facebook.com/{versão}` (configurável, para testes com um servidor falso, como `agent.telegram.api-url`), `Authorization: Bearer <access token>`, timeouts curtos. Ao salvar o canal, o servidor chama `GET /{phone_number_id}?fields=display_phone_number,verified_name` para conferir token e número e guardar o número exibido; token recusado: 400 no campo `access_token`.

## D5. Credenciais e verify token

- `access_token` e `app_secret` cifrados pelo `SecretCipher` com o id do canal; a API mostra só uma dica (início e fim), como `bot_token_hint`.
- `verify_token` gerado pelo servidor (32 caracteres aleatórios) ao criar o canal, mostrado no painel com a URL completa do webhook para copiar no painel da Meta; pode ser regenerado.
- O token de acesso recomendado é o de usuário de sistema (permanente). O painel avisa quando o token parece temporário (a conferência do D4 falha depois de 24 horas).

## D6. Segurança

- Sem a assinatura válida, nada é gravado: é o que impede alguém de forjar mensagens no webhook público.
- A rota do webhook não passa pelos limites do chat Web; tem um limite próprio por canal (requisições por minuto), alto, só contra inundação.
- O corpo chega intacto: o nginx não altera o corpo em `proxy_pass`, mas qualquer filtro que reescreva JSON antes do backend quebraria a assinatura.
- Números de telefone são dados pessoais: ficam em `channel_contacts` como o id do Telegram, sob a mesma retenção das mensagens.

## D7. Testes

Um `FakeWhatsApp` (servidor HTTP local, como o `FakeTelegram`) recebe os envios e responde à conferência do D4. Os testes assinam o corpo com o app secret do canal de teste.
