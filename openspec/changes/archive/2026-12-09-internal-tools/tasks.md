# Tasks

## 1. Contrato e configuração

- [x] 1.1 Criar `tools.internal`: `InternalTool`, `InternalToolCall`, `InternalToolResult` (`success`, `failure`), `GeneratedMedia` e o `InternalToolExecutor` com `definitions`, `isInternal`, `reservedNames` e `execute` (design D1); verificar com testes unitários do executor (ferramenta desconhecida, nomes reservados mesmo sem ferramenta ativa)
- [x] 1.2 `ImageSettings` com `agent.image.*` em `application.properties` e a checagem na subida (design D5, D7); verificar com testes de contexto: sem `AGENT_IMAGE_MODEL` sobe sem ferramenta; prefixo diferente de `openai`, provedor sem chave, `size` inválido e `max-per-message` 0 impedem a subida com mensagem que cita a variável
- [x] 1.3 Documentar as variáveis `AGENT_IMAGE_*` em `.env.example` (com o aviso de custo e de verificação de organização) e conferir que o arquivo continua sem valores reais

## 2. generate_image

- [x] 2.1 `GenerateImageTool` com a definição (`prompt`, `size` enum), a validação antes do provedor e o limite por mensagem, e um `OpenAiImageModel` por tamanho criado sob demanda (`maxRetries(0)`, `timeout`; download do link quando não vier base64) (design D5); verificar com testes usando um `ImageModel` falso: chamada com tamanho e modelo certos, sem prompt, prompt longo, tamanho inválido, terceira imagem com limite 2, resposta sem base64
- [x] 2.2 Tradução de erros do provedor para texto genérico, sem a mensagem bruta, e logs sem prompt nem chave (design D5); verificar com testes para `TimeoutException`, `InvalidRequestException` e erro genérico, conferindo o texto devolvido e que o log não contém o prompt

## 3. Motor e seleção

- [x] 3.1 `InternalToolSelection` em `RunConfig` (padrão `none`), `all()` no `ChatService` sem assistant e `only(declaradas)` no `AssistantToolPolicy`, com o nome reservado virando declaração mesmo com a ferramenta inativa; repassar no `RunWorker` (design D2); verificar com testes do `AssistantToolPolicy` (modo `all` sem declaração não recebe; declarada recebe; declarada sem configuração não vira tool do cliente) e do `ChatService` (sem assistant recebe)
- [x] 3.2 `AgentRunner` executa a ferramenta interna permitida, grava a mídia, grava o resultado com os ids e as referências, e audita com tipo `internal` (design D3); verificar com testes do motor: imagem e depois texto; interna e dinâmica no mesmo turno; falha vira texto e a execução continua; rodadas contam no limite; o resultado no histórico cita `med_...` e não tem base64
- [x] 3.3 Anexar à resposta em texto as imagens dos resultados de tool desde a última mensagem visível (design D4); verificar com testes do motor: resposta com a imagem; imagem gerada antes de uma tool do cliente aparece na resposta depois do `POST /tools/result`; o turno seguinte manda a resposta anterior só como texto

## 4. Contratos

- [x] 4.1 `images` em `MessageReply` (`NON_EMPTY`), preenchido pelo `ChatService` com `/media/{id}`, com e sem streaming (design D6); verificar com testes de controller: resposta com imagem gerada (sem streaming e evento `message` do streaming), resposta só texto sem o campo, histórico com a imagem na resposta do assistente, `GET` do caminho devolve a imagem
- [x] 4.2 `/v1`: verificar com teste de run que um assistant que declara `generate_image` completa a run sem `requires_action` e que a mensagem do assistente em `GET /v1/threads/{id}/messages` tem a parte `image_url`
- [x] 4.3 Catálogo: `ToolKind.INTERNAL`, listagem só com a ferramenta ativa, nome reservado na criação e na geração por modelo, 409 em `PUT` e `DELETE` (design D8); verificar com testes do `ToolController` para os cenários de `tool-registry`
- [x] 4.4 Documentar em `docs/collection/generate.py` o `images` da resposta `message`, o `kind` `internal` e um exemplo de resposta com imagem gerada, e regenerar; verificar que as `$ref` do `openapi.yaml` resolvem

## 5. Front

- [x] 5.1 `finishStream` e a resposta sem streaming em `App.tsx` levam `images` com `mediaSrc`; o tipo `kind` do catálogo aceita `internal` onde o front mostra tools (design D6); verificar com `mappers.test.ts` (`finishStream` com `images`) e `npm run typecheck`
- [x] 5.2 Conferir no navegador: pedir uma imagem, ver a miniatura na resposta assim que ela chega (com e sem streaming), ampliar e reabrir a thread

## 6. Verificação integrada

- [x] 6.1 Rodar `openspec validate internal-tools --strict`, `cd backend && ./gradlew test` e `cd frontend && npm test && npm run typecheck && npm run build`; todos devem passar
- [x] 6.2 Rodar o E2E e confirmar que os flows existentes passam sem `AGENT_IMAGE_MODEL`
- [x] 6.3 Smoke real com `AGENT_IMAGE_MODEL=openai:gpt-image-2` (o `gpt-image-1` não existe mais nesta conta; o modelo é só configuração): pedir pelo `/chat` "gere uma imagem de um gato laranja", ver a imagem na resposta e em `/media/{id}`, e confirmar que uma terceira imagem na mesma mensagem é recusada pelo limite

## Workflow follow-up

- Arquivar com `/opsx:archive internal-tools`, criando `internal-tools` e atualizando `tool-registry`, `agent-engine`, `sync-api` e `web-frontend`.
