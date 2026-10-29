# Proposal

## Why

Para criar uma tool hoje é preciso escrever à mão o nome, a descrição e o JSON Schema dos parâmetros, tanto no modal da sidebar quanto no JSON de tools do editor de assistant. É a parte mais trabalhosa e mais sujeita a erro de montar um assistant. O modelo já configurado consegue gerar esse JSON a partir de uma frase. Ver `docs/features/016-gerador-de-tools.md` e o master spec (D-26, Fase 13).

## What Changes

- **Rota nova `POST /tools/generate {description, model?}`** no contrato síncrono:
  - devolve `{name, description, parameters}` gerados pelo modelo e validados com as regras do catálogo;
  - não grava nada;
  - `model` vazio usa o modelo global; modelo que não resolve e `description` inválida respondem 400 sem chamar o LLM;
  - resposta inválida do modelo ganha uma nova tentativa com o erro; na segunda falha, 502.
- **Front — sidebar:** o modal de nova tool ganha a descrição em texto e o botão **Generate**, que preenche nome, descrição e parâmetros editáveis.
- **Front — editor de assistant:** painel **Generate tool** com o JSON gerado no formato da OpenAI, editável, e o botão **Add**, que o acrescenta ao JSON de tools.
- **Modelo usado:** o do assistant em edição ou selecionado; sem assistant, o global.
- **Docs:** README (contrato síncrono), `frontend/README.md`, master spec §11.

Fora: gravar sem revisão, gerar a implementação da tool, editar uma tool existente com o modelo, histórico das gerações.

## Capabilities

### New Capabilities

Nenhuma.

### Modified Capabilities

- `tool-registry`: geração de uma definição de tool a partir de uma descrição, sem gravar no catálogo.
- `web-frontend`: gerar tool no modal da sidebar e no editor de assistant.

## Impact

- **Pré-requisito:** arquivar `system-tools-catalog` (015). A validação usa a lista de system tools, que a 015 ampliou.
- **Código backend:** novo `tools/ToolGenerator`; `ToolController` ganha a rota. Usa `LlmGateway`, `ChatSettings`, `ModelRouter`, `SchemaValidator` e `SystemToolExecutor`, sem mudar nenhum deles.
- **Código front:** novo `components/ToolGenerator.tsx`; `Sidebar.tsx`, `AssistantEditor.tsx`, `services/api.ts`, `services/mappers.ts`.
- **APIs:** uma rota nova; nenhuma rota existente muda.
- **Custo (R-17):** cada geração faz até duas chamadas ao modelo. A rota tem a mesma autenticação do resto da API, e a descrição é limitada a 2.000 caracteres.
