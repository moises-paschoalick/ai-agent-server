## 1. Backend

- [x] 1.1 `tools/ToolGenerator` (`@Component`): validação da entrada (`description` 1 a 2.000 caracteres, modelo via `ChatSettings`/`ModelRouter`), system prompt fixo, chamada pelo `LlmGateway`, extração do objeto JSON (texto, cerca ` ```json `, primeiro `{` ao último `}`), validação (nome, nome de system tool, `parameters` objeto + `SchemaValidator`), uma nova tentativa com o motivo e erros pelo `LlmFailures`
- [x] 1.2 `ToolController`: `POST /tools/generate {description, model?}` → 200 `{name, description, parameters}`
- [x] 1.3 Testes com o `StubChatModel`: `ToolGeneratorTest` (extração com cerca e com texto em volta, cada motivo de rejeição) e MockMvc da rota (200 sem gravar no catálogo, modelo informado e global, 400 sem chamar o LLM, nova tentativa que corrige com o motivo na segunda chamada, 502 depois de duas respostas inválidas, nome de system tool, falha do LLM → 502)

## 2. Front

- [x] 2.1 `services/api.ts`: `generateTool(description, model?)`; `services/mappers.ts`: `appendTool(toolsJson, toolJson)` (tools inválidas, tool inválida, sem nome, nome repetido); testes no Vitest
- [x] 2.2 `components/ToolGenerator.tsx`: campo "What should the tool do?", botão **Generate** (desabilitado sem texto e durante a chamada, "Generating…"), erro do backend sem apagar o que foi digitado
- [x] 2.3 `Sidebar.tsx`: gerador no modal de nova tool (não em edição nem em system tool), com o modelo do assistant selecionado ou o global, preenchendo nome, descrição e parâmetros
- [x] 2.4 `AssistantEditor.tsx`: botão **Generate tool**, painel com o gerador (modelo do formulário), JSON gerado editável no formato da OpenAI e **Add** via `appendTool`, com o motivo quando recusar

## 3. Docs e verificação

- [x] 3.1 README do monorepo (contrato síncrono: `POST /tools/generate`), `frontend/README.md` e check-list (RF-G01 a RF-G09)
- [x] 3.2 Verificar ponta a ponta no stack local: gerar "consulta o status de um pedido pelo número" no editor de um assistant, adicionar, salvar e mandar "qual o status do pedido A-1001?" — o chat mostra o `tool_call` da tool gerada com `A-1001` (CA-18); repetir o gerador no modal da sidebar
