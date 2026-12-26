# Tasks

## 1. Modelo e armazenamento

- [x] 1.1 `ChannelType` e `WebSettings`; `Channel` com `type` e `web` (nulos viram `TELEGRAM` e `WebSettings.EMPTY`) (design D1)
- [x] 1.2 Migração `V8__web_channels.sql` (era V7 antes da atualização com a main) (`bot_id` nulo) e `PostgresChannelStore` gravando `null` em canais Web (design D1)
- [ ] 1.3 Testes: `ChannelStoreContract` com dois canais Web e leitura de canal antigo sem `type` (escrito em `webChannelsHaveNoBotAndDoNotConflict`; falta rodar)

## 2. Serviço e processador

- [x] 2.1 `ChannelService`: criar/editar canal Web (sem token, validação de `starter_prompts`, tipo imutável), ativar sem Telegram (design D1, D2)
- [x] 2.2 `ChannelConnections`/`ChannelStartup`: long polling só para Telegram; estado `connected` para Web ativo (design D2)
- [x] 2.3 `ChannelProcessor`: sem token/grupo/"digitando" no Web, `additional_instructions` com `quick_replies`, saída sem envio (design D2, D4)
- [ ] 2.4 Testes do processador: pergunta respondida termina `sent`; run falha termina `notice_sent` (escritos em `WebChannelTest`; falta rodar)

## 3. API pública

- [x] 3.1 `WebReply.parse` (bloco `options`) (design D4)
- [x] 3.2 `WebChatService` e `WebChatController` em `/public/channels/{id}`, com token do visitante pelo `SecretCipher` (design D3)
- [x] 3.3 `SecurityConfig`: `/public/**` aberto, CORS para `/public/**` (design D3)
- [ ] 3.4 Testes unitários de `WebReply` (escritos em `WebReplyTest`; falta rodar)
- [ ] 3.5 Testes de controller: 404 para canal Telegram, 401 com token de outro canal, 409 com mensagem em andamento e canal inativo (escritos em `WebChannelTest`, menos o 404 de canal Telegram; falta rodar)

## 4. Widget e painel

- [x] 4.1 `static/public/web-chat.js` (flutuante e página) e a página `GET /public/channels/{id}/chat` (design D5)
- [x] 4.2 nginx da imagem única e do frontend: `/public/` sem basic auth, direto ao backend
- [x] 4.3 Painel: tipo no "New channel", campos do Web no editor, snippet de embed e link da página, sem quebrar canais Telegram
- [x] 4.4 Documentação: `docs/guide/web-channel.pt-BR.md`

## 5. Verificação

- [x] 5.1 Frontend: `tsc --noEmit`, `vitest run` (119 testes) e `vite build`
- [x] 5.2 Widget: conferido no Chromium contra uma API simulada (flutuante, página, frases prontas, "digitando", markdown e menu de opções)
- [ ] 5.3 Backend: `./gradlew test` (não rodou no ambiente da implementação, sem acesso ao Maven Central)
