# Tasks

## 1. Leitura compartilhada

- [x] 1.1 Extrair `MediaReader` de `ChannelMedia` (design D2); verificar que os testes de canal atuais passam sem mudança de comportamento
- [x] 1.2 Adicionar o PDFBox e a extração de texto por página (design D6); verificar com PDFs de teste: várias páginas, página em branco, protegido, corrompido, acima de 100 páginas e texto cortado
- [x] 1.3 Leitura de páginas escaneadas; verificar com o modelo falso: documento escaneado, misto, sem modelo, acima de 10 páginas sem nenhuma chamada, e um evento de auditoria por página
- [x] 1.4 Proteções de memória, concorrência e tempo; verificar com um PDF de página enorme e com um limite de tempo curto
- [x] 1.5 Reconhecer WebM no `AudioGateway`; verificar com teste do nome de arquivo enviado

## 2. Arquivos no chat

- [x] 2.1 `files` em `StoredMessage`, `MediaConversationStore` e `MessageMapper`, e o tipo `document` (design D3); verificar em memória e PostgreSQL: gravação, texto enviado ao modelo, mensagem antiga e remoção com a thread
- [x] 2.2 `files`, `transcription_model` e `image_model` em `POST /chat` (design D4 e D5); verificar com testes: cenários de `chat-files`, com e sem streaming, e nada gravado em erro
- [x] 2.3 `files` no histórico e texto completo no `/v1`; verificar com testes de contrato das duas rotas
- [x] 2.4 Documentar em `README.md` e `docs/collection/generate.py` e regenerar; verificar que os `$ref` do `openapi.yaml` resolvem e que o exemplo do README roda

## 3. Canais

- [x] 3.1 `read_pdf` no canal e PDF no `TelegramClient`; verificar com o `FakeTelegram`: com legenda, opção desligada, protegido, acima de 10 MB e repetição sem reler
- [x] 3.2 `keep_files`, remoção de mídia por id e endereço do arquivo na lista (design D7); verificar em memória e PostgreSQL: opção ligada e desligada, leitura que falhou, retenção, canal apagado e thread apagada
- [x] 3.3 Documentar as duas opções em `README.md` e na coleção; verificar que a coleção regenerada está coerente

## 4. Front

- [x] 4.1 Anexar áudio e PDF, com limites e arrastar e soltar; verificar com Vitest as regras e, no navegador, os cenários de "Anexar áudio e PDF"
- [x] 4.2 Gravar pelo microfone; verificar no navegador com microfone simulado: gravar, ouvir, descartar, enviar e permissão negada
- [x] 4.3 Modelos de leitura no painel; verificar no navegador que a escolha persiste e que falta de modelo impede o envio do áudio
- [x] 4.4 Arquivos na conversa; verificar no navegador: player com avanço, PDF em outra aba e texto extraído, na mensagem nova e na thread reaberta
- [x] 4.5 Opções e arquivos guardados na tela Channels; verificar no navegador os cenários de "PDF e arquivos guardados na tela Channels"
- [x] 4.6 Atualizar `frontend/README.md`; verificar contra o comportamento da tela

## 5. Verificação integrada

- [x] 5.1 Rodar `openspec validate chat-files --strict`, `cd backend && ./gradlew test` e `cd frontend && npm test && npm run typecheck && npm run build`; todos devem passar
- [x] 5.2 Ler um PDF com texto e um escaneado dentro das duas imagens Docker; verificar o texto obtido
- [ ] 5.3 Teste real: áudio anexado, áudio gravado, PDF com texto e PDF escaneado no playground; PDF e arquivo guardado no Telegram

## Workflow follow-up

- Arquivar `telegram-channel` e `channel-media` antes desta change.
- Arquivar com `/opsx:archive chat-files` e marcar a feature 021 em `docs/features/check-list.md`.
