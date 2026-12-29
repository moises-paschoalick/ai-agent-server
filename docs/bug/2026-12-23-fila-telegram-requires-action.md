# Fila do Telegram parada em `requires_action`

- **Data:** 23/12/2026, capturas feitas entre 16:08 e 16:09
- **Onde:** tela Channels, canal do Telegram `connected`, com "One thread per contact"
- **Situação:** causa não investigada; nada foi corrigido

## O que a captura mostrava

Quatro mensagens do mesmo contato, em ordem de chegada:

| Hora | Mensagem | 1. Message | 2. Run | 3. Output |
| --- | --- | --- | --- | --- |
| 15:59:49 | Áudio: "Olá, consultar o pedido a mil e um." | `accepted` | `requires_action` | `pending` |
| 16:04:00 | Áudio | `queued` | `pending` | `pending` |
| 16:05:27 | "Pedido A1001" | `queued` | `pending` | `pending` |
| 16:08:09 | "Pedido A1001" | `queued` | `pending` | `pending` |

- A primeira mensagem estava expandida, com o aviso "The assistant is waiting for these tools": `get_order_status`, com `{"order_id":"1001"}`.
- Oito minutos depois da primeira mensagem, ela continuava em `requires_action`, e as três seguintes, na fila.
- O cartão da run mostrava uma tool de fluxo do assistant, `consultar_pedido_loja`, que outra captura mostra publicada (versão 6). A tool que a run esperava era outra: `get_order_status`.

## O que falta saber

- Por que a run esperava `get_order_status`, e se alguém deveria enviar o resultado pela API.
- Se a fila andou depois que a run expirou (o padrão de `AGENT_RUN_EXPIRES` é 600 segundos). As capturas terminam antes desse prazo.
- Se ainda acontece na versão atual.
