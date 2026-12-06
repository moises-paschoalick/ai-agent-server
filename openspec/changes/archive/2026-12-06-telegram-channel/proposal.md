# Proposal

## Why

Para um assistant atender no Telegram, hoje é preciso um Node-RED ao lado do Agent Server, só para receber a mensagem, criar a run, consultar o status e enviar a resposta. Quando algo falha, o estado fica espalhado entre o editor do Node-RED, uma planilha externa de usuários e as runs do servidor. O servidor já tem threads, runs e front. Falta receber e enviar as mensagens, e uma tela para acompanhar cada etapa.

## What Changes

- **Canal Telegram no backend:** um canal liga um bot do Telegram a um assistant. Com o canal ativo, o servidor cuida das três etapas:
  1. **Mensagem:** recebe o texto em chat privado, identifica o contato e confere o acesso.
  2. **Run:** usa a thread do contato (ou cria uma), grava a mensagem e executa o assistant.
  3. **Saída:** envia a resposta, dividida quando passa do limite do Telegram. Se a run não terminar `completed`, envia um aviso.
- **Contatos no próprio servidor:** o contato e a sua thread ficam no armazenamento do Agent Server, sem planilha externa.
- **Grupo exigido (opcional):** o canal pode atender só quem participa de um grupo do Telegram.
- **Uma mensagem por vez por contato:** mensagens seguidas do mesmo contato entram em fila, em vez de falhar por causa da run ativa.
- **Cancelar e tentar de novo:** cada mensagem pode ser cancelada ou repetida. Se só o envio falhou, repetir reenvia a resposta, sem nova chamada ao modelo.
- **API `/channels`:** cadastro, ativação, acompanhamento, cancelamento e repetição, com a mesma API key das outras rotas.
- **Tela Channels no front:** cada canal aparece como um fluxo visual, feito com React Flow, com os nós **1. Message**, **2. Run** e **3. Output**. Clicar em um nó abre a configuração da etapa. Escolher uma mensagem na lista mostra no fluxo por onde ela passou e onde parou.
- **Token do bot protegido:** é gravado cifrado e nunca volta pela API.

Fora desta change:
- outros canais (WhatsApp, e-mail);
- editor livre de fluxos: os três nós são fixos, e não é possível criar, ligar ou apagar nós;
- grupos, imagens, áudio, arquivos e botões do Telegram, inclusive o envio de imagens geradas pelo assistant;
- execução automática de tools do cliente: a tela permite informar o resultado à mão;
- webhook do Telegram e mais de uma réplica do backend;
- importação de usuários de bases externas;
- remoção dos exemplos e do E2E de Node-RED, que continuam valendo para quem usa o `/v1`.

## Capabilities

### New Capabilities

- `telegram-channel`: cadastro e ativação de canais, recebimento de mensagens, controle de acesso, execução do assistant, envio da resposta, acompanhamento, cancelamento e repetição.

### Modified Capabilities

- `web-frontend`: nova tela de canais, com o fluxo visual, a configuração e o acompanhamento das três etapas.
- `persistence`: onde ficam canais, contatos e mensagens de canal, e o que acontece com eles depois de um restart.

## Impact

- **Backend:** novo pacote `channels`, com rotas, serviço, worker, cliente do Telegram e stores em memória e PostgreSQL. Usa o `RunService` e o `ConversationStore` atuais, sem mudar o contrato do `/v1`.
- **Banco:** nova migração com as tabelas de canais, contatos e mensagens de canal.
- **Configuração:** `AGENT_SECRETS_KEY` (obrigatória só para usar canais), `AGENT_CHANNELS_RETENTION` e `AGENT_TELEGRAM_API_URL`.
- **Front:** nova tela e nova dependência `@xyflow/react` 13 (React Flow, licença MIT), carregada só quando a tela é aberta. O proxy `/api` não muda.
- **Rede:** o backend passa a fazer chamadas de saída para `api.telegram.org`. Nenhuma rota pública nova.
- **Dados pessoais:** o servidor passa a guardar id, nome e mensagens dos contatos do Telegram.
- **Migração:** um bot não pode ser atendido pelo Node-RED e pelo canal ao mesmo tempo. Ativar o canal de um bot com webhook exige confirmação.
