# Segurança do canal Web: rate limit, sites permitidos e filtro de navegador

## Por quê

O canal Web aceita mensagens de qualquer pessoa, e cada mensagem é uma chamada paga ao modelo. Hoje o único freio é uma mensagem pendente por visitante: um script cria visitantes sem limite e mantém o modelo ocupado o dia todo, e qualquer site pode embutir o chat.

## O que muda

- **Rate limit** em janela deslizante, em memória: mensagens por IP por minuto, por visitante por hora e por canal por dia, e visitantes novos por IP por hora. Acima do limite, `429` com `Retry-After`; uma requisição recusada não consome a cota.
- **Limites por canal**: `messages_per_minute_per_ip`, `messages_per_hour_per_visitor` e `messages_per_day` (nulo = padrão do servidor, `AGENT_WEB_CHAT_*`).
- **Sites permitidos** (`allowed_origins`): o servidor confere `Origin` (ou `Referer`) e responde `403` para outros sites. A página do próprio servidor sempre passa.
- **Só navegadores** (`block_bots`): recusa User-Agent vazio, de ferramentas (`curl`, `python-requests`...) e de crawlers.
- **Validade do token do visitante**: o token leva a data de emissão e expira em `AGENT_WEB_CHAT_TOKEN_TTL` (30 dias); o widget começa outra conversa.
- **IP do cliente** pelo `X-Forwarded-For`, lido só de proxy (endereço privado), pulando `AGENT_WEB_CHAT_PROXY_HOPS` proxies a partir do fim.
- Widget: mensagens para 429 e 403, devolvendo o texto não enviado à caixa.
- Painel: seção "Access and limits" no canal Web.

## Fora do escopo

- Limite compartilhado entre várias instâncias (Redis ou Postgres).
- CAPTCHA (Turnstile) e teto por custo em dinheiro.
- Troca do polling por SSE (próxima change).

## Avisos

`Origin` e `User-Agent` só barram navegadores e scripts preguiçosos: um script fora do navegador manda o que quiser. A proteção do orçamento é o rate limit, principalmente o teto diário do canal.
