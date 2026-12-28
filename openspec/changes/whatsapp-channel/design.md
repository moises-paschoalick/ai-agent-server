# Design: canal WhatsApp (MVP)

## Context

O motivo está em `proposal.md`. O estado atual que molda a solução:

- **Telegram por todo lado:**
  - `ChannelProcessor` recebe `TelegramClient` e o chama em cinco pontos: digitando, envio, voz, áudio e repetição de 429;
  - `ChannelMedia` baixa pelo Telegram;
  - `GroupAccess` confere o grupo no Telegram;
  - `ChannelService` confere o token com `getMe`;
  - a mídia da mensagem é `TelegramUpdate.Media`.
- **As três etapas não são do Telegram:** mensagem, run e saída, o estado gravado, a recuperação depois do restart, cancelar e tentar de novo funcionam para qualquer transporte.
- **Persistência:**
  - `channels.bot_id` é `NOT NULL UNIQUE`;
  - `channel_messages` é única por `(channel_id, bot_id, update_id)`, com `update_id` numérico;
  - o `body` em JSON guarda o resto do canal e da mensagem, e o modo `memory` usa um arquivo de `data/`.
- **Segurança:** `SecurityConfig` abre só `/health`, `OPTIONS` e `/error`. O nginx do painel exige login em tudo, menos nas rotas de login. Desde `default-ports`, as portas ficam em `127.0.0.1`.
- **Web chat:** a branch `feat/web-chat` cria `ChannelType { TELEGRAM, WEB }`, uma `V8` que tira o `NOT NULL` de `bot_id` e `/public/**` aberto, mas ainda não está na `main`.
- **Conta:** não há conta da Meta. Tudo precisa poder ser testado sem ela.

## Goals / Non-Goals

**Goals:**
- Um segundo transporte entra sem `if (telegram)` espalhados, e o terceiro (o web chat) também cabe.
- O Telegram não muda de comportamento: os testes atuais passam sem alteração de asserções.
- O canal WhatsApp é testável de ponta a ponta sem a Meta, nos testes e no painel.

**Non-Goals:**
- Várias instâncias do backend recebendo o mesmo webhook ao mesmo tempo. A deduplicação no banco já cobre o reenvio; a coordenação entre instâncias é a mesma de hoje.
- Gerenciar o app da Meta pelo servidor (assinar o campo `messages`, registrar a URL): o operador faz isso no painel da Meta.

## Decisions

### D1. `ChannelTransport` antes do WhatsApp

Uma interface no pacote `channels`, com uma implementação por tipo, escolhida pelo `ChannelType` do canal:

| Método | Telegram | WhatsApp |
|---|---|---|
| `allowed(channel, contact)` | grupo exigido (`GroupAccess`) | lista de números |
| `busy(channel, message, Busy)` | `sendChatAction` typing / record_voice | lido + digitando, uma vez por mensagem (D7) |
| `busyEvery()` | 4 s | 20 s |
| `parts(markdown \| plain)` | `FormattedText` com entities, 4096 | `WhatsAppText`, 4096 |
| `send(channel, message, part, index)` | `sendMessage`, com plano B em texto puro | `type: text`, `context` na primeira parte |
| `sendAudio(channel, message, mp3)` | voz, com plano B em áudio | upload + `type: audio` |
| `download(channel, media, maxBytes)` | `getFile` | `GET /{media-id}` + URL assinada |
| `accepted(channel, message)` | nada | lido, uma vez, ao aceitar (também com o digitando desligado) |
| `TransportException(code, retryAfter, permanent, message)` | de `TelegramException` | de erros da Graph API |

O `ChannelProcessor` fica com as etapas e chama só o transporte. A repetição curta (`patiently`) passa a olhar a `TransportException` e fica no `ChannelTransport`, em volta de cada chamada e não do `send` inteiro: assim, um 429 no plano B não refaz a chamada formatada que já foi recusada, como hoje. Sem `retryAfter`, a espera é fixa e curta (2 s).

O `ChannelTransports` escolhe o transporte do canal. Enquanto não existe `ChannelType` (grupo 2), ele devolve sempre o do Telegram. `ChannelMessage.Media` sai do pacote `telegram` para `channels`, com o mesmo JSON (os campos não mudam de nome), porque o `fileId` do WhatsApp é o id da mídia da Meta.

O segredo que cada transporte usa sai do canal pelo próprio transporte (`cipher.decrypt` continua no processador e é passado adiante). Assim, o `UnreadableSecretException` segue com o tratamento de hoje.

**Alternativa:** `if (channel.type() == WHATSAPP)` no processador, como o web chat fez com `isWebChannel()`. É mais rápido para um tipo, mas com três tipos o processador vira uma árvore de casos, e cada teste de Telegram corre o risco de pegar um ramo errado.

**Ordem:** a refatoração vai em um commit próprio, só com o Telegram, e com a suíte inteira passando antes do WhatsApp entrar.

### D2. Modelo do canal

- `ChannelType { TELEGRAM, WHATSAPP }`, com o mesmo JSON (`telegram`, `whatsapp`) e o mesmo `of(String)` do web chat, para juntar os dois depois sem conflito de nomes.
- O `Channel` ganha:
  - `type`, nulo nos canais antigos e lido como `TELEGRAM`;
  - `whatsapp`, um `WhatsAppSettings(phoneNumberId, displayPhone, verifiedName, encryptedAppSecret, verifyToken, allowedNumbers, verifiedAt, lastEventAt)`.
- O access token usa o `encryptedToken` que já existe, para reaproveitar a dica, a perda da chave e o teste `ChannelLostKeyTest`.
- `botId` fica 0 e `botUsername` nulo no WhatsApp. `requiredGroupId` é recusado (400) num canal WhatsApp.
- **Persistência:**
  - **migração `V8__channels_without_bot.sql`:** `ALTER TABLE channels ALTER COLUMN bot_id DROP NOT NULL`, a mesma alteração do web chat;
  - **gravação do canal:** com `botId == 0`, o `PostgresChannelStore` grava `bot_id` nulo, porque dois canais WhatsApp com 0 bateriam no `UNIQUE`;
  - **unicidade:** a do `phone_number_id` é conferida pelo `ChannelService` (`synchronized`, como a do bot);
  - **modo `memory`:** o arquivo de canais guarda os campos novos no mesmo JSON.

### D3. Mensagem e deduplicação

A mensagem do WhatsApp usa:
- `bot_id = 0`, porque `channel_messages.bot_id` continua `NOT NULL` e um nulo ali quebraria a deduplicação: nulos são distintos no `UNIQUE`;
- `update_id` = os primeiros 63 bits do SHA-256 do `wamid`, positivo;
- `externalId = wamid` no `body`, para o `context` da réplica e para marcar como lida.

Uma colisão de 63 bits dentro de um canal é desprezível. Se um dia preocupar, uma coluna `external_id` com `UNIQUE (channel_id, external_id)` resolve sem mudar a API.

**Alternativa:** coluna nova agora. É mais limpa, mas mexe no índice único que o Telegram usa e na `V8` que o web chat também tem. Fica para quando houver motivo.

### D4. Webhook

`WhatsAppWebhookController` em `/public/whatsapp/{channelId}/webhook`:

- **`GET`:**
  - com `hub.mode=subscribe` e `hub.verify_token` igual ao do canal, `200 text/plain` com `hub.challenge` e grava `verifiedAt`;
  - qualquer outro caso, inclusive canal inexistente ou de outro tipo, é 403 sem corpo.
- **`POST`:**
  1. lê o corpo como bytes, até 1 MB (acima disso, 413);
  2. confere `X-Hub-Signature-256: sha256=<hex>` com HMAC-SHA256 do app secret, por `MessageDigest.isEqual`; sem canal, de outro tipo ou com assinatura errada, 401;
  3. canal inativo: 200 sem gravar, com o motivo em `debug` (a Meta não deve ficar reenviando);
  4. percorre `entry[].changes[]` com `field == "messages"`, confere `value.metadata.phone_number_id` e grava cada item de `messages[]` dos tipos `text`, `audio`, `image` e `document` com `mime_type: application/pdf`;
  5. em `statuses[]`, um `failed` marca como falha a mensagem de onde veio a resposta, com o erro da Meta; os outros status são ignorados. Cada envio leva em `biz_opaque_callback_data` a etiqueta `<id da mensagem>/<parte>` (ou `/audio`), que a Meta devolve no status: assim o aviso acha a mensagem sem guardar os ids enviados, mesmo quando chega antes do fim do envio;
  6. grava `lastEventAt`, acorda o worker do contato e responde 200.
- **Limite por canal:** um contador de janela fixa em memória, 600 notificações por minuto, só contra inundação. Acima disso, 429. Conta só as assinadas: contar também as recusadas deixaria um estranho gastar o limite e calar o canal.
- **`lastEventAt`** é gravado no máximo a cada 10 s e fora da resposta, para uma rajada de status não regravar o canal a cada chamada.
- **Onde fica:** o controller e o transporte ficam no pacote `channels`, que tem acesso ao que não é público (como o do Telegram); `channels/whatsapp` tem o cliente, a assinatura e o parser.

O controller grava como o polling do Telegram faz em `ChannelConnections`: `store.receive(ChannelMessage.received(...))`, que ignora a chave repetida, e `processor.wake` só quando a mensagem é nova. Também usa o mesmo filtro: mídia de um tipo que o canal não lê é ignorada.

**Rota por canal, e não uma só:** o canal é conhecido antes de abrir o corpo, cada canal confere com o seu app secret, e um app da Meta por cliente fica natural.

### D5. Cliente da Graph API

`WhatsAppClient` com `java.net.http`. A base vem de `agent.whatsapp.api-url` (`AGENT_WHATSAPP_API_URL`, padrão `https://graph.facebook.com`) mais `agent.whatsapp.graph-version`, com o padrão v27.0, a versão dos exemplos da documentação da Meta na implementação (2026-12-27). Usa `Authorization: Bearer`, conexão de 5 s e leitura de 20 s.

| Chamada | Uso |
|---|---|
| `GET /{phone_number_id}?fields=display_phone_number,verified_name` | conferir token e número ao salvar e ativar |
| `POST /{phone_number_id}/messages` `type: text` | resposta, com `context.message_id` na primeira parte |
| `POST /{phone_number_id}/messages` `status: read` + `typing_indicator` | lido e digitando |
| `GET /{media_id}` → `url`, depois `GET url` com o mesmo token | download, cortado em `maxBytes` |
| `POST /{phone_number_id}/media` (multipart, `audio/mpeg`) → `id`, depois `type: audio` | resposta em áudio |

Os erros vêm do corpo `error.code`, `error.message` e `error_data.details`, com a mensagem da Meta e o código:
- **sem repetir:** 401/190 (token inválido) e 131047 (janela de 24 horas), com texto próprio;
- **com repetição curta:** 429, 130429 (limite de envio) e 5xx.

Destinatário: o `to` é o `contactId`. Quem esconde o número (os nomes de usuário do WhatsApp) vem sem `messages[].from` e sem `contacts[].wa_id`; o identificador está em `messages[].from_user_id` e `contacts[].user_id`, no formato `US.13491208655302741918` (país, ponto e até 128 letras e números). O envio para ele usa `recipient` no lugar de `to`, com `recipient_type: individual`. Conferido em 2026-12-27 em [business-scoped user IDs](https://developers.facebook.com/documentation/business-messaging/whatsapp/business-scoped-user-ids).

- Com lista de números permitidos, quem esconde o número é recusado: não há como conferir.
- Números do Brasil são comparados com e sem o 9 depois do DDD, porque a Meta manda o das contas antigas sem ele.

A duração do áudio não vem no webhook. Para o limite de `AGENT_CHANNELS_MAX_AUDIO`, o `OggDuration` a lê do próprio arquivo Ogg, antes de transcrever.

Token, app secret e número podem mudar com o canal ativo: não há conexão aberta como no polling do Telegram, e um token vencido se resolve sem parar o canal.

### D6. Formatação

`WhatsAppText` parte do `FormattedText` já usado no Telegram, divide em 4096 e escreve as marcas em cada parte:
- `**x**` → `*x*`, `*x*` e `_x_` → `_x_`, `~~x~~` → `~x~`;
- código em linha e em bloco ficam com crases (o WhatsApp mostra os dois);
- títulos `#` viram uma linha em negrito, e listas `-` saem como `• `;
- `[texto](url)` → `texto (url)`.

A divisão em 4096 caracteres usa a mesma regra do `TextParts`: quebra em parágrafo, depois em linha, depois em espaço.

**Alternativa, a do plano inicial:** converter direto do markdown. Seria um segundo leitor de markdown, e um corte no meio de um negrito deixaria a marca aberta. Escrevendo as marcas depois do corte, a formatação fecha no fim de uma parte e reabre na seguinte.

### D7. Lido e digitando

Ao aceitar, `accepted` marca como lida, e `busy` manda `status: read` com `typing_indicator: {type: "text"}` para o `wamid`. O indicador some depois de cerca de 25 segundos ou quando a resposta chega. O processador repete a cada `busyEvery()` (20 s) enquanto a run não termina, como faz com o Telegram a cada 4 s. Repetir a marcação de lido é aceito pela Meta. Falhas só vão para o log em `debug`, como hoje.

### D8. Áudio de saída

O MP3 que o `ChannelMedia.speak` já gera é enviado como áudio comum (upload e `type: audio`), sem conversão. A nota de voz nativa pede OGG/Opus e uma conversão no servidor (ffmpeg ou um codec Java), e fica fora do MVP. O texto vai antes, como no Telegram.

### D9. Segurança e nginx

- `SecurityConfig`: `requestMatchers("/public/whatsapp/**").permitAll()`. Quando o web chat entrar, a regra vira a `/public/**` dele.
- **nginx do painel:** `location /public/whatsapp/` sem o login, com `proxy_pass` para o backend, `client_max_body_size 1m` e sem reescrever o corpo.
- **Desenvolvimento local:** o guia mostra um túnel (cloudflared, com uma regra de `ingress` só para `^/public/whatsapp/`) apontando para o painel, sem abrir `AGENT_BIND`.
- Números de telefone ficam em `channel_contacts`, sob a mesma retenção das mensagens. Os logs não mostram o número inteiro, só os 4 últimos dígitos.
- O `verify_token` tem 32 caracteres aleatórios (`SecureRandom`, base62). Não é segredo forte, porque quem protege o `POST` é a assinatura, mas não é previsível.

### D10. Simulador local

`tools/whatsapp-sim/sim.py`, em Python só com a biblioteca padrão, com dois papéis no mesmo processo:

1. **Graph API falsa** numa porta local:
   - responde à conferência do número;
   - guarda e mostra no terminal os envios (texto já formatado, áudio salvo num arquivo), as marcações de lido e o digitando;
   - serve mídia para download.
2. **Remetente:** um prompt no terminal manda texto, ou um arquivo `.ogg`/`.mp3` como nota de voz, para o webhook do canal, com a assinatura feita com o app secret informado.

No compose, `AGENT_WHATSAPP_API_URL=http://host.docker.internal:<porta>` aponta o servidor para o simulador. O guia explica as duas linhas de uso.

Nos testes do backend, o `FakeWhatsApp` (servidor HTTP local, como o `FakeTelegram`) faz o papel 1, e os testes assinam o corpo com o app secret do canal de teste.

### D11. Painel

- **`ChannelEditor`:**
  - na criação, escolha entre Telegram e WhatsApp;
  - no WhatsApp: `phone_number_id`, access token e app secret com dica e "deixe vazio para manter", e números permitidos;
  - sem grupo exigido;
  - as opções de mídia e de textos são as de hoje.
- **Depois de criado:**
  - **URL do webhook:** montada com a origem do navegador e o caminho, com a nota "troque pela URL pública (túnel ou domínio)";
  - **`verify_token`:** com copiar e "Gerar outro";
  - **estado:** "Webhook verificado às …" ou "Aguardando a verificação da Meta", e a hora da última notificação.
- **`ChannelsView`:** ícone e rótulo do tipo em cada canal. O detalhe das mensagens é o de hoje.

## Risks / Trade-offs

- **[Formato do usuário sem número ainda incerto]** → contato por identificador opaco, tarefa própria para conferir o payload na documentação da Meta e teste com o `FakeWhatsApp`. Se o formato mudar, muda só o parser e o campo `to`.
- **[Sem conta da Meta, o MVP pode divergir da API real]** → as chamadas seguem a documentação e um SDK atual (`@solvejet/whatsapp-cloud-api`, consultado via Context7); o guia traz um roteiro de teste com número de teste da Meta para quando houver conta; o simulador cobre o resto.
- **[A refatoração quebrar o Telegram]** → commit separado, sem WhatsApp, com `ChannelApiTest`, `ChannelMediaTest`, `ChannelFlowTest` e `ChannelContactsTest` passando sem mudar asserções.
- **[Webhook público inundado]** → assinatura antes de qualquer gravação, corpo limitado a 1 MB e limite por canal. O nginx só expõe esse caminho sem login.
- **[Colisão de `V8` com o web chat]** → mesma alteração, idempotente. Quem entrar depois descarta a sua, como está em `proposal.md`.
- **[Custo da Meta]** → cada resposta é uma mensagem de serviço. O guia explica a franquia, e o contador de mensagens fica para depois do MVP.
- **[Janela de 24 horas em "tentar de novo"]** → erro 131047 em palavras simples e sem repetição automática.

## Migration Plan

- **`V8` aditiva:** só tira o `NOT NULL`. Canais e mensagens do Telegram não mudam.
- **Canais antigos:** sem `type` no JSON, são lidos como Telegram. Não há reescrita em massa.
- **Volta atrás:** remover o tipo WhatsApp da tela e do serviço não exige migração. A `V8` pode ficar, porque um `bot_id` nulo só existe em canais WhatsApp, que seriam apagados antes.

## Open Questions

- Nenhuma. O que falta é conferir com um número real (veja `tasks.md`).
