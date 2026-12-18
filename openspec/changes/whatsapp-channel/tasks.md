# Tasks

Depende de `web-channel` (tipos de canal) e `web-channel-security` (rotas `/public/**`).

## 1. Modelo e armazenamento

- [ ] 1.1 `ChannelType.WHATSAPP` e `WhatsAppSettings` no `Channel`; leitura de canais antigos sem o campo (design D1)
- [ ] 1.2 Deduplicação pelo `wamid`: `externalId` na `ChannelMessage` e hash estável em `update_id` (design D2); teste no `ChannelStoreContract`

## 2. Cliente e formatação

- [ ] 2.1 `WhatsAppClient`: conferência do número, envio de texto com `context`, marcar como lido com indicador de digitação, erros 4xx/429/5xx; URL base configurável (design D3, D4)
- [ ] 2.2 `WhatsAppText`: markdown → formatação do WhatsApp e divisão em 4096 caracteres (design D3); testes unitários
- [ ] 2.3 `FakeWhatsApp` para testes (design D7)

## 3. Serviço, webhook e processador

- [ ] 3.1 `ChannelService`: criar e editar canal WhatsApp, credenciais cifradas, dicas, `verify_token` gerado e regenerável, `phone_number_id` único (design D1, D5)
- [ ] 3.2 `WhatsAppWebhookController`: verificação `GET`, assinatura do `POST` em tempo constante, leitura das mensagens de texto e dos status, 200 antes da run, limite por canal (design D2, D6)
- [ ] 3.3 `ChannelTransport` com Telegram, Web e WhatsApp; `ChannelProcessor` usando o transporte; números permitidos; "lido" e "digitando" a cada 20 segundos (design D3)
- [ ] 3.4 `SecurityConfig`: `/public/whatsapp/**` sem API key (já coberto por `/public/**`)
- [ ] 3.5 Testes ponta a ponta com o `FakeWhatsApp`: verificação, assinatura inválida, reenvio, canal inativo, resposta formatada, número fora da lista, cancelar e tentar de novo

## 4. Painel e documentação

- [ ] 4.1 Tipo WhatsApp no "New channel"; campos das credenciais com dicas; URL do webhook e `verify_token` com copiar; números permitidos; contador de mensagens enviadas no mês
- [ ] 4.2 `docs/guide/whatsapp.pt-BR.md`: criar o app na Meta, número de teste, token de usuário de sistema, configurar o webhook, assinar o campo `messages`, custos
