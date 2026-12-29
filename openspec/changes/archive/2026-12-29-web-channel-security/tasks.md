# Tasks

## 1. Backend

- [x] 1.1 `WebSettings` com `allowedOrigins`, `blockBots` e os três limites; validação em `ChannelService` e campos em `ChannelViews` (design D4)
- [x] 1.2 `WebChatGuard`: `Caller`, IP pelo `X-Forwarded-For` de proxy, sites permitidos e filtro de User-Agent (design D3, D4, D5)
- [x] 1.3 `WebChatLimiter` em janela deslizante, limpeza agendada, `RateLimitedException` e `Retry-After` no `ApiErrorAdvice`; `Retry-After` exposto no CORS (design D2)
- [x] 1.4 `WebChatService`: verificações em todas as rotas, limites em visitante e mensagem, token com data de emissão e TTL (design D1, D6)
- [x] 1.5 `agent.web-chat.*` em `application.properties` e `.env.example`; `X-Forwarded-Host` nos nginx e `xfwd` no Vite
- [x] 1.6 Rodar `WebChatGuardTest`, `WebChatLimiterTest`, `WebChannelTest` e `ChannelStoreContract`

## 1b. Token com renovação (revisão; ainda não implementado)

- [x] 1b.1 Token `visitorId|criadoEm|usadoEm`; validade por `token-ttl` (24 h) e `token-max-age` (7 dias); `agent.web-chat.token-max-age` em `application.properties` e `.env.example` (design D6)
- [x] 1b.2 `X-Visitor-Token` renovado nas respostas 2xx das rotas com token; header exposto no CORS
- [x] 1b.3 Widget: guardar o token novo de cada resposta
- [x] 1b.4 Testes: renovação mantém o visitante; 401 depois de 24 h sem uso, depois de 7 dias de vida e com token sem `usadoEm` (relógio controlado)
- [x] 1b.5 Documentação: tabela de situações do design D6 no guia

## 2. Widget e painel

- [x] 2.1 Widget: mensagens para 429 (com o tempo de espera) e 403, texto não enviado volta para a caixa
- [x] 2.2 Painel: seção "Access and limits" do canal Web; testes de `channelBody`
- [x] 2.3 Verificação: `tsc`, `vitest`, `vite build` e o widget no Chromium com uma API simulada que responde 429

## 3. Documentação

- [x] 3.1 `docs/guide/web-channel.pt-BR.md`: segurança e limites
- [x] 3.2 Sites: lista vazia recusa todos, menos a página do próprio servidor (design D4)
- [x] 3.3 IP pelo `AGENT_TRUSTED_PROXIES`, sem `AGENT_WEB_CHAT_PROXY_HOPS` (design D3)
- [x] 3.4 CHANGELOG, `docs/security.md` e referência da API
