# Tasks

## 1. Gateway

- [x] 1.1 `LlmGateway.prepare`: `oneToolAtATime` efetivo = opção de quem chama e há tools; testes de que a requisição OpenAI-compatível e a Anthropic levam o parâmetro só com a opção ligada e com tools

## 2. Assistant

- [x] 2.1 `Assistant.parallelToolCalls` (Boolean, null = true) com `parallel()`; ajustar os `new Assistant(...)` do código e dos testes
- [x] 2.2 `AssistantService`: ler e validar `parallel_tool_calls` (400 com `param`), padrão na criação, manter na atualização parcial; `AssistantView` devolve o booleano
- [x] 2.3 Testes: padrão `true`, desligar por atualização parcial, valor inválido, ida e volta na persistência (contrato do repositório)

## 3. Execuções

- [x] 3.1 `RunService.prepare`: pedido → assistant; `RunWorker` passa `oneToolAtATime = !parallel`
- [x] 3.2 `ChatService`: `oneToolAtATime` a partir do assistant (sem assistant, paralelo) e a run do playground grava o valor usado
- [x] 3.3 Testes: run herda `false` do assistant e o pedido ao modelo leva uma tool por vez; run com `true` explícito; `/chat` com assistant desligado; duas tools de fluxo na mesma resposta rodam em ordem e o modelo é chamado uma vez com os dois resultados (run e `/chat`)

## 4. Tela

- [x] 4.1 Tipo do assistant e `AssistantEditor` com **Parallel tool calls** (ligada num novo, valor do assistant na edição, sempre enviada)
- [x] 4.2 Conferência no navegador: desligar, salvar, reabrir

## 5. Documentação e verificação

- [x] 5.1 Guia da API de assistants (EN e PT), guia de tool flows (duas tools numa resposta), coleção (`generate.py`: campo no assistant e efeito na run)
- [x] 5.2 Testes do backend da área, Vitest, typecheck, build e `openspec validate parallel-tool-calls --strict`
