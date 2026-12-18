# Design: canal Web

## D1. Um tipo de canal, não um módulo novo

`Channel` ganha `type` (`TELEGRAM` | `WEB`, nulo = `TELEGRAM` nos canais já gravados) e `web` (`WebSettings`: `welcomeText`, `starterPrompts`, `quickReplies`). O canal Web reaproveita contatos, mensagens, threads, retenção, cancelar/tentar de novo e a tela de mensagens. Os campos do Telegram ficam vazios: `botId = 0`, sem token, `requiredGroupId = null`, `typing = false`, `media = NONE`. O tipo não muda depois de criado.

No Postgres, `channels.bot_id` vira nulo para canais Web (a coluna é `UNIQUE`, e vários nulos são permitidos). Em `channel_messages`, `bot_id = 0` e `update_id` é um número aleatório positivo, então a deduplicação `(channel_id, bot_id, update_id)` continua valendo.

## D2. Processador com dois transportes

O `ChannelProcessor` mantém as três etapas. Para canais Web:

- não decifra token, não consulta grupo (sem `requiredGroupId` o acesso é livre) e não mostra "digitando";
- na run, quando `quickReplies` está ligado, envia `additional_instructions` explicando o bloco de opções (D4);
- na saída não há envio: a resposta já está na thread. A mensagem termina como `sent` (ou `notice_sent` quando não há resposta, e o visitante vê o texto de falha).

`ChannelConnections` só cria o loop de long polling para Telegram; ativar um canal Web apenas o marca ativo, e o estado mostrado é `connected`.

## D3. API pública e identidade do visitante

Rotas sem API key em `/public/channels/{id}` (só canais Web; os demais respondem 404):

| Rota | Uso |
|---|---|
| `GET /public/channels/{id}` | nome, boas-vindas, frases prontas, `quick_replies`, `active` |
| `POST /public/channels/{id}/visitors` | cria o visitante: `{visitor_id, token}` |
| `GET /public/channels/{id}/messages` | histórico da thread do visitante e se há resposta em andamento |
| `POST /public/channels/{id}/messages` | envia `{text}`; 409 se já houver mensagem em andamento ou o canal estiver inativo |
| `GET /public/channels/{id}/messages/{messageId}` | estado (`pending`, `answered`, `failed`) e a resposta |
| `GET /public/channels/{id}/chat` | página HTML com o chat em tela cheia |

O token do visitante é `SecretCipher.encrypt("web:" + channelId, visitorId)` (AES-GCM): autenticado, sem tabela nova e válido só para aquele canal. Vai no header `X-Visitor-Token`. Um token inválido responde 401.

CORS: `/public/**` aceita qualquer origem, sem credenciais (o token vai em header, não em cookie), métodos `GET`/`POST` e os headers `Content-Type` e `X-Visitor-Token`.

## D4. Generative UI: frases prontas e menu de opções

- **Frases prontas**: configuradas no canal (até 6, cada uma com até 120 caracteres). O widget as mostra como botões antes da primeira mensagem; clicar envia a frase.
- **Menu de opções**: com `quick_replies` ligado, a run recebe instruções para, quando fizer sentido, terminar a resposta com
  ````
  ```options
  - Primeira opção
  - Segunda opção
  ```
  ````
  O backend (`WebReply.parse`) separa esse bloco do texto e devolve `options` (até 6). O widget mostra as opções como botões abaixo da última resposta; clicar envia o texto da opção. O formato é texto simples, então funciona com qualquer modelo do OpenRouter sem tool calling, e uma resposta sem o bloco continua normal.

## D5. Widget sem build

`/public/web-chat.js` é JavaScript puro (sem React), servido pelo Spring como recurso estático, com estilos isolados por prefixo de classe. Uso:

```html
<script src="https://SEU-SERVIDOR/public/web-chat.js" data-channel="chn_..." async></script>
```

Guarda `visitor_id` e token em `localStorage` por canal, renderiza markdown simples (negrito, itálico, código, links, listas) escapando o HTML, e consulta o estado da mensagem a cada segundo enquanto ela está `pending`. A página `/public/channels/{id}/chat` carrega o mesmo script com `data-mode="page"`.

## Riscos

- Rota pública consome créditos do LLM. Mitigação desta versão: uma mensagem em andamento por visitante, 4000 caracteres, canal precisa estar ativo. Rate limit por IP e origens permitidas ficam para a próxima versão.
- Um visitante pode criar muitos tokens. Cada um só vira contato quando envia mensagem, e as mensagens seguem a retenção do canal.
