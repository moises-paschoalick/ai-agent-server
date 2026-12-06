# Tasks

## 1. Base: segredo, modelo e armazenamento

- [x] 1.1 Cifragem do token com `AGENT_SECRETS_KEY` (design D7); verificar com testes: ida e volta, chave errada, id de canal trocado, valor malformado impede a subida e ausência da chave não impede
- [x] 1.2 `Channel`, `ChannelContact`, `ChannelMessage` e os stores em memória, com `data/channels.json` (design D3); verificar com um contrato de testes: `update_id` repetido, ordem da fila por contato, paginação e thread apagada
- [x] 1.3 `V4__channels.sql` e os stores PostgreSQL, ligados no `StoreConfiguration`; verificar que passam no mesmo contrato de testes de 1.2
- [x] 1.4 Documentar as variáveis novas em `application.properties` e `.env.example`, sem valores reais; verificar com o teste de contexto que os padrões sobem

## 2. Cliente do Telegram

- [x] 2.1 `TelegramClient` com os sete métodos e `TelegramException` (design D2); verificar com um servidor HTTP falso: sucesso, 401, 403, 409, 429 com `retry_after` e timeout
- [x] 2.2 Garantir que o token não vaza; verificar com teste que exceções e logs de cada falha não contêm o token

## 3. API de canais

- [x] 3.1 CRUD de `/channels`, com validação do token e do assistant; verificar com testes de controller para os cenários de "Cadastro de canal" e "Proteção do token do bot"
- [x] 3.2 `activate` e `deactivate`, com a confirmação de webhook (design D1); verificar com testes para os cenários de "Ativação do canal"
- [x] 3.3 Documentar as rotas em `docs/collection/generate.py` e regenerar; verificar que as `$ref` do `openapi.yaml` resolvem

## 4. Recebimento e execução

- [x] 4.1 Polling por canal, com gravação antes do `offset`, espera crescente e estado da conexão; verificar com testes para "Estado da conexão" e "Recebimento de mensagens"
- [x] 4.2 Acesso por grupo, com cache de 10 minutos; verificar com testes: participante, não participante, restrito que é membro, consulta negada e cache vencido
- [x] 4.3 `ChannelProcessor`: fila por contato, thread, run e `typing` (design D4); verificar com testes para "Thread do contato" e "Execução do assistant", usando o modelo falso
- [x] 4.4 Envio em partes, 429 e aviso de falha (design D5); verificar com testes para "Envio da resposta" e "Aviso quando não há resposta", incluindo emoji no limite da parte

## 5. Acompanhamento e ações

- [x] 5.1 `GET /channels/{id}/messages` com as três etapas e paginação; verificar com testes para "Acompanhamento das mensagens"
- [x] 5.2 `cancel` e `retry` (design D6); verificar com testes para todos os cenários de "Cancelar mensagem" e "Tentar de novo", inclusive a mensagem do usuário uma única vez na thread
- [x] 5.3 Retomada na subida, depois do `RunRecovery`; verificar com testes de restart no PostgreSQL: em fila, run interrompida, envio interrompido e queda antes de gravar o `run_id`
- [x] 5.4 Retenção diária; verificar com relógio falso que só as mensagens terminadas e vencidas são apagadas

## 6. Front

- [x] 6.1 Instalar `@xyflow/react` 13 e ajustar as camadas do `index.css` (design D8); verificar com `npm run build` e conferindo no navegador que o chat não mudou de aparência
- [x] 6.2 Tipos, chamadas em `services/api.ts` e mapeamento puro em `services/flow.ts`; verificar com Vitest: nós e ligações sem mensagem, em andamento, `rejected`, run `failed` e envio `failed`
- [x] 6.3 Tela **Channels** sob demanda, lista de canais, formulário e confirmações; verificar no navegador os cenários de "Tela de canais" e "Configuração de canal pelo front"
- [x] 6.4 Fluxo com os três nós e a configuração por etapa; verificar no navegador os cenários de "Fluxo visual do canal", inclusive pelo teclado
- [x] 6.5 Lista de mensagens, seleção no fluxo, cancelar, tentar de novo, resultado de tool e abrir a thread; verificar no navegador os cenários restantes de `web-frontend`
- [ ] 6.6 Documentar a tela em `frontend/README.md` e, no `README.md`, o passo a passo para criar um bot, exigir um grupo e migrar do Node-RED; verificar seguindo o passo a passo com um bot de teste

## 7. Verificação integrada

- [x] 7.1 Rodar `openspec validate telegram-channel --strict`, `cd backend && ./gradlew test` e `cd frontend && npm test && npm run typecheck && npm run build`; todos devem passar
- [x] 7.2 Rodar o E2E do Node-RED e confirmar que o `/v1` não mudou
- [ ] 7.3 Teste real com um bot de teste: resposta curta, resposta longa, duas mensagens seguidas, não participante do grupo, cancelamento, repetição e restart com mensagem em fila

## Workflow follow-up

- Arquivar com `/opsx:archive telegram-channel`, criando `telegram-channel` e atualizando `web-frontend` e `persistence`.
- Marcar a feature 019 como arquivada em `docs/features/check-list.md`.
