<p align="right"><strong>ENG</strong> | <a href="whatsapp.pt-BR.md">PT</a></p>

# WhatsApp channels

[← Back to the README](../../README.md)

## TL;DR

- **What it is:** a WhatsApp Business number answered by an assistant, by Meta's official API.
- **How:** create the app at Meta, create the channel with the Phone number ID, the token and the App secret, then set the webhook and link the account to the app.
- **Needs:** a public `https` address. To try it without Meta, use the simulator.
- **Careful:** Meta charges for answers, and only accepts them up to 24 hours after the contact's last message.

---

A WhatsApp channel connects a WhatsApp Business number to an assistant, by Meta's official Cloud API, with no integrator in between. The steps, the messages, the flows and the threads are the ones of the [Telegram channels](telegram.md); this page has only what is different.

- [Try it without an account at Meta](#try-it-without-an-account-at-meta)
- [Connect a real number](#connect-a-real-number)
- [When something fails](#when-something-fails)
- [How it works](#how-it-works)
- [Costs and Meta's rules](#costs-and-metas-rules)
- [Test script with Meta's test number](#test-script-with-metas-test-number)

> **Partly tested with Meta.** With Meta's test number, a text was received and answered, and Meta accepted the answer but did not deliver it in Brazil ([130497](#when-something-fails)). Voice was tested with the simulator only; images and PDF, in the automated tests. Go through the [test script](#test-script-with-metas-test-number) before using it with customers.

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

The names of Meta's screens are the ones of December 2026 and change often.

1. At [developers.facebook.com](https://developers.facebook.com/apps), create an app with the use case **Connect with customers through WhatsApp**, in a business portfolio. Meta gives a test number, which only answers the numbers you register as recipients.
2. In **API Setup** (or **Step 1. Try it out**), copy the **Phone number ID** (it is not the phone number) and the id of the **WhatsApp Business account**. The **App secret** is in **App settings → Basic**.
3. Create the access token. The one generated on that same screen is enough for a first test, but lasts only a few hours. For continued use, create a system user in the settings of the business portfolio, give it the app and the WhatsApp account, and generate a token with `business_management`, `whatsapp_business_messaging` and `whatsapp_business_management`. If you choose an expiration, such as 60 days, write the date down: with an expired token the channel receives and does not answer.
4. In **Channels**, create a WhatsApp channel with the Phone number ID, the token and the App secret, and **Activate** it. The server checks the token and the number with Meta.
5. In **Configuration**, paste the **Callback URL** and the **Verify token** shown in the channel, then subscribe to the **messages** field, which is a separate step. The channel shows when Meta verified it.
6. Link the WhatsApp account to the app. Without it, the webhook is verified and no message arrives. The answer has to be `{"success":true}`:

   ```bash
   read -rp "WhatsApp Business account ID: " WABA
   read -rsp "Access token: " TOKEN; echo
   curl -X POST "https://graph.facebook.com/v27.0/$WABA/subscribed_apps" -H "Authorization: Bearer $TOKEN"
   unset TOKEN
   ```

### The public address

Meta only calls an `https` address. On a server with a domain (Railway, for example), the one of the playground works: only `/public/whatsapp/` is open without login.

On your machine, a Cloudflare Tunnel gives this address, for free.

#### Quick tunnel, without an account or a domain

For a short test. It opens the **whole playground** to the internet, behind its login, so change the password first.

1. Set a strong `FRONTEND_PASSWORD` in `.env` (`openssl rand -hex 16` generates one) and start the containers again. The `unset` matters when your shell exports these variables: they would win over `.env`.

   ```bash
   unset FRONTEND_USER FRONTEND_PASSWORD
   docker compose up -d
   ```

2. Install `cloudflared`. On 64-bit Ubuntu or Debian (for others, see [Cloudflare's downloads](https://developers.cloudflare.com/tunnel/downloads/)):

   ```bash
   curl -L -o /tmp/cloudflared.deb https://github.com/cloudflare/cloudflared/releases/latest/download/cloudflared-linux-amd64.deb
   sudo dpkg -i /tmp/cloudflared.deb
   ```

3. Open the tunnel, and leave the terminal open:

   ```bash
   cloudflared tunnel --url http://localhost:3947
   ```

4. Copy the `https://....trycloudflare.com` address it prints and open the playground by it: the Callback URL of the channel then already has the right address.
5. When you finish, close it with `Ctrl+C`. The address changes each time the tunnel is opened, and then the Callback URL has to be updated at Meta.

#### Named tunnel, with a domain at Cloudflare

The address is fixed, and **only the path of the webhook** is open. With a [named tunnel](https://developers.cloudflare.com/tunnel/advanced/local-management/configuration-file/), in `config.yml`:

```yaml
tunnel: <tunnel id>
credentials-file: /home/you/.cloudflared/<tunnel id>.json
ingress:
  - hostname: whatsapp.example.com
    path: ^/public/whatsapp/
    service: http://localhost:3947
  - service: http_status:404
```

## When something fails

| What you see | Cause and fix |
| --- | --- |
| The webhook is verified, but no message arrives | the **messages** field is not subscribed, or the account is not linked to the app (steps 5 and 6) |
| `subscribed_apps` answers error 100, subcode 33 | wrong id (it is the one of the account, not of the number), or a token without access to that account |
| 131030: recipient not in the allowed list | only with the test number: register the number of the person. In Brazil, both with and without the 9 after the area code |
| 131047: more than 24 hours | only the contact can resume the conversation |
| 130497: restricted from messaging users in this country | Meta restricts messages between some countries, such as to Brazil. Compare the country in the address of the business portfolio with the one of the contact; see [Meta's error codes](https://developers.facebook.com/documentation/business-messaging/whatsapp/support/error-codes) |
| Messages arrive and the answers fail with a token error | the token expired: type a new one in the channel |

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

- **Price:** receiving is free. Since October 1, 2026, Meta charges for each answer inside the 24-hour window, by country: the first 1,000 delivered in a month are free for each number, and without a payment method Meta stops delivering after them. See [pricing](https://developers.facebook.com/documentation/business-messaging/whatsapp/pricing) and [non-template messages](https://developers.facebook.com/documentation/business-messaging/whatsapp/pricing/non-template-messages). A long answer is more than one message. The model is charged apart.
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
