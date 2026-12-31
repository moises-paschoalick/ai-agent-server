<p align="right"><strong>ENG</strong> | <a href="web-channel.pt-BR.md">PT</a></p>

# Web channel

[← Back to the README](../../README.md)

## TL;DR

- **What it is:** a chat for your site, with one line of HTML and no API key in the browser.
- **How:** **Channels** → **New channel** → **Web chat** → add your site in **Allowed sites** → **Activate** → paste the `<script>`.
- **Limits:** per IP, per visitor and per day, set in the channel. The daily one protects your budget.
- **Text only**, and a conversation ends after 24 hours without use.

---

A chat for your site (or a page of its own) answered by an assistant, with no backend in between and without exposing the API key.

## Create

In the panel, **Channels → New channel → Web chat**: name, assistant and, if you want:

- **Welcome text**: the first message the visitor sees.
- **Starter prompts**: up to 6 ready-made questions, one per line, shown as buttons before the first message.
- **Menu of options**: the assistant may end its answer with clickable options (generative UI).

Save and click **Activate**. Through the API:

```bash
curl -X POST $SERVER/channels -H "Authorization: Bearer $KEY" -H "Content-Type: application/json" -d '{
  "type": "web", "name": "Questions", "assistant_id": "asst_...",
  "welcome_text": "Hi! How can I help?",
  "starter_prompts": ["When will my order arrive?", "How do I return an item?"],
  "quick_replies": true,
  "allowed_origins": ["https://shop.example.com"]
}'
curl -X POST $SERVER/channels/chn_.../activate -H "Authorization: Bearer $KEY"
```

## Put it on your site

```html
<script src="https://YOUR-SERVER/public/web-chat.js" data-channel="chn_..." async></script>
```

Options: `data-color="#2563eb"`, `data-title="Help"`, `data-open="true"`, `data-mode="page"` (full screen). To open the chat from a button of yours: `window.AgentServerChat.open()`.

A ready page to share as a link: `https://YOUR-SERVER/public/channels/chn_.../chat`.

## Menu of options

With **Menu of options** on, the run gets instructions to end the answer, when it makes sense, with:

````
```options
- Track my order
- Talk to a person
```
````

The server splits the block off and returns `options`; the widget shows each line as a button, and a click sends its text. It works with any model, with no tool calling.

## How it works

The widget talks straight to the server, through the public API. There is no API key in the browser and no open connection: the widget sends the question and then checks for the answer.

```
 customer site                      agent-server                         model
 +--------------+                  +-----------------------------+      +-------+
 | web-chat.js  |  1 GET channel   | /public/channels/{id}       |      |       |
 |              | ---------------> |  allowed sites, browser     |      |       |
 |              |  2 POST visitors |  rate limits                |      |       |
 |              | ---------------> |  -> visitor token           |      |       |
 |              |  3 POST messages |                             |      |       |
 |              | ---------------> |  message "pending"  ----+   |      |       |
 |              |  4 GET messages/ |                         v   |      |       |
 |              |    {id} (1 s)    |  channel processor: run     | ---> |       |
 |              | ---------------> |  in the visitor's thread    | <--- |       |
 |              |  <- "answered"   |  answer + options           |      |       |
 +--------------+                  +-----------------------------+      +-------+
```

1. **Channel:** the widget reads the name, welcome text, starter prompts and whether the channel is active.
2. **Visitor:** on the first visit, the server creates a visitor (`vis_...`) and returns a token. The token is the visitor id, when it was created and when it was last used, encrypted with AES-GCM and bound to that channel. It cannot be forged or used on another channel, and the server stores nothing until the first message. The widget keeps the token in `localStorage`, so someone coming back to the site continues the same conversation until the token [expires](#how-long-a-conversation-lasts). With an expired or invalid token, the widget creates a new visitor on its own.
3. **Message:** the question (up to 4000 characters) becomes a channel message, like Telegram's, and the answer is `pending`. Each visitor has at most one message in progress; a second question before the answer gets 409.
4. **Run:** the same processor as the Telegram channels runs the assistant in the contact's (the visitor's) thread. With **Menu of options** on, the run gets extra instructions to end with the `options` block. Nothing is sent at the end: the answer stays in the thread.
5. **Answer:** the widget checks the state every second, for up to 10 minutes. When it gets `answered`, the server has split the options block off the text, and the widget shows the buttons. If the run fails or is cancelled in the panel, it gets `failed`, with the channel's failure text.

Because each visitor is a contact with their own thread, the panel shows the conversations in the channel's message list, with cancel and retry. The history (`GET /public/channels/{id}/messages`) rebuilds the conversation when the visitor reloads the page, including an answer still in progress.

## Public API

No API key. The message routes use the `X-Visitor-Token` header.

| Method | Route | |
|---|---|---|
| GET | `/public/channels/{id}` | name, welcome text, starter prompts, `quick_replies`, `active` |
| POST | `/public/channels/{id}/visitors` | `{visitor_id, token}` |
| POST | `/public/channels/{id}/messages` | `{text}` → `{id, status: "pending"}` |
| GET | `/public/channels/{id}/messages/{messageId}` | `pending`, `answered` or `failed`, with `reply.text` and `reply.options` |
| GET | `/public/channels/{id}/messages` | history of the visitor's thread and `pending_message_id` |

Each visitor is a contact of the channel, with their own thread, and the messages show up in the panel like Telegram's (cancel and retry work).

## Security and limits

Anyone can write to an active web channel, and every message uses the model. In **Access and limits**, on the channel:

- **Allowed sites**: the address of your site, one per line, scheme and host only (`https://shop.example.com`, `https://*.example.com` for subdomains). Every other site gets 403. **Empty refuses all of them**: only the server's own `/public/channels/{id}/chat` page works, as it always does.
- **Browsers only**: refuses `curl`, HTTP libraries, headless automation and crawlers by their User-Agent.
- **Limits**: messages per IP per minute, per visitor per hour and for the whole chat per day. Empty uses the server default.

Above a limit, the answer is 429 with `Retry-After`, and the widget shows how long to wait. Defaults, from the environment:

| Variable | Default |
|---|---|
| `AGENT_WEB_CHAT_MESSAGES_PER_MINUTE_PER_IP` | 10 |
| `AGENT_WEB_CHAT_MESSAGES_PER_HOUR_PER_VISITOR` | 30 |
| `AGENT_WEB_CHAT_MESSAGES_PER_DAY_PER_CHANNEL` | 1000 |
| `AGENT_WEB_CHAT_VISITORS_PER_HOUR_PER_IP` | 20 |
| `AGENT_WEB_CHAT_TOKEN_TTL` | 24h |
| `AGENT_WEB_CHAT_TOKEN_MAX_AGE` | 7d |

The limits per IP need the visitor's address, which the proxies in front of the server write in `X-Forwarded-For`. `AGENT_TRUSTED_PROXIES`, the same list the login page uses, says which proxies are believed. The image's nginx and Railway work without changes. With a reverse proxy of yours in front, add its address, or every visitor counts as that proxy.

### How long a conversation lasts

Each answer renews the token, so an open conversation does not expire. The token ends 24 hours after its last use and, even in use, 7 days after the visitor was created.

| Situation | Result |
|---|---|
| Comes back the next day, less than 24 h after the last answer | the conversation goes on |
| Comes back after 2 days | a new conversation |
| Talks every day for 8 days | a new conversation on the 8th day |

`Origin` and `User-Agent` keep out other sites and lazy scripts, but a script outside a browser sends whatever headers it wants. What protects the budget is the rate limit, above all the chat's daily cap. The counters live in memory: with several instances, each counts its own share.

## Limits

- No CAPTCHA yet, and no cap by cost in money.
- Text only: the visitor cannot send files.
