# Proposal

## Why

Cada contato do Telegram tem uma thread, mas ela é escolhida pelo sistema e não pode ser trocada. Quem prepara uma conversa no playground, por exemplo enviando um PDF, não consegue fazer o contato continuar nela. Além disso, ao recarregar a página o playground esquece a thread aberta, e a próxima mensagem vai para uma conversa nova sem que a pessoa perceba.

## What Changes

- **Thread do contato:** na etapa **2. Run**, escolher a thread de cada contato entre as existentes ou começar uma nova. Sem escolha, tudo continua como hoje: a primeira mensagem cria a thread, e as seguintes a reutilizam.
- **Proteção entre contatos:** uma thread usada por outro contato não pode ser escolhida.
- **API:** rotas para listar os contatos de um canal e trocar a thread de um deles.
- **Menu de threads:** as threads em uso por um contato mostram o nome dele e a marca do Telegram.
- **Playground:** ao recarregar a página, a última thread aberta volta.

**Fora do escopo:** uma thread única para todos os contatos do canal; uma thread nova a cada mensagem; comando no Telegram para o próprio contato começar outra conversa; copiar mensagens entre threads; arquivos ligados ao assistant, válidos em todas as conversas.

## Capabilities

### New Capabilities

Nenhuma.

### Modified Capabilities
- `telegram-channel`: listar os contatos e trocar a thread de cada um.
- `sync-api`: o resumo da thread informa o contato que a usa.
- `web-frontend`: escolha da thread em **2. Run**, marca do Telegram no menu e thread reaberta ao recarregar.

## Impact

- **Backend:** `channels` (rotas, regras e os dois stores) e o resumo das threads.
- **Front:** `ChannelEditor`, `ThreadMenu`, `App` e os serviços de API.
- **API:** duas rotas novas em `/channels` e um campo novo em `GET /threads/summaries`. Nada é removido.
- **Banco:** sem migração. O vínculo entre contato e thread já existe.
- **Privacidade:** quem escolhe a thread decide o que o bot pode contar ao contato, porque o assistant responde com todo o histórico dela.
