# Design

## Context

A motivação está em proposal.md, na seção Why. O que já existe e molda a solução:

- **Runs:** `RunService.create` grava `additionalMessages` e a run sob o mesmo lock da thread, e recusa quando há run ativa (`ActiveRunException`). `RunWorker` executa em thread virtual. Não há evento de término: quem quer saber o resultado consulta a run.
- **Restart:** com `postgres`, `RunRecovery` fecha as runs interrompidas antes de o servidor web aceitar requisições.
- **Instância única:** `ThreadLocks` e as flags de cancelamento são locais ao processo.
- **Armazenamento:** `StoreConfiguration` escolhe entre memória e PostgreSQL. As tabelas guardam o objeto em `body` e têm coluna própria só para o que é filtrado. As migrações vão até a V3.
- **Segurança:** toda rota pede API key, exceto `GET /health`. No deploy, o backend pode estar só na rede privada, e o front pode ter basic auth.
- **Front:** React 19, Tailwind 4 e Vite, sem roteador. `App.tsx` guarda o estado do chat.

## Goals / Non-Goals

**Goals:**
- Nenhuma mensagem aceita fica sem resposta ou aviso, salvo falha do próprio Telegram, que fica visível na tela.
- Reusar runs e threads como estão.
- Deixar o cliente do Telegram isolado, para que outro canal possa usar o mesmo processamento.

**Non-Goals:**
- Uma abstração genérica de canais antes de existir o segundo.
- Entrega exatamente uma vez no envio: a API do Telegram não oferece isso (D5).

## Decisions

### D1. Long polling, e não webhook

Cada canal ativo tem uma thread virtual em `getUpdates`, com espera longa e `allowed_updates: ["message"]`. Só faz chamadas de saída, então funciona com o backend em rede privada e no ambiente local.

A ordem é gravar a mensagem e só depois avançar o `offset`, que confirma o recebimento. Se o processo cair entre os dois passos, o Telegram entrega de novo, e a chave única (`channel_id`, `bot_id`, `update_id`) descarta a repetição. O bot entra na chave porque o token do canal pode ser trocado.

O `offset` não é gravado e volta a vazio depois de uma resposta sem mensagens, para não depender de os ids do Telegram serem sempre crescentes.

`getUpdates` e webhook são mutuamente exclusivos. Por isso a ativação consulta `getWebhookInfo` e só chama `deleteWebhook` (sem `drop_pending_updates`) com a confirmação do usuário. Isso evita desligar sem querer uma integração que já usa o bot.

Alternativa: webhook. Exigiria rota pública sem API key, exceção no basic auth do proxy e URL HTTPS conhecida pelo servidor.

### D2. Cliente HTTP próprio e pequeno

`channels.telegram.TelegramClient`, sobre o `java.net.http.HttpClient`, com sete métodos: `getMe`, `getWebhookInfo`, `deleteWebhook`, `getUpdates`, `getChatMember`, `sendChatAction` e `sendMessage`.

O token faz parte da URL da API. Por isso, as falhas viram `TelegramException(código, descrição, retryAfter)`, sem URL nem causa original, como o `ModelListHttp` já faz com as chaves dos provedores. `AGENT_TELEGRAM_API_URL` troca o endereço nos testes.

Alternativa: uma biblioteca Java de bots. Descartada: traz centenas de métodos para usar sete e menos controle sobre o que vai para o log.

### D3. Modelo de dados

| Objeto | Campos principais |
| --- | --- |
| `Channel` (`chn_`) | nome, id e usuário do bot, token cifrado, `assistant_id`, grupo exigido, textos de recusa e falha, ativo |
| `ChannelContact` | canal, id no Telegram, nome, `thread_id` |
| `ChannelMessage` (`chm_`) | canal, contato, `update_id`, texto, `thread_id`, `run_id`, estado de cada etapa, partes já enviadas, horários |

Estados gravados em `ChannelMessage`:
- **Etapa 1:** `queued`, `accepted`, `rejected`, `failed` ou `cancelled`.
- **Etapa 2:** o status da run, lido do `RunStore` enquanto ela está ativa e copiado para a mensagem quando termina.
- **Etapa 3:** `pending`, `sending`, `sent`, `notice_sent` ou `failed`.

O estado da conexão (`connected`, `error`...) fica só em memória, porque descreve o processo atual.

A migração `V4__channels.sql` cria as três tabelas. `channel_messages.thread_id` tem `ON DELETE CASCADE`, e `channel_contacts.thread_id` tem `ON DELETE SET NULL`. O store em memória reproduz isso conferindo se a thread existe. Com `memory`, os canais ficam em `data/channels.json`, por `AtomicJsonFile`.

### D4. Um worker por contato, que consulta a run

`ChannelProcessor` mantém no máximo um worker (thread virtual) por contato. Ele pega a mensagem mais antiga não terminada e faz:

1. Confere o grupo. Só a participação confirmada fica em cache (10 minutos por contato): quem acabou de entrar é atendido na hora.
2. Garante a thread e cria a run com `RunService.create`. A mensagem do usuário vai em `additionalMessages`, então mensagem e run são gravadas sob o mesmo lock. O `metadata` da run leva o id da mensagem de canal.
3. Consulta a run a cada segundo e reenvia `typing` a cada 4 segundos enquanto ela está `queued` ou `in_progress`.
4. Envia a resposta ou o aviso.

`ActiveRunException` significa que outro cliente usa a thread: o worker espera e tenta de novo, até 10 minutos, e depois trata como falha.

O `metadata` resolve a queda entre criar a run e gravar o `run_id`: antes de criar uma run, o worker procura na thread uma run com aquele id de mensagem e o número da tentativa. O id da mensagem do usuário é gerado antes, para o texto nunca entrar duas vezes na thread.

Alternativa: publicar um evento quando a run termina. Mudaria o `RunWorker`, e a consulta local por segundo custa pouco.

### D5. Envio: preferir falha visível a resposta duplicada

Antes de enviar, o worker grava `sending`. Depois de cada parte, grava quantas já foram.

- **429:** espera `retry_after` e tenta de novo, até 3 vezes. O Telegram recusou, então não há risco de duplicar.
- **Timeout ou queda da conexão:** não dá para saber se a mensagem chegou. A etapa vira `failed`, e o operador decide se tenta de novo.
- **Restart com `sending`:** mesmo tratamento.

O texto é dividido em partes de até 4096 caracteres, de preferência em quebra de linha, sem partir pares substitutos (emojis). 

O Markdown da resposta é lido com o `commonmark-java` e enviado como texto mais `entities` (posições de negrito, itálico, código, links, citações), e não com `parse_mode`: assim, Markdown inválido gerado pelo modelo vira só texto, sem recusa do Telegram. Ao dividir, a formatação cortada continua na parte seguinte. Se ainda assim o Telegram responder 400, a parte vai sem formatação.

### D6. Tentar de novo

- **Etapa 3 `failed` com run `completed`:** reenvia a partir da primeira parte não enviada. O texto vem da mensagem do assistente com aquele `run_id`.
- **Run não concluída:** cria outra run na mesma thread. A mensagem do usuário só vai em `additionalMessages` se ainda não estiver na thread. Como a nova run responde ao fim da thread, só vale para a última mensagem do contato; nas outras, 409.

### D7. Token cifrado com AES-GCM

`AGENT_SECRETS_KEY` tem 32 bytes em base64 (`openssl rand -base64 32`). Cada token é cifrado com um nonce aleatório, e o id do canal entra como dado autenticado. Um valor malformado impede a subida; sem valor, só os canais ficam indisponíveis.

Alternativa: token em variável de ambiente por canal. Impediria cadastrar bots pela tela.

### D8. React Flow no front

`@xyflow/react` 13, com React Flow controlado pela tela:

- **Nó próprio** em `nodeTypes`, um só componente para as três etapas, com os componentes visuais do projeto. O nó inteiro é um `<button>`, que recebe clique, Tab, Enter e Espaço sem código próprio.
- **Estrutura fixa:** `nodesDraggable={false}`, `nodesConnectable={false}`, `elementsSelectable={false}` e `deleteKeyCode={null}`. `nodesFocusable` fica desligado, porque o foco é do botão, e o botão religa `pointer-events`, que o React Flow desliga nesses nós.
- **Tema escuro forçado:** a v13 segue o tema do sistema por padrão, e o front só tem tema escuro.
- **CSS:** a v13 põe os estilos na camada `xyflow`, que precisa ficar entre `base` e `utilities` do Tailwind. O `index.css` declara `@layer theme, base, xyflow, components, utilities;` antes dos imports.
- **Carregamento sob demanda:** a tela entra por `React.lazy`, para o chat não carregar a biblioteca.

A função que transforma canal e mensagem em nós e ligações é pura e fica em `services/flow.ts`, testada sem navegador.

Alternativas:

| Opção | Por que não |
| --- | --- |
| Rete.js | Voltado a editores com motor de execução próprio; aqui o backend executa. Última publicação em junho de 2025 |
| `@projectstorm/react-diagrams` | Última publicação em fevereiro de 2024 |
| `reactflow` (nome antigo do pacote) | Parou na v11; o pacote atual é `@xyflow/react` |
| SVG ou CSS à mão | Bastaria para três nós fixos e evitaria a dependência, mas seria refeito se o fluxo crescer |

### D9. Tela e atualização

`App.tsx` ganha um estado de visão (`chat` ou `channels`). O chat continua montado e escondido, para não perder a conversa nem um streaming em andamento.

A tela consulta `GET /channels` e a primeira página de mensagens a cada 3 segundos, só com a aba visível. Streaming de eventos fica para quando o volume justificar.

O resultado de uma tool do cliente usa a rota `submit_tool_outputs` que já existe.

## Risks / Trade-offs

- **Bot aberto gera custo:** sem grupo exigido, qualquer pessoa consome o modelo → a tela avisa ao salvar sem grupo; limite por contato fica para outra change.
- **Duas réplicas do backend disputam o mesmo bot** → o servidor já é de instância única; o conflito aparece no estado do canal, e o README documenta.
- **Durante o deploy, o processo antigo e o novo se sobrepõem** → o conflito é tratado como falha temporária, e o canal se recupera sozinho.
- **O bot pode não conseguir consultar o grupo** → a documentação orienta a colocá-lo como administrador, e a falha aparece na etapa 1.
- **Mais de 24 horas fora do ar perdem mensagens**, porque o Telegram não as guarda por mais tempo → documentado.
- **Perder `AGENT_SECRETS_KEY` inutiliza os tokens** → o canal pede o token de novo; contatos e threads continuam.
- **Dados pessoais de contatos** → retenção configurável, remoção junto com a thread e nenhum texto de mensagem nos logs.
- **React Flow 13 é uma versão principal recente** → o uso fica restrito à tela de canais, e a versão exata vai no `package-lock.json`.

## Migration Plan

1. Definir `AGENT_SECRETS_KEY` e publicar. A migração V4 só cria tabelas, e nenhum canal existe ainda.
2. Criar o canal inativo e testar com um bot separado.
3. Desativar o flow do Node-RED que atende o bot real e ativar o canal, confirmando a troca do webhook.

Para voltar atrás, desativar o canal e registrar o webhook de novo no Node-RED. As tabelas novas não atrapalham a versão anterior.

Os contatos começam threads novas no canal: a base externa de usuários não é importada.
