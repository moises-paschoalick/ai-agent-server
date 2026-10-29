## Context

- **Criação de tools hoje:** à mão, em dois lugares do front:
  - o modal "Adicionar tool" da sidebar (nome, descrição e JSON dos parâmetros);
  - o JSON de tools do editor de assistant, no formato da OpenAI.
- **O que o backend já tem:**
  - `SchemaValidator` (`validateName`, `validateParameters`), usado pelo catálogo e pelos assistants;
  - `SystemToolExecutor`, com os nomes reservados;
  - `LlmGateway.chat(model, messages, options)`, que resolve o provedor;
  - `ChatSettings.model()` (modelo global) e `ModelRouter.resolve` (valida o modelo);
  - `LlmFailures`, que converte falha do LLM em 502/504/429 no contrato síncrono.
- Escopo funcional em `docs/features/016-gerador-de-tools.md`.

## Goals / Non-Goals

**Goals:**
- Gerar uma definição de tool válida a partir de uma frase, com o modelo que o usuário já está usando.
- Reaproveitar as validações do catálogo, para que a tool gerada seja aceita ao salvar.
- Manter o usuário no controle: nada é gravado sem passar pelo fluxo de salvar de hoje.

**Non-Goals:**
- Gerar a implementação da tool, como um flow do Node-RED.
- Editar uma tool existente com o modelo.
- Usar structured output ou `response_format` específico de um provedor.

## Decisions

- **Rota em `/tools` (contrato síncrono), e não no `/v1`.**
  - A OpenAI não tem essa rota, e o `/v1` deve continuar compatível com ela.
  - `/tools` já é a área de catálogo usada pelo front, com a mesma autenticação.
  - `POST /tools/generate` não colide com `/tools/{name}`, que só tem GET, PUT e DELETE.
- **`ToolGenerator` como `@Component` em `tools/`.**
  - Recebe `LlmGateway`, `ChatSettings`, `ModelRouter` e `SystemToolExecutor`.
  - `ToolController` só delega para ele.
  - Alternativa descartada: passar pelo `AgentRunner`. Ele grava mensagens, oferece system tools e roda rodadas, e aqui é uma chamada única, sem conversa.
- **Saída por texto JSON, sem tools nem structured output.** O pedido vai num system prompt fixo, em inglês, e a extração aceita:
  - o texto puro;
  - uma cerca ` ```json `;
  - o trecho entre o primeiro `{` e o último `}`.

  Funciona igual em OpenAI, Anthropic e Gemini, sem depender de `response_format`. Alternativa descartada: pedir ao modelo que chame uma tool `define_tool`, porque o comportamento varia por provedor e o `LlmGateway` liga o "uma tool por vez".
- **Validação = regras do catálogo + nome reservado.**
  - `SchemaValidator.validateName(name)`;
  - nome fora de `SystemToolExecutor` (comparação exata);
  - `parameters` presente, com `type` `object`, e `SchemaValidator.validateParameters(parameters)`;
  - `description` texto, que pode ser vazio.

  Não se verifica conflito com tools dinâmicas do catálogo: a sugestão pode ir para um assistant, onde o catálogo não importa. O salvar já devolve 409 quando é o caso.
- **Uma nova tentativa, no máximo.** A segunda chamada leva a conversa `[system, user(descrição), ai(resposta), user("Invalid: <motivo>. Answer again with only the JSON object.")]`.
  - Na segunda falha: `LlmUpstreamException` (502 `server_error`) com "The model did not return a valid tool: <motivo>". O motivo vem das nossas validações, nunca do provedor.
  - Falha do LLM (exceção) em qualquer das chamadas: `LlmFailures.classify` + `toApiException`, como no `/chat`.
- **Validação da entrada antes de chamar o LLM.**
  - `description` em branco ou com mais de 2.000 caracteres → `ValidationException` (400).
  - O modelo vem de `request.model()` ou, em branco, de `ChatSettings.model()`. `ModelRouter.resolve(model)` lança 400 quando o provedor não existe ou está inativo.
- **Opções da chamada:** `CallOptions.defaults()`, sem tools.
  - A temperatura padrão do modelo ou alias vale, como no chat.
  - Sem `maxTokens`, para não cortar a resposta de modelos de raciocínio.
- **Front: um componente `ToolGenerator`** (campo, botão, carregando, erro), que devolve a tool gerada por callback. A sidebar e o editor usam o mesmo componente.
  - **Sidebar:** preenche `toolForm` (nome, descrição, `inputStructure` formatado) e só aparece no modal de nova tool. O modelo vem do `assistant.model` selecionado ou, sem assistant, de `config.model`.
  - **Editor:** um painel abaixo do JSON de tools, aberto por **Generate tool**. Mostra o JSON gerado (`{"type":"function","function":{...}}`) num `JsonEditor` editável. O modelo vem de `form.model`.
  - **Add** usa um mapper puro `appendTool(toolsJson, toolJson)`, que devolve `{tools}` ou `{error}` com JSON inválido, nome ausente ou nome repetido. Fácil de testar no Vitest.
- **Cliente:** `api.generateTool(description, model?)` → `ToolDefinition` cru (`{name, description, parameters}`). Erros seguem o padrão do cliente (`error.message` do backend).

## Risks / Trade-offs

- **[R-17: custo por chamada]** → mesma autenticação da API, descrição até 2.000 caracteres, no máximo duas chamadas.
- **[Modelo inventa parâmetros ou erra o nome]** → a tool nunca é gravada sem revisão, e os campos ficam editáveis.
- **[Modelo de raciocínio lento]** → o timeout do provedor já vale (504). O botão mostra "Generating…" e fica desabilitado durante a chamada.
- **[Descrição tenta mudar o prompt ("ignore as instruções")]** → o pior resultado é uma tool estranha que o usuário revisa. A rota não tem acesso a dados, e a resposta passa pelas mesmas validações.

## Migration Plan

Nenhuma migração: rota nova e botões novos. O rollback é reverter o deploy.

## Open Questions

Nenhuma.
