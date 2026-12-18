## ADDED Requirements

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
