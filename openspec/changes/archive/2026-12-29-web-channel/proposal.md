# Canal Web: chat público para tirar dúvidas

## Por quê

Hoje um assistant só atende pessoas de fora pelo Telegram. Para usar o Agent Server como atendimento num site (dúvidas de clientes, FAQ, suporte de primeiro nível) é preciso escrever um front e um backend intermediário que guarde a chave da API. O canal Web resolve isso no próprio servidor: um `<script>` colado no site abre um chat flutuante, e uma página pública serve de link direto.

## O que muda

- Canais ganham o campo `type`: `telegram` (padrão, como hoje) ou `web`. Um canal Web não tem bot, token, grupo exigido, mídia nem "digitando".
- Configuração própria do canal Web: texto de boas-vindas, **frases prontas iniciais** (até 6 botões mostrados antes da primeira mensagem) e **menu de opções** (generative UI: o assistant pode terminar a resposta com opções clicáveis).
- API pública sem API key em `/public/channels/{id}`: configuração do chat, criação do visitante (token assinado), envio de mensagem, acompanhamento da resposta e histórico.
- Cada visitante é um contato do canal com a sua thread; as mensagens passam pelas mesmas três etapas (mensagem, run, saída) e aparecem no painel como as do Telegram (cancelar e tentar de novo funcionam).
- Widget em JavaScript puro servido pelo backend (`/public/web-chat.js`), embutível em qualquer site, e página pública `/public/channels/{id}/chat`.
- Painel: escolher o tipo ao criar o canal, editar os campos do Web e copiar o snippet de embed.
- Migração `V7`: `channels.bot_id` passa a aceitar nulo.

## Fora do escopo

- Upload de imagem, áudio ou PDF pelo visitante.
- Lista de origens permitidas (CORS restrito) e rate limit por IP; nesta versão, cada visitante tem no máximo uma mensagem em andamento e o texto é limitado a 4000 caracteres.
- Resposta em streaming (o widget consulta o estado a cada segundo).

## Impacto

- Backend: `channels` (modelo, serviço, processador, novo `WebChatController`), `persistence` (migração e `PostgresChannelStore`), `security` (rotas `/public/**` abertas e CORS).
- Frontend: `ChannelEditor`, `ChannelsView`, `ChannelFlow`, `types.ts`, `services/flow.ts`.
- nginx (imagem única e frontend): `/public/` vai para o backend sem basic auth.
- Specs: nova `web-channel`; delta em `api-auth` e `persistence`.
