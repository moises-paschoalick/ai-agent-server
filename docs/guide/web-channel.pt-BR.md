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

## Limites

- Qualquer pessoa com o link pode escrever, e cada mensagem usa o modelo. Cada visitante tem uma mensagem em andamento por vez, com até 4000 caracteres, e o canal precisa estar ativo.
- Ainda não há lista de origens permitidas nem rate limit por IP.
- Só texto: o visitante não envia arquivos.
