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
O sistema SHALL atender o chat público só quando o `Origin` (ou o `Referer`, sem `Origin`) for um dos sites da lista, aceitando `https://*.site` para subdomínios, ou o próprio servidor. Os demais recebem 403. Com a lista vazia, o padrão, só a página do próprio servidor é atendida.

#### Scenario: Outro site
- **WHEN** uma página de `https://outro.example` chama o chat de um canal que só permite `https://loja.example`
- **THEN** a resposta é 403

#### Scenario: Canal novo, sem sites
- **WHEN** um site qualquer chama o chat de um canal com `allowed_origins` vazio
- **THEN** a resposta é 403

#### Scenario: Página do próprio servidor
- **WHEN** o visitante usa `/public/channels/{id}/chat`
- **THEN** o chat funciona, mesmo que o servidor não esteja na lista

#### Scenario: Origem inválida
- **WHEN** o cliente salva `allowed_origins` com caminho ou sem esquema
- **THEN** a resposta é 400 e cita `allowed_origins`

### Requirement: IP do visitante atrás de proxies
O sistema SHALL ler o IP do visitante de `X-Forwarded-For` só quando a conexão vem de um endereço privado, ignorando da direita para a esquerda os proxies de `AGENT_TRUSTED_PROXIES`. O que o próprio visitante escreveu no cabeçalho não vale.

#### Scenario: IP inventado
- **WHEN** chega `X-Forwarded-For: 6.6.6.6, 198.51.100.7` pelo nginx da imagem
- **THEN** os limites contam para `198.51.100.7`

### Requirement: Só navegadores
Com `block_bots` ligado, o sistema SHALL recusar com 403 requisições sem User-Agent de navegador, como `curl`, bibliotecas HTTP, automação headless e crawlers.

#### Scenario: curl
- **WHEN** `curl` chama o chat de um canal com `block_bots`
- **THEN** a resposta é 403

### Requirement: Validade e renovação do token do visitante
O token do visitante SHALL vencer `AGENT_WEB_CHAT_TOKEN_TTL` (padrão 24 horas) depois do último uso e `AGENT_WEB_CHAT_TOKEN_MAX_AGE` (padrão 7 dias) depois da criação do visitante. Toda resposta de sucesso das rotas com token SHALL trazer um token renovado no header `X-Visitor-Token`, com o mesmo visitante, e o widget SHALL guardar o token novo. Token vencido, sem as datas ou de outro canal responde 401.

#### Scenario: Conversa em andamento
- **WHEN** o visitante envia uma mensagem e acompanha a resposta
- **THEN** cada resposta traz `X-Visitor-Token` renovado, e o visitante continua o mesmo

#### Scenario: Token sem uso há mais de 24 horas
- **WHEN** o visitante usa um token cujo último uso foi há mais de 24 horas
- **THEN** a resposta é 401 e o widget começa outra conversa

#### Scenario: Visitante com mais de 7 dias
- **WHEN** o visitante usa todo dia um token de um visitante criado há mais de 7 dias
- **THEN** a resposta é 401, mesmo com uso recente

#### Scenario: Token da versão anterior
- **WHEN** chega um token sem a data do último uso
- **THEN** a resposta é 401
