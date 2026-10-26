# Proposal

## Why

Hoje o `/chat` não fala com o modelo: o `ChatService` grava a mensagem e devolve `"processing: <prompt>"`. Os provedores (002) e o catálogo de tools (003) já existem, mas falta a peça que junta os dois: o motor que manda o histórico e as tools ao modelo, executa as system tools no servidor e para quando o modelo pede uma tool do cliente. O contrato síncrono completo (005) e as runs /v1 (008) vão usar esse mesmo motor. Ver `docs/features/004-motor-agente.md` e o master spec, §8 e §9. A D-8 (histórico em modelo próprio) foi confirmada nesta change.

## What Changes

- Novo motor do agente (`AgentRunner`): monta o histórico, chama o modelo com as tools do catálogo, executa system tools e repete, e termina com texto, com pedido de tool do cliente, por limite de rodadas ou por erro tipado.
- Histórico em modelo próprio (`StoredMessage`), que guarda mensagens do usuário, respostas de texto, tool calls com os argumentos exatos e resultados de tool, convertido para o LangChain4j a cada chamada. `ConversationStore` substitui o `MemoryService`.
- Limite de rodadas de tool por mensagem do usuário (`agent.engine.max-tool-rounds`, padrão 10).
- `/chat` passa a responder com o modelo de verdade, usando o catálogo de tools. System tools rodam no servidor. Se o modelo pedir uma tool dinâmica, o `/chat` responde um aviso temporário; o ciclo `tool_call` → `/tools/result` chega na feature 005.
- Tool calls que ficaram sem resultado são fechadas com um resultado "não executada" quando chega a próxima mensagem do usuário, para o histórico continuar válido para o provedor.
- **BREAKING**: `/chat` deixa de ecoar `processing: <prompt>`; erros do modelo passam a responder 429, 502 ou 504.
- `GET /threads/{id}/history` passa a listar só as mensagens visíveis (usuário e respostas de texto), sem tool calls e resultados.
- O `StubChatModel` de teste ganha uma fila de respostas roteirizadas (RF-Q01).

Fora desta change: `tool_call`, `/tools/result`, `/system-prompt` e `/model` no contrato síncrono (005), runs, cancelamento e locks por thread (008).

## Capabilities

### New Capabilities

- `agent-engine`: o ciclo de conversa com o modelo: o que é enviado (histórico e tools), execução de system tools, parada em tool do cliente, várias tools no mesmo turno, limite de rodadas, uso de tokens, erros tipados e o que fica gravado no histórico.

### Modified Capabilities

- `sync-api`: o `/chat` passa a responder com o modelo, e o histórico passa a mostrar só mensagens visíveis.

## Impact

- Código: novos pacotes `engine` e `memory`; `LlmGateway` passa a aceitar tools; `ChatService` reescrito; `ThreadController` usa o `ConversationStore`; removidos `MemoryService` e `entity/Message`.
- Configuração: `agent.engine.max-tool-rounds` (`AGENT_MAX_TOOL_ROUNDS`) e `agent.chat.system-prompt` (`AGENT_CHAT_SYSTEM_PROMPT`, opcional).
- API: corpo do `/chat` inalterado (`{"conversationId","prompt"}` → `{"text"}`), mas com resposta real do modelo e novos códigos de erro.
- Dependências: nenhuma nova.
