# Proposal

## Why

O servidor pede ao modelo uma tool por resposta sempre que há tools: o gateway liga "uma tool por vez" em toda chamada com tools (`parallel_tool_calls: false` nos provedores compatíveis com OpenAI, `disable_parallel_tool_use` na Anthropic). Uma mensagem como "teste 500 e busque o pedido A1002" vira três chamadas ao modelo (uma por tool e a resposta) em vez de duas, com mais tempo e custo. O motor, o `/chat`, os canais e o log da run já tratam várias tools numa resposta; só o pedido ao provedor as impede. E o `parallel_tool_calls` de uma run do `/v1` é guardado e devolvido, mas não tem efeito.

## What Changes

- **Gateway:** deixa de forçar uma tool por vez. Só pede uma por vez quando a execução desliga as chamadas paralelas; ligadas, a requisição vai sem o parâmetro e vale o padrão do provedor (paralelo).
- **Assistant:** campo novo `parallel_tool_calls` (booleano, padrão `true`, `null` lido como `true`) em `POST/GET /v1/assistants`, gravado com o assistant. É uma extensão ao objeto da OpenAI, que só tem esse campo na run.
- **Runs do `/v1`:** a run usa o `parallel_tool_calls` do pedido; sem ele, o do assistant; sem nenhum, `true`. O valor passa a ter efeito.
- **Playground (`/chat`) e canais:** usam o `parallel_tool_calls` do assistant; o `/chat` sem assistant usa chamadas paralelas.
- **Editor do assistant:** a opção **Parallel tool calls**, ligada por padrão, com a explicação de quando desligar (modelos que erram ao pedir várias tools juntas).
- Os fluxos e as tools de sistema pedidos na mesma resposta continuam rodando um depois do outro, na ordem pedida; as tools do cliente continuam saindo todas em `requires_action` (runs) ou uma por resposta (`/chat`).
- **Comportamento novo por padrão:** com a opção ligada, o modelo pode pedir várias tools numa resposta onde antes pedia uma; quem dependia de uma por vez desliga a opção no assistant ou na run.

## Capabilities

### New Capabilities

### Modified Capabilities

- `agent-engine`: o pedido de uma tool por vez passa a depender da execução.
- `llm-providers`: o parâmetro de uma tool por vez só vai quando a execução o pede.
- `v1-assistants`: o campo `parallel_tool_calls` do assistant.
- `v1-runs`: o `parallel_tool_calls` da run tem efeito, com o padrão vindo do assistant.
- `sync-api`: o `/chat` usa o `parallel_tool_calls` do assistant.
- `web-frontend`: a opção no editor do assistant.

## Impact

- Backend: `LlmGateway.prepare` (fim do `|| !tools.isEmpty()`), `Assistant` (campo novo), `AssistantService` (ler, validar booleano, atualizar parcialmente), `AssistantView`, `RunService.prepare` (padrão do assistant), `RunWorker` e `ChatService` (`CallOptions.oneToolAtATime` a partir do valor), persistência (JSON e arquivo `assistants.json`, campo opcional, sem migração).
- Frontend: tipos do assistant, `AssistantEditor`.
- Documentação: guia da API de assistants, coleção (`generate.py`), guia de tool flows (duas tools numa resposta).
- Testes: gateway com e sem a opção nos dois tipos de provedor, run com duas tools de fluxo numa resposta, assistant com o campo.
