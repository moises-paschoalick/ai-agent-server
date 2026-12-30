<p align="right"><a href="README.md">ENG</a> | <strong>PT</strong></p>

# Landing page com web chat

Uma página de exemplo em que o chat de um canal Web é o conteúdo principal: o visitante pergunta ao chat sobre o próprio chat. Guia: [Canal Web](../../docs/guide/web-channel.pt-BR.md).

| Arquivo | |
| --- | --- |
| [`index.html`](index.html) | a página; o código para adicionar no seu site está marcado no fim |
| [`assistant.md`](assistant.md) | instruções do assistente, boas-vindas e perguntas prontas que combinam com a página |

1. No painel, crie um assistant com as instruções de `assistant.md`.
2. **Channels → New channel → Web chat**, com esse assistant e os textos de `assistant.md`, e depois **Activate**.
3. Em **Access and limits → Allowed sites**, coloque o endereço de onde a página será servida, por exemplo `http://localhost:8000`.
4. Copie esta pasta e troque `<BASE_URL>` e `<CHANNEL_ID>` no fim do `index.html`.
5. Sirva por HTTP, de dentro da pasta: `python3 -m http.server 8000 --bind 127.0.0.1`
6. Abra `http://localhost:8000`.

**O chat não funciona:**
- Arquivo aberto do disco (`file://`): o servidor recusa. Sirva a página por HTTP.
- "Não está liberado para este site": o endereço no navegador precisa ser exatamente um dos sites permitidos (`localhost` e `127.0.0.1` são diferentes).
