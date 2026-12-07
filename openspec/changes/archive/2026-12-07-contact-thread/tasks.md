# Tasks

## 1. Backend

- [x] 1.1 Nos dois stores de canal: listar contatos, obter os vínculos atuais, saber se a thread tem mensagens de outra pessoa e vincular só quando não há thread (design D2 a D4); verificar em `ChannelStoreContract`, em memória e PostgreSQL, com ordem, paginação, retenção e thread apagada
- [x] 1.2 Worker com o vínculo condicional (design D3); verificar com o `FakeTelegram`: troca durante a leitura de um arquivo, durante a run e entre criar a thread e vincular, sem thread vazia sobrando
- [x] 1.3 Rotas de contatos e regras de escolha; verificar com testes os cenários de "Lista de contatos do canal", "Escolha da thread do contato" e "Thread de outro contato", inclusive um PDF enviado por `/chat` e perguntado pelo canal
- [x] 1.4 `contact` em `GET /threads/summaries` (design D5); verificar com teste: thread de contato, thread comum e contato que mudou de thread
- [x] 1.5 Documentar em `README.md` e `docs/collection/generate.py` e regenerar; verificar que os `$ref` do `openapi.yaml` resolvem

## 2. Front

- [x] 2.1 Lista de contatos e escolha da thread em **2. Run** (design D6); verificar com Vitest as opções e o que é enviado ao salvar e, no navegador, os cenários de "Thread de cada contato na tela Channels"
- [x] 2.2 Marca do Telegram e nome do contato no menu e no cabeçalho; verificar no navegador com uma thread comum e uma de contato
- [x] 2.3 Reabrir a thread ao recarregar (design D7); verificar no navegador os cenários de "Thread reaberta ao recarregar" e o backend fora do ar
- [x] 2.4 Atualizar `frontend/README.md`; verificar contra o comportamento da tela

## 3. Verificação integrada

- [x] 3.1 Rodar `openspec validate contact-thread --strict`, `cd backend && ./gradlew test` e `cd frontend && npm test && npm run typecheck && npm run build`; todos devem passar
- [ ] 3.2 Teste real com um bot: enviar um PDF no playground, escolher essa thread para o contato, perguntar no Telegram, começar uma thread nova e confirmar que o contexto anterior não aparece

## Workflow follow-up

- Arquivar com `/opsx:archive contact-thread` e marcar a feature 022 em `docs/features/check-list.md`.
