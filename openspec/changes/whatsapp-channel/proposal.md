# Canal WhatsApp

## Por quê

No Brasil, atendimento acontece no WhatsApp. Hoje um assistant atende pelo Telegram e pelo chat Web; para o WhatsApp é preciso um integrador externo (n8n, Node-RED, BSP) que guarde as credenciais da Meta, receba o webhook, chame a API do Agent Server e devolva a resposta. O canal WhatsApp faz isso no próprio servidor, como os outros canais.

## O que muda

- Novo tipo de canal `whatsapp`, ao lado de `telegram` e `web`, pela WhatsApp Cloud API (oficial da Meta). Cada canal é um número de WhatsApp Business (`phone_number_id`).
- **Recebimento por webhook**, não por polling: `GET /public/whatsapp/{channelId}/webhook` responde à verificação da Meta (`hub.verify_token`), e `POST` recebe as mensagens com a assinatura `X-Hub-Signature-256` conferida pelo app secret.
- As mensagens passam pelas mesmas três etapas (mensagem, run, saída), com um contato por número e uma thread por contato, e aparecem no painel com cancelar e tentar de novo.
- **Envio** pela Graph API (`POST /{phone_number_id}/messages`), com o texto convertido para a formatação do WhatsApp (`*negrito*`, `_itálico_`, `~riscado~`, ``` ```código``` ```) e dividido em partes de até 4096 caracteres.
- "Lido" e "digitando": ao aceitar a mensagem, o servidor a marca como lida e mostra o indicador de digitação, renovado enquanto a run não termina.
- Credenciais (access token e app secret) cifradas pelo `SecretCipher`, como o token do bot do Telegram; o verify token é gerado pelo servidor e mostrado no painel com a URL do webhook.
- Grupo exigido não existe no WhatsApp; o canal pode ter uma **lista de números permitidos** (opcional) para testes e atendimento interno.
- Painel: tipo WhatsApp no "New channel", campos das credenciais, URL do webhook e verify token para colar no painel da Meta, e um contador de mensagens enviadas no mês.

## Fora do escopo

- Mídia (áudio, imagem, PDF): próxima change, reaproveitando `ChannelMedia` com o download pela Graph API.
- Templates e mensagens proativas (fora da janela de 24 horas).
- Botões interativos e listas do WhatsApp (o menu de opções do chat Web poderia virar botões aqui depois).
- Passagem do chat Web para o WhatsApp: change `web-whatsapp-handoff`, que depende desta.
- Onboarding pelo Embedded Signup da Meta: as credenciais são criadas no painel da Meta e coladas aqui.

## Impacto

- Backend: `channels` (tipo, serviço, processador com transporte do WhatsApp), novo pacote `channels/whatsapp` (cliente da Graph API, webhook, assinatura, formatação), `security` (rota pública do webhook), migração se o armazenamento pedir.
- Frontend: editor e tela de canais.
- nginx: `/public/whatsapp/` já cai na regra de `/public/`; o corpo precisa chegar intacto ao backend para a assinatura bater.
- Specs: nova `whatsapp-channel`; deltas em `api-auth` e `persistence`.

## Custo

Cada resposta do assistente é uma mensagem de serviço da Meta. Desde 1º de outubro de 2026 essas mensagens são cobradas por unidade, além de uma franquia mensal gratuita por número; o contador no painel ajuda a acompanhar. Os preços são da Meta e mudam: o painel não calcula valores.
