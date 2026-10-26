# 005 — Contrato síncrono

**Fase:** 4 · **Depende de:** 004 · **Change OpenSpec sugerida:** `sync-chat-api`
**Fonte:** `docs/prds/agentcore-master-spec.md` §11, CA-11
**Status:** concluída (change `archive/2026-10-26-sync-chat-api`) · Q-1 (front no síncrono) e Q-10 (threads compartilhadas) respondidas

## Objetivo

Ligar `/chat`, `/tools/result`, `/threads`, `/system-prompt` e `/model` ao motor, para que o front-web complete o ciclo `/chat` → `tool_call` → `/tools/result` → `message`.

## Escopo

**Dentro:** `ChatController`, `ToolResultController`, `ThreadController`, `SystemController`, `ModelController`; resposta `message`/`tool_call`; entrega de um tool call por vez.

**Fora:** autenticação (D-12: rotas síncronas abertas), /v1.

## Requisitos

| ID | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-C01 | `/chat` | `POST /chat {conversation_id, prompt}` grava a mensagem do usuário, roda o motor e responde `message` ou `tool_call`; conversa inexistente → 404 |
| RF-C02 | `/tools/result` | `POST /tools/result {conversation_id, tool_name, tool_output, tool_call_id?}` grava o resultado e retoma o motor |
| RF-C03 | Configuração global | `GET/PUT /system-prompt`; `GET/PUT /model` aceita os formatos de modelo da feature 002 e rejeita provedor sem chave (400) |

## Detalhes

**Respostas (200):**

```json
{"type":"message","content":"...","metadata":{"latency_ms":0,"total_tokens":0,"model":"..."}}
{"type":"tool_call","tool":"get_order_status","tool_input":{"order_id":"A-1001"},"tool_call_id":"call_..."}
```

**Regras de `/tools/result`:**

- `tool_output` `""` é válido; null ou ausente → 400.
- `tool_call_id` ausente → usa o pendente mais antigo; não pendente → 409.
- Conversa inexistente → 404 sem chamar o LLM.
- Com mais calls pendentes no mesmo turno: devolve o próximo `tool_call` sem reinvocar o LLM.

**Mapeamento de outcome:** `MessageOutcome` → `message`; `ToolCallsOutcome` → `tool_call`; `IncompleteOutcome` → `message` com o aviso; `FailedOutcome` → 502 / 504 / 429.

**Contexto:** `/chat` usa o catálogo global `/tools` + system tools, o prompt de `/system-prompt` e o modelo de `/model`. Usa o mesmo lock por thread do /v1 quando ele existir (Q-10).

**`GET /threads/{id}/history`:** só mensagens visíveis + `tool_input` desserializado.

## Arquivos afetados

- `controller/ChatController.java`, `controller/ThreadController.java`, `dto/*` → movidos para `api/sync/`
- novos: `ToolResultController`, `SystemController`, `ModelController`
- remove `services/ChatService.java` (lógica passa ao motor)

## Testes

- T-13: `/chat` + `/tools/result` até `message`; 404 de conversa; `tool_output ""` aceito; `tool_call_id` repetido → 409.
- T-08 (parte síncrona): dois calls no mesmo turno entregues um por vez.
- `/model` com provedor sem chave → 400.

## Questões abertas

- Q-1: respondida, o front-web fica no contrato síncrono.
- Q-10: respondida, `/chat` e `/v1` compartilham as threads.
