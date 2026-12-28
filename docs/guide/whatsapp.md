<p align="right"><strong>ENG</strong> | <a href="whatsapp.pt-BR.md">PT</a></p>

# WhatsApp channels

[← Back to the README](../../README.md)

A WhatsApp channel connects a WhatsApp Business number to an assistant, by Meta's official Cloud API, with no integrator in between. The steps, the messages, the flows and the threads are the ones of the [Telegram channels](telegram.md); this page has only what is different.

- [Try it without an account at Meta](#try-it-without-an-account-at-meta)
- [Connect a real number](#connect-a-real-number)
- [How it works](#how-it-works)
- [Costs and Meta's rules](#costs-and-metas-rules)
- [Test script with Meta's test number](#test-script-with-metas-test-number)

> **Not tested with a real number yet.** The channel was built from Meta's documentation and tested against a fake API and the simulator below. Go through the [test script](#test-script-with-metas-test-number) before using it with customers.

## Try it without an account at Meta

`tools/whatsapp-sim/sim.py` plays Meta's side: it needs only Python 3.8 or newer.

1. Point the server to the simulator, in `.env`, and start it again:

   ```bash
   AGENT_WHATSAPP_API_URL=http://host.docker.internal:8970   # docker compose
   AGENT_WHATSAPP_API_URL=http://localhost:8970              # backend outside Docker
   ```

2. Start the simulator, so that it can answer when the channel is created. The address of the webhook is only known after that, so use any one for now:

   ```bash
   python3 tools/whatsapp-sim/sim.py http://localhost:3947/ --app-secret test --host 172.17.0.1
   ```

   `--host 172.17.0.1` is the address of this machine for containers on Linux. Leave it out on Docker Desktop or with the backend outside Docker.
3. In **Channels**, **New channel**, choose **WhatsApp**: phone number ID `100000000000001`, any access token, and `test` as the app secret. **Activate** it.
4. Stop the simulator (`/quit`) and start it again with the **Callback URL** of the channel.
5. Type `/verify` and the **Verify token** of the channel, then a message. The answer shows up in the terminal, and the message on the screen.

`/audio`, `/image` and `/pdf` send a file, `/again` repeats the last notification, `/hide` hides the number of the person and `/fail 131047` refuses the next answer as Meta does outside the 24-hour window. `/undelivered 130497` accepts the next answer and then tells that it did not arrive. Remove `AGENT_WHATSAPP_API_URL` to go back to Meta.

## Connect a real number

1. At [developers.facebook.com](https://developers.facebook.com/apps), create a **Business** app and add the **WhatsApp** product. Meta gives a test number, which answers up to five numbers you register.
2. Copy the **Phone number ID** in **WhatsApp → API Setup** (it is not the phone number), and the **App secret** in **App settings → Basic**.
3. Create the access token: in **Business settings → System users**, create a system user, give it the app and the WhatsApp account, and generate a token with `whatsapp_business_messaging` and `whatsapp_business_management`. The token shown in API Setup also works, but expires in a day.
4. In **Channels**, create a WhatsApp channel with the three values, and **Activate** it. The server checks the token and the number with Meta.
5. In **WhatsApp → Configuration**, paste the **Callback URL** and the **Verify token** shown in the channel, then subscribe to the **messages** field. The channel shows when Meta verified it.

### The public address

Meta only calls an `https` address. On a server with a domain (Railway, for example), the one of the playground works: only `/public/whatsapp/` is open without login.

On your machine, use a tunnel **only to that path**. With a [named Cloudflare Tunnel](https://developers.cloudflare.com/tunnel/advanced/local-management/configuration-file/), in `config.yml`:

```yaml
tunnel: <tunnel id>
credentials-file: /home/you/.cloudflared/<tunnel id>.json
ingress:
  - hostname: whatsapp.example.com
    path: ^/public/whatsapp/
    service: http://localhost:3947
  - service: http_status:404
```

`cloudflared tunnel --url http://localhost:3947`, without a domain, opens the **whole playground** to the internet: do not use it with the default admin / admin.

## How it works

- **Webhook:** each channel has its own address. Every notification is checked with the app secret (`X-Hub-Signature-256`) before anything is stored, and a repeated one is answered once. Up to 1 MB each and 600 a minute per channel.
- **What it reads:** text, and with the options of the channel, audio, images and PDF. Stickers, locations, contacts, reactions and groups are ignored.
- **Answers:** with the formatting of WhatsApp, in messages of up to 4096 characters, the first one as a reply. Links go as text and address. The voice answer goes as an audio file, not as a voice note.
- **Read and typing:** the message is marked as read when it is accepted, and the contact sees "typing…" if the option is on.
- **Allowed numbers:** with a list, anyone else gets the refusal text. Brazilian numbers match with or without the 9 after the area code, because older accounts do not have it.
- **People who hide their number:** Meta sends an id such as `BR.1234...` in its place. They are answered, unless the channel has a list of numbers. The contact is another one if the number later shows up.
- **24 hours:** Meta only accepts answers up to 24 hours after the contact's last message. **Retry** after that fails, and the message says why. Messages that start a conversation (templates) are not supported.
- **Refusals of Meta:** too many calls and temporary failures are repeated up to three times. After a failure on Meta's side (HTTP 5xx) the message may, rarely, arrive twice. An expired token or a closed window fails at once.
- **Accepted and not delivered:** Meta may accept an answer and tell later that it did not arrive (a country restriction, for example). The output then goes from "sent" to "failed", with Meta's reason, and **Retry** sends what did not arrive.
- **Expired token:** type the new one in the channel, which can stay active.
- **Restart:** with `AGENT_STORE=memory`, contacts and messages are lost. Meta delivers again what the server could not receive.

| Variable | Default | What it is |
| --- | --- | --- |
| `AGENT_WHATSAPP_API_URL` | `https://graph.facebook.com` | address of the Graph API; another one only for the simulator |
| `AGENT_WHATSAPP_GRAPH_VERSION` | `v27.0` | version of the Graph API |

## Costs and Meta's rules

Read Meta's pages before going live, because both change often:

- **Price:** receiving is free. Since October 1, 2026, Meta charges for each answer inside the 24-hour window, by country: see [pricing](https://developers.facebook.com/documentation/business-messaging/whatsapp/pricing) and [non-template messages](https://developers.facebook.com/documentation/business-messaging/whatsapp/pricing/non-template-messages). A long answer is more than one message. The model is charged apart.
- **AI assistants:** Meta restricts general-purpose assistants on WhatsApp Business, and charges for them where it must allow them, such as Brazil: see [AI providers](https://developers.facebook.com/documentation/business-messaging/whatsapp/pricing/ai-providers). An assistant about your own business (orders, support, bookings) is another case. Write instructions that keep it on that subject.

## Test script with Meta's test number

- [ ] The channel is created and shows the number and the verified name.
- [ ] Meta accepts the callback URL and the verify token, and the channel shows "verified".
- [ ] A text is answered once, as a reply, in bold where the assistant used bold; the message shows as read and "typing…" appears.
- [ ] A voice note is transcribed, and answered in audio when the option is on.
- [ ] An image and a PDF are read.
- [ ] A number that is not on the allowed list gets the refusal text.
- [ ] A wrong app secret in the channel: nothing arrives, and Meta shows a delivery error.
- [ ] **Retry** on a message of more than 24 hours ago says that only the contact can resume the conversation.
- [ ] If you know someone who hides their number: they are answered.

With a Brazilian number and the test number, Meta may refuse the answer with error 131030 (recipient not in the allowed list): register the number both with and without the 9.
