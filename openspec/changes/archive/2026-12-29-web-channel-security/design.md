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

`X-Forwarded-For` só é lido quando a conexão vem de endereço privado, loopback, CGNAT (100.64/10) ou IPv6 local (fc00::/7). O IP é escolhido por `TrustedProxies`, a mesma classe e a mesma lista (`AGENT_TRUSTED_PROXIES`) da tela de login: da direita para a esquerda, o primeiro que não é um proxy confiável. Antes havia `AGENT_WEB_CHAT_PROXY_HOPS`, uma contagem de proxies, removida por ser uma segunda forma de dizer a mesma coisa.

## D4. Sites permitidos

`allowed_origins` aceita `scheme://host[:porta]` e `scheme://*.host` (subdomínios, não o domínio puro), normalizados em minúsculas, sem barra e sem porta padrão, até 20. O site da requisição vem do `Origin` ou, quando o navegador não o envia (GET do mesmo site), do `Referer`. Se o host do site é o host usado para chegar ao servidor (`X-Forwarded-Host` do nginx, ou `Host`), a requisição passa: é a página `/public/channels/{id}/chat`. Sem `Origin` nem `Referer`, recusa. Lista vazia recusa todos os outros sites: o chat gasta o modelo, então abrir para um site é uma escolha explícita. O CORS continua aberto em `/public/**`: a recusa é feita no servidor, com 403.

## D5. Só navegadores

User-Agent precisa começar com `Mozilla/` e não conter nomes de ferramentas, automação headless ou crawlers.

## D6. Token com validade e renovação

O token é a identidade do visitante: quando ele vence, o widget cria outro visitante e a conversa recomeça numa thread nova. O prazo equilibra duas coisas: não perder o histórico de quem volta, e não deixar valer por muito tempo um token roubado do `localStorage` (por um script do site ou por uma extensão do navegador). O banco não guarda o token: quem prova a identidade é a cifra AES-GCM com a chave de segredos, amarrada ao canal (`web:{canal}`).

Conteúdo cifrado: `visitorId|criadoEm|usadoEm` (segundos).

- **Validade**: recusa com 401 se `agora - usadoEm > token-ttl` (padrão 24 h) ou `agora - criadoEm > token-max-age` (padrão 7 dias).
- **Renovação**: toda resposta 2xx das rotas com token (`GET/POST /messages`, `GET /messages/{id}`) traz `X-Visitor-Token` com o mesmo `visitorId` e `criadoEm` e `usadoEm = agora`. O header é exposto no CORS (`Access-Control-Expose-Headers`). O widget troca o token guardado sempre que recebe um novo. O polling de 1 segundo também renova, então uma conversa aberta nunca vence.
- **Compatibilidade**: tokens da primeira versão (`visitorId` sem `|`) e da segunda (`visitorId|emitidoEm`) respondem 401, e o widget já cria outro visitante quando recebe 401.
- **Revogação**: não há revogação de um visitante só. Trocar a chave de segredos invalida todos os tokens de visitante e também os tokens dos bots do Telegram.

| Situação | Resultado |
|---|---|
| Visitante conversando | Token renovado a cada resposta, nunca vence |
| Volta no dia seguinte (menos de 24 h desde a última resposta) | Continua a conversa |
| Volta depois de 2 dias | 401, nova conversa |
| Conversa todo dia por 8 dias | No 8º dia, 401 pelo `token-max-age` |
| Token copiado do `localStorage` e não usado | Morre 24 h depois do último uso do visitante |
