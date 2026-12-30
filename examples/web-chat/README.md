<p align="right"><strong>ENG</strong> | <a href="README.pt-BR.md">PT</a></p>

# Landing page with web chat

A sample page (texts in Portuguese) where the chat of a Web channel is the main content: the visitor asks the chat about the chat. Guide: [Web channel](../../docs/guide/web-channel.md).

| File | |
| --- | --- |
| [`index.html`](index.html) | the page; the code to add to your site is marked at the end |
| [`assistant.md`](assistant.md) | instructions of the assistant, welcome text and starter prompts that match the page |

1. In the panel, create an assistant with the instructions in `assistant.md`.
2. **Channels → New channel → Web chat**, with that assistant and the texts in `assistant.md`, then **Activate**.
3. In **Access and limits → Allowed sites**, add the address the page is served from, e.g. `http://localhost:8000`.
4. Copy this folder and replace `<BASE_URL>` and `<CHANNEL_ID>` at the end of `index.html`.
5. Serve it over HTTP, from inside the folder: `python3 -m http.server 8000 --bind 127.0.0.1`
6. Open `http://localhost:8000`.

**The chat does not work:**
- Opened as a file (`file://`): the server refuses it. Serve the page over HTTP.
- "Not enabled for this site": the address in the browser must be exactly one of the allowed sites (`localhost` and `127.0.0.1` are different).
