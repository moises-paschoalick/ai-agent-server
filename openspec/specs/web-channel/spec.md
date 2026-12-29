# web-channel Specification

## Purpose

Chat público de um canal, para um site ou numa página própria, respondido por um assistant sem expor a chave da API: quem pode usar, os limites, o visitante e o widget.

## Requirements

### Requirement: Canal do tipo web
O sistema SHALL aceitar `type: "web"` em `POST /channels`. Um canal Web exige nome e `assistant_id`, não aceita `bot_token` e guarda `welcome_text`, `starter_prompts` (até 6, cada uma com até 120 caracteres) e `quick_replies` (desligado por padrão). A resposta de `/channels` traz `type` em todos os canais e `bot` nulo nos canais Web. O tipo não muda depois de criado.

#### Scenario: Criar canal web
- **WHEN** o cliente envia `POST /channels` com `type: "web"`, nome e um assistant existente
- **THEN** a resposta traz o canal com id `chn_...`, `type: "web"`, `bot: null` e o estado `inactive`

#### Scenario: Token em canal web
- **WHEN** o cliente envia `bot_token` para um canal Web
- **THEN** a resposta é 400 e cita `bot_token`

#### Scenario: Frases prontas demais
- **WHEN** o cliente envia 7 frases em `starter_prompts`
- **THEN** a resposta é 400 e cita `starter_prompts`

#### Scenario: Ativar canal web
- **WHEN** o cliente ativa um canal Web
- **THEN** o canal fica ativo com a conexão `connected`, sem chamar o Telegram

### Requirement: Chat público sem API key
O sistema SHALL atender em `/public/channels/{id}` sem `Authorization`: a configuração do chat, a criação de visitante, o envio de mensagem, o estado de uma mensagem e o histórico. Rotas de mensagem exigem o header `X-Visitor-Token` devolvido na criação do visitante, válido só para aquele canal. Canais que não existem ou não são Web respondem 404.

#### Scenario: Configuração do chat
- **WHEN** um navegador envia `GET /public/channels/{id}` de um canal Web
- **THEN** a resposta traz nome, boas-vindas, frases prontas, `quick_replies` e `active`, e não traz o `assistant_id`

#### Scenario: Canal do Telegram pela rota pública
- **WHEN** um navegador envia `GET /public/channels/{id}` de um canal do Telegram
- **THEN** a resposta é 404

#### Scenario: Token de outro canal
- **WHEN** o visitante envia uma mensagem com o token criado em outro canal
- **THEN** a resposta é 401 e nada é gravado

### Requirement: Mensagens do visitante
Cada visitante SHALL ser um contato do canal, com a sua thread. A mensagem enviada passa pelas etapas mensagem, run e saída e aparece em `GET /channels/{id}/messages`. O visitante tem no máximo uma mensagem em andamento; o texto tem de 1 a 4000 caracteres; o canal precisa estar ativo.

#### Scenario: Pergunta respondida
- **WHEN** o visitante envia uma pergunta e a run termina
- **THEN** `GET /public/channels/{id}/messages/{messageId}` responde `answered` com o texto da resposta, e a mensagem termina com a saída `sent`

#### Scenario: Run falhou
- **WHEN** a run da mensagem falha ou é cancelada
- **THEN** o estado é `failed` com o texto de falha do canal

#### Scenario: Segunda mensagem em andamento
- **WHEN** o visitante envia uma mensagem enquanto a anterior não terminou
- **THEN** a resposta é 409 e a mensagem não é gravada

#### Scenario: Canal inativo
- **WHEN** o visitante envia uma mensagem para um canal inativo
- **THEN** a resposta é 409

#### Scenario: Histórico ao voltar
- **WHEN** o visitante recarrega a página
- **THEN** `GET /public/channels/{id}/messages` devolve as perguntas e respostas visíveis da sua thread, em ordem

### Requirement: Menu de opções
Com `quick_replies` ligado, o sistema SHALL instruir o assistant a terminar a resposta, quando fizer sentido, com um bloco ` ```options ` de uma opção por linha. A API pública devolve o texto sem o bloco e as opções em `options` (até 6). Uma resposta sem o bloco tem `options` vazio.

#### Scenario: Resposta com opções
- **WHEN** a resposta termina com um bloco `options` de três linhas
- **THEN** o estado traz o texto sem o bloco e `options` com as três opções

#### Scenario: Opções desligadas
- **WHEN** `quick_replies` está desligado
- **THEN** a run não recebe instruções adicionais do canal

### Requirement: Widget embutível
O sistema SHALL servir `/public/web-chat.js`, que abre um chat flutuante num site qualquer a partir de `data-channel`, e a página `/public/channels/{id}/chat` com o chat em tela cheia. O widget mostra as boas-vindas e as frases prontas antes da primeira mensagem, renderiza markdown sem executar HTML da resposta e mostra o menu de opções da última resposta.

#### Scenario: Embed num site
- **WHEN** um site inclui o script com `data-channel` de um canal Web ativo
- **THEN** aparece o botão do chat, e a conversa funciona sem API key

#### Scenario: HTML na resposta
- **WHEN** a resposta do assistant contém `<script>`
- **THEN** o widget mostra o texto, sem executá-lo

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
