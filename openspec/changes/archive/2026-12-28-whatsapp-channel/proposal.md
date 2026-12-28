# Canal WhatsApp (MVP)

## Why

No Brasil, o atendimento acontece no WhatsApp. Hoje um assistant atende só pelo Telegram, e para chegar ao WhatsApp é preciso um integrador de fora (n8n, Node-RED, um BSP) que guarde as credenciais da Meta, receba o webhook, chame a API do Agent Server e devolva a resposta. O canal WhatsApp faz isso no próprio servidor, com as mesmas três etapas, o painel e as tools de fluxo que o Telegram já usa. A proposta de 18/12 (branch `feat/whatsapp-channel`, empilhada sobre o web chat antigo) é a base. Esta change a traz para a `main` atual, sem depender do web chat.

## What Changes

- **Transporte por tipo de canal (refatoração, primeiro passo):** o `ChannelProcessor` deixa de chamar o Telegram direto (24 menções hoje) e passa a usar um `ChannelTransport` por tipo, com acesso, "ocupado", envio, áudio e download de mídia. O Telegram muda de lugar sem mudar de comportamento, e os testes atuais continuam passando.
- **Tipo de canal:** `type` em `/channels`, `telegram` (padrão, também nos canais já salvos) ou `whatsapp`. O canal WhatsApp é um número do WhatsApp Business pela Cloud API, a oficial da Meta. Guarda `phone_number_id`, o access token e o app secret (cifrados pelo `SecretCipher`), um `verify_token` gerado pelo servidor e uma lista opcional de números permitidos.
- **Recebimento por webhook:** `GET /public/whatsapp/{channelId}/webhook` atende à verificação da Meta. `POST` recebe as notificações com a assinatura `X-Hub-Signature-256` conferida em tempo constante, grava a mensagem com o `wamid` como chave contra reenvio e responde 200 antes da run. Fica aberto sem API key, só nesse caminho.
- **Texto e mídia no MVP:** mensagens de texto, áudio (nota de voz), imagem e PDF entram como no Telegram, com a transcrição, a leitura de imagem e de PDF que o canal já configura. O arquivo é baixado pela Graph API.
- **Resposta:** texto com a formatação do WhatsApp (`*negrito*`, `_itálico_`, `~riscado~`, blocos de código), em partes de até 4096 caracteres, a primeira como réplica da pergunta. A resposta em áudio segue a opção do canal (nunca, quando a pessoa mandou áudio, sempre), enviada como arquivo de áudio.
- **Lido e digitando:** ao aceitar a mensagem, o servidor a marca como lida e mostra "digitando", renovado enquanto a run não termina.
- **Contato:** a chave do contato é o identificador que a Meta manda para o usuário. Hoje é o número (`wa_id`); com os nomes de usuário do WhatsApp pode vir um id sem número, e a resposta usa o mesmo identificador. O nome vem de `contacts[].profile.name`.
- **Painel:** "New channel" com o tipo WhatsApp, os campos das credenciais com dica, a URL do webhook e o `verify_token` com copiar, os números permitidos e o estado "webhook verificado em ...". Os detalhes das mensagens, cancelar e tentar de novo são os de hoje.
- **Teste sem conta da Meta:** um simulador local (Graph API falsa e envio de mensagens assinadas) para usar o canal no painel sem número real, e um `FakeWhatsApp` nos testes do backend.
- **Guia:** criar o app na Meta, número de teste, token de usuário de sistema, webhook com túnel (cloudflared) para desenvolvimento local, custos, e a política da Meta: desde janeiro de 2026, assistentes de IA de uso geral são proibidos no WhatsApp Business, e os focados no negócio continuam permitidos.

## Fora do escopo

- Templates e mensagens fora da janela de 24 horas (mensagens proativas).
- Nota de voz nativa (OGG/Opus) na resposta: o MVP manda o MP3 como arquivo de áudio.
- Botões interativos, listas, reações, localização e contatos recebidos.
- Embedded Signup da Meta: as credenciais são criadas no painel da Meta e coladas aqui.
- Passagem do chat Web para o WhatsApp (`web-whatsapp-handoff`) e a identidade do contato (PRD 30).
- Grupos do WhatsApp.

## Capabilities

### New Capabilities
- `whatsapp-channel`: canal WhatsApp pela Cloud API, com cadastro e credenciais, verificação e assinatura do webhook, recebimento de texto e mídia, contato, resposta formatada e em áudio, lido e digitando, números permitidos, simulador local e erros da Meta.

### Modified Capabilities
- `api-auth`: as rotas do webhook do WhatsApp (`/public/whatsapp/**`) passam a ser atendidas sem API key, protegidas pela assinatura da Meta.

## Impact

- **Backend:**
  - `channels`: `ChannelType`, `WhatsAppSettings` no `Channel` e `ChannelTransport` com Telegram e WhatsApp;
  - `ChannelProcessor`, `ChannelMedia`, `GroupAccess` e `ChannelService` passam pelo transporte;
  - novo pacote `channels/whatsapp`: cliente da Graph API, controller do webhook, assinatura e formatação;
  - `SecurityConfig` com o caminho aberto;
  - migração `V8`: `channels.bot_id` aceita nulo.
- **Frontend:** `ChannelEditor`, `ChannelsView` e `types.ts`.
- **nginx:** `location /public/whatsapp/` sem o login do painel, com o corpo intacto e um limite de tamanho.
- **Configuração:** `AGENT_WHATSAPP_API_URL` (para o simulador e os testes) e a versão da Graph API.
- **Ferramentas:** `tools/whatsapp-sim/`, um simulador em Python só com a biblioteca padrão.
- **Docs:** `docs/guide/whatsapp.md` e `.pt-BR.md`, `docs/security.md` (webhook público) e a coleção da API.
- **Encontro com o web chat (`feat/web-chat`):** as duas branches criam `ChannelType`, uma `V8` com a mesma alteração em `bot_id` e um caminho em `/public/`. Quem entrar depois na `main` junta o enum, descarta a própria `V8` (o `DROP NOT NULL` repetido não muda nada) e troca a regra específica pela `/public/**` do web chat.
- **Custo:** cada resposta é uma mensagem de serviço da Meta, com franquia mensal grátis por número. Receber é grátis.
