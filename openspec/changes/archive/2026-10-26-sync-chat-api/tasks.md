# Tasks

## 1. Base

- [x] 1.1 Adicionar `model` ao `MessageOutcome` e ao `IncompleteOutcome` e guardar no `AgentRunner` o modelo da última resposta (design D2); verificar que o `AgentRunnerTest` existente passa e que um novo teste confirma `model` igual a `stub-model`
- [x] 1.2 Criar o `ChatSettings` em memória (design D6); verificar com teste unitário o valor inicial das propriedades, a troca, o vazio voltando ao padrão no modelo e a validação via `ModelRouter`

## 2. Contrato do /chat

- [x] 2.1 Criar os records `ChatRequest`, `ToolResultRequest` e `ChatReply` (`MessageReply`, `ToolCallReply`) em snake_case e remover `ChatRequestDTO`/`ChatResponseDTO` (design D1); verificar com teste de serialização os dois formatos de resposta e `tool_input` como objeto ou string
- [x] 2.2 Reescrever `ChatController`/`ChatService` com o novo formato, `ChatSettings`, `metadata` e entrega da primeira pendente (design D3, D7); verificar com MockMvc: resposta `message` com `metadata`, system tool, `tool_call` com `tool_input` objeto, campo antigo `conversationId` → 400, pendente fechada na mensagem seguinte, limite de rodadas e timeout → 504
- [x] 2.3 Atualizar os testes que usam `conversationId` (`ThreadControllerTest`, `SyncErrorAdviceTest`); verificar que passam com `conversation_id`

## 3. /tools/result

- [x] 3.1 Criar o `ToolResultController` e a retomada no `ChatService` com as regras do design D4 e as rodadas do design D5; verificar com MockMvc: ciclo completo até `message` com o resultado enviado ao modelo, `tool_output` `""` aceito, ausente → 400, sem `tool_call_id` usa a mais antiga, id repetido → 409, sem pendente → 409, `tool_name` diferente → 400, conversa inexistente → 404 sem chamar o modelo
- [x] 3.2 Verificar a entrega uma a uma: duas tools no mesmo turno geram duas `tool_call` em sequência, o modelo é chamado uma única vez depois do segundo resultado e recebe os dois; e o limite de rodadas conta as retomadas

## 4. Configuração global

- [x] 4.1 Criar `SystemController` (`GET/PUT /system-prompt`) e `ModelController` (`GET/PUT /model`); verificar com MockMvc: o prompt trocado chega como mensagem de sistema, vazio remove o prompt, nulo e mais de 20.000 caracteres → 400; `PUT /model stub:outro` faz o `/chat` usar `outro`, provedor inativo → 400 sem trocar o valor

## 5. Documentação

- [x] 5.1 Atualizar o README (corpo e respostas novas do `/chat`, `/tools/result`, `/system-prompt`, `/model` e exemplos `curl` do ciclo completo); verificar os exemplos contra o servidor
- [x] 5.2 Registrar Q-1 e Q-10 no master spec, atualizar a feature 005 (incluindo o recuo acidental no título) e o `check-list.md`; verificar que os links do checklist resolvem

## 6. Verificação integrada

- [x] 6.1 Rodar `./gradlew test` offline e sem `.env` e `openspec validate sync-chat-api --strict`; ambos devem passar
- [x] 6.2 Smoke real com a OpenAI numa porta separada: "qual o status do pedido A-1001?" devolve `tool_call` de `get_order_status`, `/tools/result` com "shipped" devolve `message` coerente, `PUT /system-prompt` muda o estilo da resposta e `GET /model` mostra o padrão

## Workflow follow-up

- Arquivar com `/opsx:archive`, atualizando `openspec/specs/sync-api`.
- Front-web e Postman: trocar `conversationId` por `conversation_id` e tratar `type`.
