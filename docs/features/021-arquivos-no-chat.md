# 021 — Áudio e PDF no chat

**Depende de:** 020 · **Change OpenSpec:** [`chat-files`](../../openspec/changes/archive/2026-12-06-chat-files/) · **Status:** arquivada em 2026-12-06; falta concluir o teste com bot real

## Objetivo

Enviar áudio e PDF no playground, como já se faz com imagens, ler PDF também no Telegram e poder guardar os arquivos recebidos pelo canal.

## O que muda

| Onde | Hoje | Depois |
| --- | --- | --- |
| **Playground** | Só imagem | Imagem, áudio (arquivo ou microfone) e PDF |
| **Telegram** | Texto, áudio e imagem | Também PDF, se a opção estiver ligada |
| **Arquivos do Telegram** | Nunca guardados | Guardados no banco, se a opção estiver ligada |

## Decisões

- O assistant recebe o texto do arquivo. Funciona com qualquer modelo, e o arquivo é lido uma vez por conversa.
- PDF com texto não usa modelo de leitura. Só as páginas escaneadas usam, e cada uma é uma chamada paga.
- No playground, o arquivo original fica guardado com a conversa, como as imagens.
- No Telegram, guardar é opcional e desligado por padrão, e a retenção das mensagens apaga os arquivos.

## Limites

| Item | Limite |
| --- | --- |
| Áudio | 20 MB |
| PDF | 10 MB, 100 páginas, 10 delas escaneadas |
| Texto extraído de um PDF | 100 mil caracteres; o resto é cortado, com aviso |
| Mensagem do playground | 4 arquivos; 20 MB somando as imagens |

## Requisitos

| ID | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-A01 | Áudio no playground | Arquivo anexado e gravação do microfone são transcritos e respondidos |
| RF-A02 | PDF no playground | Uma pergunta sobre um PDF é respondida com o conteúdo dele |
| RF-A03 | PDF escaneado | As páginas sem texto são lidas pelo modelo de imagem escolhido |
| RF-A04 | Histórico | Ao reabrir a thread, dá para ouvir o áudio, abrir o PDF e ver o texto extraído |
| RF-A05 | PDF no Telegram | Com a opção ligada, um PDF é lido e respondido |
| RF-A06 | Arquivos do canal | Com a opção ligada, o original pode ser aberto na tela e some com a retenção |

Os detalhes técnicos estão em [`design.md`](../../openspec/changes/archive/2026-12-06-chat-files/design.md).
