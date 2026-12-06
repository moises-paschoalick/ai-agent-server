# Tasks

## 1. Configuração do canal

- [x] 1.1 Campos de mídia em `Channel`, com validação em `ChannelService` e saída em `ChannelViews` (design D6); verificar com testes de API: salvar, limpar, provedor sem suporte, modo de áudio sem modelo ou voz, e leitura de um canal gravado sem os campos, em memória e PostgreSQL
- [x] 1.2 `AGENT_CHANNELS_MAX_AUDIO` em `application.properties` e `.env.example`; verificar que um valor inválido impede a subida com mensagem que cita a variável
- [x] 1.3 Documentar os campos em `docs/collection/generate.py` e regenerar; verificar que os `$ref` do `openapi.yaml` resolvem

## 2. Modelos de mídia

- [x] 2.1 `AudioGateway` e `OpenAiAudioModels` (design D3); verificar com um servidor HTTP falso: modelo, voz, MIME e chave enviados, e erros sem a chave na mensagem
- [x] 2.2 Leitura de imagem por `LlmGateway`, com a instrução fixa e o formato do texto (design D2); verificar com o modelo falso: com legenda, sem legenda e resposta vazia
- [x] 2.3 Evento `media_call` na auditoria; verificar com testes de sucesso e erro, conferindo que nenhum texto é gravado

## 3. Entrada de áudio e imagem

- [x] 3.1 `TelegramClient`: mídia em `getUpdates`, `getFile` e download com limite (design D4); ampliar o `FakeTelegram`; verificar com testes de voz, áudio, foto, documento de imagem, arquivo acima do limite e token fora das mensagens de erro
- [x] 3.2 Estado `reading` e leitura no `ChannelProcessor` (design D1); verificar com testes: áudio e foto respondidos, leitura desligada, não participante sem download, limites, transcrição vazia, ordem com texto em seguida e cancelamento durante a leitura
- [x] 3.3 Tentar de novo e restart; verificar com testes: leitura que falhou é refeita, run que falhou não transcreve de novo, e restart em `reading` com PostgreSQL

## 4. Saída em áudio

- [x] 4.1 `sendVoice` em multipart no `TelegramClient`, com `sendAudio` se o MP3 for recusado; verificar com o `FakeTelegram` e confirmar o formato com um bot de teste
- [x] 4.2 Geração e envio da voz depois do texto (design D5); verificar com testes: os três modos, aviso de falha só em texto, texto sem marcas de formatação, resposta acima de 4096 caracteres, falha da voz com etapa 3 `sent` e restart entre o texto e a voz

## 5. Front

- [x] 5.1 Tipos, formulários das etapas 1 e 3 e resumo nos nós; verificar com Vitest o mapeamento e, no navegador, os cenários de "Configuração de mídia do canal", inclusive pelo teclado
- [x] 5.2 Tipo da mensagem, texto extraído, estado `reading` e motivo do áudio não enviado na lista; verificar no navegador os cenários de "Mídia no acompanhamento"
- [x] 5.3 Documentar em `README.md` e `frontend/README.md` os modelos, os limites, o custo e a privacidade; verificar seguindo os passos em um canal de teste

## 6. Verificação integrada

- [x] 6.1 Rodar `openspec validate channel-media --strict`, `cd backend && ./gradlew test` e `cd frontend && npm test && npm run typecheck && npm run build`; todos devem passar
- [ ] 6.2 Teste real com um bot de teste: voz, arquivo de áudio, foto com e sem legenda, foto de documento, resposta em voz nos três modos e áudio acima do limite

## Workflow follow-up

- Arquivar `telegram-channel` antes desta change.
- Arquivar com `/opsx:archive channel-media` e marcar a feature 020 em `docs/features/check-list.md`.
