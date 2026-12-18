## ADDED Requirements

### Requirement: Rate limit do chat público
O sistema SHALL limitar, por canal Web, as mensagens por IP por minuto, por visitante por hora e do canal por dia, e os visitantes novos por IP por hora, com padrões configuráveis (`AGENT_WEB_CHAT_*`) e limites de mensagem próprios por canal. Acima de um limite a resposta é 429 com `Retry-After` em segundos, e a requisição recusada não conta nas janelas.

#### Scenario: Visitante passou do limite por hora
- **WHEN** o canal tem `messages_per_hour_per_visitor: 1` e o visitante envia a segunda mensagem na mesma hora
- **THEN** a resposta é 429, com `Retry-After` e o código `rate_limit_exceeded`

#### Scenario: Teto do dia
- **WHEN** o canal atinge `messages_per_day`
- **THEN** toda mensagem nova do canal recebe 429 até a janela de 24 h liberar

#### Scenario: Limite inválido
- **WHEN** o cliente salva um limite zero, negativo ou não inteiro
- **THEN** a resposta é 400 e cita o campo

### Requirement: Sites permitidos
Com `allowed_origins` preenchido, o sistema SHALL atender o chat público só quando o `Origin` (ou o `Referer`, sem `Origin`) for um dos sites da lista, aceitando `https://*.site` para subdomínios, ou o próprio servidor. Os demais recebem 403.

#### Scenario: Outro site
- **WHEN** uma página de `https://outro.example` chama o chat de um canal que só permite `https://loja.example`
- **THEN** a resposta é 403

#### Scenario: Página do próprio servidor
- **WHEN** o visitante usa `/public/channels/{id}/chat`
- **THEN** o chat funciona, mesmo que o servidor não esteja na lista

#### Scenario: Origem inválida
- **WHEN** o cliente salva `allowed_origins` com caminho ou sem esquema
- **THEN** a resposta é 400 e cita `allowed_origins`

### Requirement: Só navegadores
Com `block_bots` ligado, o sistema SHALL recusar com 403 requisições sem User-Agent de navegador, como `curl`, bibliotecas HTTP, automação headless e crawlers.

#### Scenario: curl
- **WHEN** `curl` chama o chat de um canal com `block_bots`
- **THEN** a resposta é 403

### Requirement: Validade do token do visitante
O token do visitante SHALL expirar depois de `AGENT_WEB_CHAT_TOKEN_TTL`; um token vencido ou sem data de emissão responde 401.

#### Scenario: Token vencido
- **WHEN** o visitante usa um token emitido há mais tempo que o TTL
- **THEN** a resposta é 401 e o widget começa outra conversa
