# Tasks

## 1. Transporte por tipo (só Telegram, sem mudar comportamento)

- [x] 1.1 `ChannelMessage.Media` sai de `telegram` para `channels`, com o mesmo JSON. Verificar com `InMemoryChannelStoreTest`, `ChannelStoreContract` e a leitura de uma mensagem gravada antes da mudança
- [x] 1.2 `ChannelTransport` e `TransportException` (D1); `TelegramTransport` com acesso por grupo, ocupado, partes, envio com plano B em texto puro, voz com plano B em áudio e download. Verificar com testes de unidade do `TelegramTransport` contra o `FakeTelegram`
- [x] 1.3 `ChannelProcessor` e `ChannelMedia` usam só o transporte do tipo do canal, e `patiently` olha a `TransportException`. Verificar com toda a suíte de `channels` (`ChannelApiTest`, `ChannelMediaTest`, `ChannelFlowTest`, `ChannelContactsTest`, `ChannelLostKeyTest`) passando sem mudar asserções, num commit só da refatoração

## 2. Modelo e armazenamento

- [x] 2.1 `ChannelType` (`telegram`, `whatsapp`) e `type` no `Channel`, nulo lido como Telegram; `type` em `POST /channels`, 400 para tipo desconhecido e para troca de tipo na edição. Verificar com testes de API, incluindo um canal salvo sem `type`
- [x] 2.2 `WhatsAppSettings` no `Channel` (D2), lido e gravado no arquivo do modo `memory` e no `body` do Postgres. Verificar com o `ChannelStoreContract` nos dois armazenamentos
- [x] 2.3 Migração `V8__channels_without_bot.sql` e `PostgresChannelStore` gravando `bot_id` nulo quando é 0. Verificar com teste do Postgres: dois canais WhatsApp convivem, e o `UNIQUE` do bot do Telegram continua valendo
- [x] 2.4 Deduplicação pelo `wamid` (D3): `externalId` na mensagem, `update_id` com 63 bits do SHA-256 e `bot_id = 0`. Verificar com o `ChannelStoreContract`: o mesmo `wamid` gravado duas vezes vira uma mensagem só

## 3. Cliente e formatação

- [x] 3.1 `FakeWhatsApp` para os testes (D10): conferência do número, envios, lido e digitando, upload e download de mídia, e erros configuráveis (190, 131047, 429, 500)
- [x] 3.2 `WhatsAppClient` (D5) com a URL base e a versão configuráveis (`AGENT_WHATSAPP_API_URL`, versão padrão fixada em `application.properties`), conferência do número, texto com `context`, lido com digitando, download com limite, upload e envio de áudio, e erros com código e texto simples. Verificar com `WhatsAppClientTest` contra o `FakeWhatsApp`
- [x] 3.3 Conferir na documentação atual da Meta o formato do usuário sem número (identificador de usuário no webhook e no envio) e registrar no design o campo usado. Verificar com um teste do parser e do envio usando o payload de exemplo da documentação
- [x] 3.4 `WhatsAppText` (D6): markdown para a formatação do WhatsApp e divisão em 4096 caracteres. Verificar com `WhatsAppTextTest` (negrito, itálico, riscado, código, títulos, listas, links e uma resposta de 9.000 caracteres)

## 4. Serviço, webhook e transporte do WhatsApp

- [x] 4.1 `ChannelService` para o tipo WhatsApp:
  - campos obrigatórios;
  - conferência na Graph API;
  - token e app secret cifrados, com dicas, e vazio mantém o atual;
  - `phone_number_id` único (409);
  - `verify_token` gerado e um endpoint para gerar outro;
  - grupo exigido recusado;
  - números permitidos validados;
  - ativar confere de novo.

  Verificar com testes de API contra o `FakeWhatsApp`
- [x] 4.2 `WhatsAppWebhookController` (D4):
  - `GET` de verificação com `verifiedAt`;
  - `POST` com corpo até 1 MB e assinatura em tempo constante;
  - canal inativo e outro número sem gravar;
  - tipos lidos e ignorados;
  - status atualizando `lastEventAt`;
  - limite por canal.

  Verificar com testes de API que assinam o corpo, cobrindo os cenários da spec
- [x] 4.3 `SecurityConfig` com `/public/whatsapp/**` aberto e o resto de `/public/` fechado. Verificar com teste de API: o webhook sem `Authorization` não dá 401, e `GET /public/outra-coisa` dá 401
- [x] 4.4 `WhatsAppTransport`:
  - números permitidos;
  - lido e digitando a cada 20 s;
  - partes com réplica na primeira;
  - áudio por upload;
  - download da mídia;
  - erros sem repetição (131047, 190) e com repetição curta (429, 5xx).

  Verificar com testes de ponta a ponta com o `FakeWhatsApp`: texto, nota de voz transcrita e respondida em áudio, imagem, número fora da lista, resposta longa, cancelar, tentar de novo e janela de 24 horas fechada
- [x] 4.5 Logs sem o número inteiro (só os 4 últimos dígitos) nas linhas novas do WhatsApp. Verificar com uma busca nos logs de um teste de ponta a ponta

## 5. nginx, painel e simulador

- [x] 5.1 nginx: `location /public/whatsapp/` sem login, `client_max_body_size 1m` e `proxy_pass` para o backend. Verificar com o compose: um `POST` assinado pelo painel na 3947 chega ao backend, e `/api/` continua pedindo login
- [x] 5.2 Painel (D11):
  - tipo na criação e campos do WhatsApp com dicas;
  - URL do webhook e `verify_token` com copiar e "Gerar outro";
  - estado da verificação e da última notificação;
  - rótulo do tipo na lista de canais.

  Verificar com `npm run typecheck`, testes Vitest das funções novas de `services/` e no navegador
- [x] 5.3 Simulador `tools/whatsapp-sim/sim.py` (D10), com Graph API falsa e envio assinado de texto e de nota de voz, e `AGENT_WHATSAPP_API_URL` no `.env.example` comentado. Verificar no navegador: canal criado contra o simulador, "oi" respondido, e uma nota de voz transcrita e respondida em áudio

## 6. Documentação e verificação

- [x] 6.1 `docs/guide/whatsapp.md` e `whatsapp.pt-BR.md` com:
  - o app na Meta, o número de teste e o token de usuário de sistema;
  - o webhook com túnel cloudflared só para `/public/whatsapp/`;
  - a assinatura do campo `messages`;
  - o simulador;
  - os custos e a política da Meta para assistentes de IA;
  - um roteiro de teste com o número de teste da Meta.

  Também `docs/security.md` (webhook público) e a coleção da API (`generate.py`) com os campos novos de `/channels`
- [x] 6.2 Testes do backend, `npm test`, `npm run typecheck`, `npm run build`, `openspec validate whatsapp-channel --strict` e o compose refeito para a conferência no navegador

## 7. Teste com a Meta real

- [x] 7.1 Status `failed` da Meta mostrado na mensagem do canal, com nova tentativa, e `/undelivered` no simulador. Verificar com os testes do canal e, no painel, com o simulador

## Workflow follow-up

- Conferir com uma conta real da Meta (número de teste) quando houver, e anotar no checklist.
- Ao juntar com `feat/web-chat`, seguir o encontro descrito em `proposal.md` (enum, `V8` e `/public/**`).
