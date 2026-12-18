# Design

## D1. Onde fica cada verificação

`WebChatController` monta um `Caller` (`WebChatGuard.caller`) com IP, `Origin`, `Referer`, `User-Agent` e host. `WebChatService` chama `WebChatGuard.check` em todas as rotas, exceto a página HTML, e `WebChatLimiter` em `POST /visitors` e `POST /messages`. A ordem em `POST /messages` é: canal e site → token → canal ativo e texto → mensagem pendente → rate limit, então erros do visitante não gastam cota.

## D2. Rate limit

`WebChatLimiter` guarda, por chave, os instantes das requisições aceitas (`ArrayDeque<Long>`) e recusa quando a janela está cheia, com `Retry-After` = quando o mais antigo sai da janela. As regras de uma requisição são conferidas juntas e só contam quando todas passam. Chaves:

| Chave | Janela | Padrão |
|---|---|---|
| `ip:{canal}:{ip}` | 1 min | 10 |
| `visitor:{canal}:{visitante}` | 1 h | 30 |
| `channel:{canal}` | 1 dia | 1000 |
| `visitors:{canal}:{ip}` | 1 h | 20 |

Uma tarefa a cada 5 minutos remove janelas vazias. Fica em memória: o Agent Server roda em uma instância; com várias, cada uma contaria a sua parte.

## D3. IP do cliente

`X-Forwarded-For` só é lido quando a conexão vem de endereço privado, loopback, CGNAT (100.64/10) ou IPv6 local (fc00::/7). Cada proxy acrescenta quem o chamou no fim, então o cliente está a `proxy-hops` posições do fim; o que vem antes pode ser inventado pelo cliente. Padrão 1 (nginx da imagem); na Railway, 2.

## D4. Sites permitidos

`allowed_origins` aceita `scheme://host[:porta]` e `scheme://*.host` (subdomínios, não o domínio puro), normalizados em minúsculas, sem barra e sem porta padrão, até 20. O site da requisição vem do `Origin` ou, quando o navegador não o envia (GET do mesmo site), do `Referer`. Se o host do site é o host usado para chegar ao servidor (`X-Forwarded-Host` do nginx, ou `Host`), a requisição passa: é a página `/public/channels/{id}/chat`. Sem `Origin` nem `Referer`, recusa. O CORS continua aberto em `/public/**`: a recusa é feita no servidor, com 403.

## D5. Só navegadores

User-Agent precisa começar com `Mozilla/` e não conter nomes de ferramentas, automação headless ou crawlers.

## D6. Token com validade

Conteúdo cifrado: `visitorId|emitidoEm`. Token sem `|` (primeira versão) ou mais velho que `token-ttl` responde 401; o widget já cria outro visitante quando recebe 401.
