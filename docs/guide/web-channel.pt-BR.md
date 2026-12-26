<p align="right"><a href="web-channel.md">ENG</a> | <strong>PT</strong></p>

# Canal Web

Um chat para o seu site (ou uma página própria) respondido por um assistant, sem backend intermediário e sem expor a API key.

## Criar

No painel, **Channels → New channel → Web chat**: nome, assistant e, se quiser:

- **Welcome text**: primeira mensagem que o visitante vê.
- **Starter prompts**: até 6 frases prontas, uma por linha, mostradas como botões antes da primeira mensagem.
- **Menu of options**: o assistant pode terminar a resposta com opções clicáveis (generative UI).

Salve e clique em **Activate**. Pela API:

```bash
curl -X POST $SERVER/channels -H "Authorization: Bearer $KEY" -H "Content-Type: application/json" -d '{
  "type": "web", "name": "Dúvidas", "assistant_id": "asst_...",
  "welcome_text": "Olá! Como posso ajudar?",
  "starter_prompts": ["Qual o prazo de entrega?", "Como faço uma troca?"],
  "quick_replies": true
}'
curl -X POST $SERVER/channels/chn_.../activate -H "Authorization: Bearer $KEY"
```

## Colocar no site

```html
<script src="https://SEU-SERVIDOR/public/web-chat.js" data-channel="chn_..." async></script>
```

Opções: `data-color="#2563eb"`, `data-title="Ajuda"`, `data-open="true"`, `data-mode="page"` (tela cheia). Para abrir o chat com um botão seu: `window.AgentServerChat.open()`.

Página pronta para compartilhar como link: `https://SEU-SERVIDOR/public/channels/chn_.../chat`.

## Menu de opções

Com **Menu of options** ligado, a run recebe instruções para, quando fizer sentido, terminar a resposta com:

````
```options
- Rastrear pedido
- Falar com atendente
```
````

O servidor separa o bloco e devolve `options`; o widget mostra cada linha como botão, e o clique envia o texto. Funciona com qualquer modelo, sem tool calling.

## Como funciona

O widget conversa direto com o servidor, pela API pública. Não há API key no navegador, e nenhuma conexão fica aberta: o widget envia a pergunta e consulta a resposta.

```
 site do cliente                    agent-server                         modelo
 +--------------+                  +-----------------------------+      +-------+
 | web-chat.js  |  1 GET canal     | /public/channels/{id}       |      |       |
 |              | ---------------> |  sites permitidos, navegador|      |       |
 |              |  2 POST visitors |  rate limit                 |      |       |
 |              | ---------------> |  -> token do visitante      |      |       |
 |              |  3 POST messages |                             |      |       |
 |              | ---------------> |  mensagem "pending"  ---+   |      |       |
 |              |  4 GET messages/ |                         v   |      |       |
 |              |    {id} (1 s)    |  processador do canal: run  | ---> |       |
 |              | ---------------> |  na thread do visitante     | <--- |       |
 |              |  <- "answered"   |  resposta + options         |      |       |
 +--------------+                  +-----------------------------+      +-------+
```

1. **Canal:** o widget lê nome, boas-vindas, frases prontas e se o canal está ativo.
2. **Visitante:** na primeira visita, o servidor cria um visitante (`vis_...`) e devolve um token. O token é o id do visitante e a data de emissão, cifrados com AES-GCM e amarrados àquele canal. Não dá para forjá-lo nem usá-lo em outro canal, e o servidor não guarda nada até a primeira mensagem. O widget guarda o token no `localStorage`, então quem volta ao site continua a mesma conversa até o token vencer (`AGENT_WEB_CHAT_TOKEN_TTL`, 30 dias). Com o token vencido ou inválido, o widget cria outro visitante sozinho.
3. **Mensagem:** a pergunta (até 4000 caracteres) vira uma mensagem do canal, como as do Telegram, e a resposta é `pending`. Cada visitante tem no máximo uma mensagem em andamento. Uma segunda pergunta antes da resposta recebe 409.
4. **Run:** o mesmo processador dos canais do Telegram roda o assistant na thread do contato (o visitante). Com **Menu of options** ligado, a run recebe instruções extras para terminar com o bloco `options`. Não há envio no fim: a resposta fica na thread.
5. **Resposta:** o widget consulta o estado a cada segundo, por até 10 minutos. Quando chega `answered`, o servidor separa o bloco de opções do texto e o widget mostra os botões. Se a run falhar ou for cancelada no painel, vem `failed`, com o texto de falha do canal.

Como cada visitante é um contato com a sua thread, o painel mostra as conversas na lista de mensagens do canal, com cancelar e tentar de novo. O histórico (`GET /public/channels/{id}/messages`) refaz a conversa quando o visitante recarrega a página, inclusive uma resposta que ainda estava em andamento.

## API pública

Sem API key. As rotas de mensagem usam o header `X-Visitor-Token`.

| Método | Rota | |
|---|---|---|
| GET | `/public/channels/{id}` | nome, boas-vindas, frases prontas, `quick_replies`, `active` |
| POST | `/public/channels/{id}/visitors` | `{visitor_id, token}` |
| POST | `/public/channels/{id}/messages` | `{text}` → `{id, status: "pending"}` |
| GET | `/public/channels/{id}/messages/{messageId}` | `pending`, `answered` ou `failed`, com `reply.text` e `reply.options` |
| GET | `/public/channels/{id}/messages` | histórico da thread do visitante e `pending_message_id` |

Cada visitante é um contato do canal, com a sua thread, e as mensagens aparecem no painel como as do Telegram (cancelar e tentar de novo funcionam).

## Segurança e limites

Qualquer pessoa pode escrever num canal Web ativo, e cada mensagem usa o modelo. Em **Access and limits**, no canal:

- **Allowed sites**: um por linha, só esquema e host (`https://loja.com.br`, `https://*.loja.com.br` para subdomínios). Outros sites recebem 403. A página `/public/channels/{id}/chat` do próprio servidor sempre funciona. **Vazio aceita qualquer site**, então preencha antes de colocar o chat num site público.
- **Browsers only**: recusa `curl`, bibliotecas HTTP, automação headless e crawlers pelo User-Agent.
- **Limites**: mensagens por IP por minuto, por visitante por hora e do chat por dia. Vazio usa o padrão do servidor.

Acima de um limite, a resposta é 429 com `Retry-After`, e o widget mostra quanto esperar. Padrões, pelo ambiente:

| Variável | Padrão |
|---|---|
| `AGENT_WEB_CHAT_MESSAGES_PER_MINUTE_PER_IP` | 10 |
| `AGENT_WEB_CHAT_MESSAGES_PER_HOUR_PER_VISITOR` | 30 |
| `AGENT_WEB_CHAT_MESSAGES_PER_DAY_PER_CHANNEL` | 1000 |
| `AGENT_WEB_CHAT_VISITORS_PER_HOUR_PER_IP` | 20 |
| `AGENT_WEB_CHAT_TOKEN_TTL` | 30d |
| `AGENT_WEB_CHAT_PROXY_HOPS` | 1 |

`AGENT_WEB_CHAT_PROXY_HOPS` diz quantos proxies acrescentam ao `X-Forwarded-For` antes do backend: 1 com o nginx da imagem (docker-compose, imagem única) e 2 quando há outro proxy na frente, como na Railway. Baixo demais, todos os visitantes parecem o mesmo IP; alto demais, o visitante escolhe o próprio IP.

`Origin` e `User-Agent` barram outros sites e scripts preguiçosos, mas um script fora do navegador manda os headers que quiser. Quem protege o orçamento é o rate limit, principalmente o teto diário do chat. Os contadores ficam em memória: com várias instâncias, cada uma conta a sua parte.

## Limites

- Ainda não há CAPTCHA nem teto por custo em dinheiro.
- Só texto: o visitante não envia arquivos.
