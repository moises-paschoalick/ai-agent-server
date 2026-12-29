# Segurança do canal Web: rate limit, sites permitidos e filtro de navegador

## Por quê

O canal Web aceita mensagens de qualquer pessoa, e cada mensagem é uma chamada paga ao modelo. Hoje o único freio é uma mensagem pendente por visitante: um script cria visitantes sem limite e mantém o modelo ocupado o dia todo, e qualquer site pode embutir o chat.

## O que muda

- **Rate limit** em janela deslizante, em memória: mensagens por IP por minuto, por visitante por hora e por canal por dia, e visitantes novos por IP por hora. Acima do limite, `429` com `Retry-After`; uma requisição recusada não consome a cota.
- **Limites por canal**: `messages_per_minute_per_ip`, `messages_per_hour_per_visitor` e `messages_per_day` (nulo = padrão do servidor, `AGENT_WEB_CHAT_*`).
- **Sites permitidos** (`allowed_origins`): o servidor confere `Origin` (ou `Referer`) e responde `403` para outros sites. A página do próprio servidor sempre passa.
- **Só navegadores** (`block_bots`): recusa User-Agent vazio, de ferramentas (`curl`, `python-requests`...) e de crawlers.
- **Validade do token do visitante, com renovação**: o token leva quando o visitante foi criado e quando foi usado pela última vez. Ele vence 24 horas depois do último uso (`AGENT_WEB_CHAT_TOKEN_TTL`) e, mesmo em uso, 7 dias depois da criação (`AGENT_WEB_CHAT_TOKEN_MAX_AGE`). Cada resposta do chat traz um token renovado no header `X-Visitor-Token`, com o mesmo visitante, e o widget troca o que guardou. Quem está conversando não percebe; um token esquecido ou roubado morre em um dia sem uso.
  - A primeira implementação desta change usou um prazo fixo de 30 dias desde a emissão. Foi revisto porque um token roubado do `localStorage` valeria 30 dias mesmo sem a pessoa voltar.
- **IP do cliente** pelo `X-Forwarded-For`, lido só de proxy (endereço privado), escolhido por `AGENT_TRUSTED_PROXIES`, a lista da tela de login.
- Widget: mensagens para 429 e 403, devolvendo o texto não enviado à caixa.
- Painel: seção "Access and limits" no canal Web.

## Fora do escopo

- Limite compartilhado entre várias instâncias (Redis ou Postgres).
- CAPTCHA (Turnstile) e teto por custo em dinheiro.
- Revogar um visitante específico (exigiria guardar estado, como `revoked_at` em `channel_contacts`). Hoje só é possível invalidar todos os tokens trocando a chave de segredos.
- Troca do polling por SSE (próxima change).

## Changes seguintes, na ordem combinada

1. `whatsapp-channel`: canal do WhatsApp só com texto.
2. Mídia no WhatsApp.
3. `web-whatsapp-handoff`: passagem da conversa do chat Web para o WhatsApp, com código de uso único.
4. SSE no lugar do polling de 1 segundo do widget.

## Avisos

`Origin` e `User-Agent` só barram navegadores e scripts preguiçosos: um script fora do navegador manda o que quiser. A proteção do orçamento é o rate limit, principalmente o teto diário do canal.
