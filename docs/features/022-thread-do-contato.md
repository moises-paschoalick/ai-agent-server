# 022 — Thread do contato no canal

**Depende de:** 021 · **Change OpenSpec:** [`contact-thread`](../../openspec/changes/archive/2026-12-07-contact-thread/) · **Status:** arquivada em 2026-12-07; falta o teste com bot real

## Objetivo

Escolher em qual thread cada contato do Telegram conversa, para ele continuar uma conversa preparada no playground ou começar outra.

## Como fica

Em **Channels → 2. Run**, cada contato aparece com a sua thread:

| Opção | O que acontece na próxima mensagem |
| --- | --- |
| Não mexer (padrão) | Continua na thread atual; na primeira mensagem, uma é criada |
| Escolher uma thread | Continua nela, com todo o histórico e os arquivos |
| Começar uma nova | Abre uma thread vazia; a anterior fica guardada |

## Decisões

- A escolha é por contato. Uma thread única para o canal misturaria as conversas de pessoas diferentes.
- A thread de outro contato não pode ser escolhida.
- Uma mensagem em andamento termina na thread em que começou.
- Trocar o assistant do canal continua iniciando conversas novas.
- O playground reabre a última thread ao recarregar a página e mostra quais threads são de contatos do Telegram.

## Requisitos

| ID | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-T01 | Escolher a thread | Um PDF enviado no playground é usado na resposta do Telegram depois de escolher a thread dele |
| RF-T02 | Começar uma nova | A próxima resposta não usa o histórico anterior |
| RF-T03 | Proteção | A thread de outro contato é recusada, com o motivo |
| RF-T04 | Menu de threads | As threads em uso por contatos mostram a marca do Telegram e o nome |
| RF-T05 | Recarregar a página | A thread aberta volta, e a próxima mensagem entra nela |

Os detalhes técnicos estão em [`design.md`](../../openspec/changes/archive/2026-12-07-contact-thread/design.md).
