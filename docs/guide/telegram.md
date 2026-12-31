<p align="right"><strong>ENG</strong> | <a href="telegram.pt-BR.md">PT</a></p>

# Telegram channels

[← Back to the README](../../README.md)

## TL;DR

- **How:** create a bot in **@BotFather**, paste the token in **Channels**, choose the assistant and click **Activate**. No public address needed.
- **Careful:** without a **required group**, anyone who finds the bot is answered, and every message uses the model.
- **Also here:** the **Playground** and **API** lists, which show what each run did.

---

A channel connects a Telegram bot to an assistant, without Node-RED or any other tool in between. Open **Channels** in the chat header: each channel is a flow of three steps (**1. Message**, **2. Run**, **3. Output**), and every message received is listed with the state of each step.

1. On Telegram, talk to **@BotFather**, send `/newbot` and copy the token.
2. In **Channels**, create a channel with the token and an assistant, then **Activate**. Write to the bot: the message shows up on the screen and the answer on Telegram.
3. Optional: click **1. Message** and set a **required group**, so that only its members are answered. Add the bot to the group as an administrator and use the group id (a negative number, `-100...` for supergroups) or, for a public group, `@name`. Without a group, anyone who finds the bot is answered and every message uses the model.

The bot tokens are encrypted with a key the server generates with the first channel and keeps in `secrets.key`, in the data directory (`AGENT_DATA_DIR`). Keep that file with the data: without it, every bot token must be typed again, and the channel shows what is missing. To keep the key out of the data directory, as with PostgreSQL on a platform whose disk is lost at each deploy, copy the content of `secrets.key` to `AGENT_SECRETS_KEY`, which then takes its place.

How it works:

- **Only outgoing calls** (long polling): no public address or webhook is needed. Only private messages are answered: text and, when turned on, audio, images and PDF.
- **One thread per contact**, kept between messages. Choosing another assistant in **2. Run** starts a new one with each contact, because in the old one the model tends to go on as the previous assistant; the old threads are kept. Messages of the same contact are answered one at a time, in order; contacts do not wait for each other.
- **Choosing the thread:** **2. Run** lists the contacts, and each one can go on in another thread, such as one where you already sent a PDF from the playground, or start a new one. It is valid from the next message on. The contact can be told anything that is in the chosen thread, so a thread with the conversation of another contact is refused. After the retention (`AGENT_CHANNELS_RETENTION`), only the current thread of each contact is recognized as theirs.
- **Formatting:** bold, italic, code, headings, lists, quotes and links written in Markdown show as Telegram formatting; tables stay as text.
- **Typing:** the contact sees "typing…" while the assistant answers; turn it off in **1. Message**.
- **Audio, images and PDF:** off until you turn them on (see below).
- **No answer** (run failed, cancelled or expired): the contact gets the failure text of the channel, never the technical error, which is on the screen. Turn it off in **3. Output** to send nothing. An answer cut by the token limit is sent as it is.
- **Stop** ends a message waiting or running: the model stops writing and the text so far is not sent. **Retry** repeats only what failed: the delivery, or the run (only for the last message of the contact).
- **Run log:** clicking a message opens, in its row, what the run did: each model call (time, tokens) and the tools it asked for, with kind, time, arguments and result. A flow tool also shows the nodes it went through, with the input and output of each. While the run goes on, the log updates.
- **Client tools:** the run waits in `requires_action`, and a program or the screen sends the results. Without them in `AGENT_CHANNELS_CLIENT_TOOL_WAIT` (30 seconds), the model is told that the tool is not available and goes on, so the contact is not left waiting. To answer by hand on the screen, set a longer time. For a tool that always answers in a channel, use a [tool flow](tool-flows.md).
- **Playground:** see [below](#playground).
- **Restart:** with `AGENT_STORE=postgres`, waiting messages are answered afterwards. With `memory`, channels are kept (`channels.json`), but contacts and messages are lost with the threads. Telegram keeps messages not received for up to 24 hours.
- **One server per bot:** two servers polling the same bot conflict, and the channel shows the error.

**Audio, images and PDF.** Each channel chooses what it reads and with which models:

| Step | Option | Model |
| --- | --- | --- |
| **1. Message** | **Understand audio**: voice messages and audio files are transcribed, and the transcription is the message | `openai:...`, for example `openai:gpt-4o-mini-transcribe` |
| **1. Message** | **Read images**: the assistant gets the caption, the text in the image and a short description, not the image, so it does not need vision | any configured `provider:model` that reads images |
| **1. Message** | **Read PDF**: the assistant gets the caption and the text of the document | none for pages with text; scanned pages use the image model, one call per page |
| **1. Message** | **Keep the files received**: the original can be played or opened on the screen | none |
| **3. Output** | **Answer in audio**: never (default), only to who sends audio, or always. The text always goes first | `openai:...` and a voice, for example `openai:gpt-4o-mini-tts` and `alloy` |

- **Limits:** audio up to `AGENT_CHANNELS_MAX_AUDIO` (10 minutes) and 20 MB; images (photos, PNG, JPEG and WebP files) up to 5 MB; PDF as in [Files in the chat](sync-api.md#files-in-the-chat). Answers over 4096 characters go only as text. Each photo of an album is a separate message.
- **Cost:** every transcription, image and voice is a paid call, besides the run. Each one is a `media_call` in `GET /audit/events`.
- **Privacy:** audio, images and scanned pages go to the provider of the chosen model. The server keeps only the text taken from them, unless **Keep the files received** is on: the files then stay in the storage until their message is deleted (`AGENT_CHANNELS_RETENTION`, or with the channel or the thread). The voice answers are never kept.
- **Failures:** a file that could not be read sends the failure text, and **Retry** reads it again. If only the voice fails, the contact already has the text, and the reason is on the screen.

**Moving a bot from Node-RED:** try the channel with a separate bot first. Then turn off the flow that uses the real bot and activate the channel with its token. If the flow used a webhook, the screen asks before replacing it; if it used polling, turn the flow off first, or both compete for the messages. Contacts start new threads. To go back, deactivate the channel and turn the flow on again.

## Playground

The **Playground** item, in violet at the top of the channel list, shows what was sent in the chat, newest first, as a channel shows its messages: each message is a run with the same assistant and the same tools. Each row has the input in a violet box (with how many images and files came along), the assistant, the time, the status of the run, the model, the tools it called (failures in red, or "no tools") and the start of the answer or the error. Clicking a row opens the run log, with the arguments, result and time of each tool and, for a flow, its nodes. Filter by assistant at the top; the list updates while it is open. A run waiting for a client tool says so: send the result in the chat, not here. Use it to check that a message called the right tools and that they worked. Only the chat of the playground goes here: a `POST /chat` that a program makes with a key of `AGENT_API_KEYS` is under **API**. Messages sent before the **API** list existed stay here, including those of programs, since they did not record the key.

## API

The **API** item, in blue below **Playground**, shows the runs that programs created, newest first: every `POST /chat` made with a key of `AGENT_API_KEYS`, and every `/v1` run (the OpenAI SDK, n8n, Node-RED, any HTTP client), whatever the key. The rows are those of **Playground**, with the same log and the same **Stop**, and each one also says which API was called (`/chat` or `/v1`) and which key: the end of its hash, or `playground key` for a script that uses the key shown under **Configuration** › **API key**. A `/v1` run answers every user message added since the last answer: the row shows the last one and, when there were more, how many came before ("+2 messages"); opening the row shows them above the last one. Filter by key and by assistant at the top. A run waiting for a client tool waits for the program, which sends the result (`/tools/result` or `submit_tool_outputs`). `/v1` runs created before this list existed are not listed.

The key is never shown, only the first 12 characters of its SHA-256, as in the [audit trail](configuration.md#audit-trail). To know which program a hash is, compute the hash of its key:

```bash
printf %s "$KEY" | sha256sum | cut -c1-12
```

The list ends in those 12 characters; the screen shows the last 6.

### Calls

Opening a row also shows **Calls**, above the log: what the program did around the run, oldest first, one line per call with its time, method, route (without the thread part), HTTP status (red from 400) and duration. It lists the calls with this run, those made on the thread since the previous run (creating the thread, adding the messages) and the reads right after it, until the next call that is not a read (reading the answer). So a run stuck in `requires_action` because the program never sent the result, or messages that went into another run, show up here. The reads of the run that an SDK repeats while it waits come as one line: "×14 · 7 s · last status requires_action". Such a group appears when the program makes another call on the thread, after 10 s without a read, or when the server stops; while the run goes on, the section is read again every 3 s.

The section is a waterfall on one time axis, with a bar per call at its place and length, so you can see where a slow run lost its time. What the run did on the server comes in the same sequence, by start time, marked `LLM` or `TOOL` in the method column:
- each call to the model, its bar split into the time to the first token (lighter) and the rest of the answer;
- each tool run on the server, with its duration;
- a tool run by the program (`client`), drawn dashed from the moment the model asked for it until the program sent the result, or marked "waiting for the program" while it has not.

Hover a bar for its numbers (model, tokens, first token, answer). `GET /api-runs/{run_id}/timeline` returns the same data. A run whose audit events are gone shows only the calls, with "No server events kept".

Only the calls to the conversation routes are recorded (`/v1/threads` and below, `/threads` and below, `POST /chat`, `POST /tools/result`), as `api_call` events of the [audit trail](configuration.md#audit-trail): never the bodies, the messages or the tool results. The playground's own calls are left out: its proxy marks them with the header `X-Agent-Client: playground`. A program that sends this header also stays out of this section, and nothing else changes for it. Runs made before this version show no calls.

