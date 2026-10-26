# Proposal

## Why

O front-web vai continuar no contrato síncrono (Q-1), mas hoje o `/chat` só funciona até o modelo pedir uma tool do cliente: aí responde um aviso e a conversa não tem como devolver o resultado. Também faltam a configuração global do chat (prompt de sistema e modelo) e o formato de resposta do contrato do projeto, que diferencia mensagem de pedido de tool. A feature 004 deixou o motor pronto para retomar a conversa depois de um resultado de tool; esta change fecha o ciclo `/chat` → `tool_call` → `/tools/result` → `message`. Ver `docs/features/005-contrato-sincrono.md` e o master spec, §11.

## What Changes

- **BREAKING**: `POST /chat` passa a receber `{"conversation_id","prompt"}`, em snake_case; o antigo `conversationId` deixa de ser aceito.
- **BREAKING**: a resposta do `/chat` deixa de ser `{"text"}` e passa a ser:
  - `{"type":"message","content","metadata":{"latency_ms","total_tokens","model"}}`, ou
  - `{"type":"tool_call","tool","tool_input","tool_call_id"}`.
- Novo `POST /tools/result {conversation_id, tool_name, tool_output, tool_call_id?}`: grava o resultado e retoma a conversa, respondendo no mesmo formato do `/chat`.
- Quando o modelo pede várias tools do cliente no mesmo turno, elas são entregues uma por resposta; o modelo só é chamado de novo quando todas têm resultado.
- `GET/PUT /system-prompt` e `GET/PUT /model`: configuração global do `/chat`, em memória. O valor inicial vem de `AGENT_CHAT_SYSTEM_PROMPT` e `AGENT_LLM_DEFAULT`.
- O limite de rodadas passa a contar todas as rodadas de tool desde a última mensagem do usuário, inclusive as retomadas por `/tools/result`.
- Registro das decisões Q-1 (o front fica no síncrono) e Q-10 (o `/chat` e o `/v1` compartilham as threads) no master spec.

Fora desta change: autenticação (006), lock por thread entre o `/chat` e o `/v1` (008), mostrar `tool_input` no histórico.

## Capabilities

### New Capabilities

Nenhuma.

### Modified Capabilities

- `sync-api`: formato do `/chat`, ciclo de tool do cliente com `/tools/result`, configuração global de prompt e modelo, e o fim do aviso temporário de tool do cliente.

## Impact

- Código: `ChatController` e DTOs (`conversation_id`, respostas tipadas), `ChatService` (retomada, entrega uma a uma), novos `ToolResultController`, `SystemController` e `ModelController`, e uma configuração em memória do chat. O `RunOutcome` passa a informar o modelo que respondeu.
- API: quebra o corpo e a resposta do `/chat`; novos endpoints.
- Clientes: o Postman e o front precisam trocar `conversationId` por `conversation_id` e ler `type`.
- Dependências: nenhuma nova.
