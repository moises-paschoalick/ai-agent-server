# 016 — Gerador de tools com o modelo

**Fase:** 13 · **Depende de:** 015 · **Change OpenSpec sugerida:** `tool-generator`
**Fonte:** `docs/prds/master-spec.md` §3 (D-26), §4 Fase 13, §11, §16 (CA-18), §18 (R-17)

## Objetivo

Escrever o JSON Schema de uma tool à mão é a parte chata de montar um assistant. Com esta fase, quem cria a tool só descreve em texto o que ela faz ("consulta o status de um pedido pelo número"), clica em **Gerar** e recebe nome, descrição e parâmetros prontos para revisar. A geração usa o modelo atual: o do assistant em edição ou, sem assistant, o modelo global do chat.

## Situação atual

- **Sidebar:** o "Adicionar tool" abre um modal com nome, descrição e o JSON dos parâmetros, tudo escrito à mão. Com um assistant selecionado, a tool vai para ele; sem assistant, para o catálogo `/tools`.
- **Editor de assistant (✎):** as tools ficam num único JSON no formato da OpenAI (`[{"type":"function","function":{...}}]`), mais as caixas de seleção das system tools (015).
- **Backend:** o `SchemaValidator` já valida nome e parâmetros de uma tool, e o `LlmGateway` chama qualquer modelo configurado.

## Escopo

**Dentro:**
- **Rota nova `POST /tools/generate`** no contrato síncrono, com a mesma autenticação de `/tools`:
  - corpo `{"description", "model"?}`; resposta 200 `{"name", "description", "parameters"}`, no mesmo formato de uma tool do catálogo;
  - nada é gravado: a resposta é só uma sugestão;
  - `model` vazio usa o modelo global (`GET /model`); modelo inválido → 400;
  - `description` obrigatória, até 2.000 caracteres → senão 400.
- **Validação da resposta do modelo:**
  - o nome segue a regra das tools (`^[a-zA-Z0-9_-]{1,64}$`) e não pode ser o de uma system tool;
  - os parâmetros passam pelo `SchemaValidator`, com `type: object` na raiz;
  - se a resposta não for válida, o backend tenta mais uma vez, mandando o erro para o modelo; na segunda falha, 502 `server_error` com o motivo.
- **Front — sidebar:** no modal de nova tool, um campo "What should the tool do?" e o botão **Generate**. O resultado preenche nome, descrição e parâmetros, que continuam editáveis; salvar segue o fluxo de hoje.
- **Front — editor de assistant:** botão **Generate tool** junto do JSON de tools. Ele abre um painel com o campo de descrição, o JSON gerado (já no formato da OpenAI, editável) e o botão **Add**, que acrescenta a tool ao JSON de tools. Nome repetido não entra.
- **Modelo usado:**
  - no editor de assistant, o modelo do formulário;
  - na sidebar com assistant, o modelo do assistant;
  - na sidebar sem assistant, o modelo global.
- **Testes:** MockMvc da rota com o LLM falso e Vitest do cliente e da inclusão no JSON.

**Fora:**
- gravar a tool sem revisão;
- gerar a implementação da tool (o código que o cliente executa, como um flow do Node-RED);
- editar uma tool existente com o modelo ("acrescente o parâmetro X");
- guardar o histórico das gerações.

## Requisitos

| ID | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-G01 | Rota de geração | `POST /tools/generate {"description":"consulta o status de um pedido pelo número"}` → 200 `{name, description, parameters}`; `GET /tools` não muda; nenhuma conversa é criada |
| RF-G02 | Modelo | `model` informado é o usado na chamada; vazio usa o modelo global; modelo que não resolve → 400 sem chamar o LLM |
| RF-G03 | Validação da entrada | `description` ausente, vazia ou com mais de 2.000 caracteres → 400 sem chamar o LLM |
| RF-G04 | Validação da resposta | Nome inválido, nome de system tool, JSON quebrado ou schema inválido → uma nova tentativa com o erro; segunda falha → 502 `server_error` com o motivo. Texto com cerca de código (` ```json `) é aceito |
| RF-G05 | Erros do LLM | Timeout, rate limit e erro do provedor seguem o mapeamento do `/chat` (504, 429, 502) |
| RF-G06 | Sidebar | Modal de nova tool com descrição e **Generate**; o resultado preenche nome, descrição e parâmetros editáveis; erro aparece no modal sem apagar o que foi digitado |
| RF-G07 | Editor de assistant | **Generate tool** abre o painel com descrição, JSON gerado editável e **Add**; **Add** acrescenta ao JSON de tools; nome repetido ou JSON de tools inválido mostram o motivo e não acrescentam |
| RF-G08 | Testes | MockMvc: RF-G01 a RF-G05 com o LLM falso (inclusive a nova tentativa). Vitest: cliente da rota e inclusão no JSON de tools |
| RF-G09 | Documentação | README do monorepo (contrato síncrono), `frontend/README.md` e master spec §11 |

## Detalhes

**Pedido ao modelo** (system prompt fixo, em inglês, mais a descrição do usuário):
- responder só com um objeto JSON `{"name", "description", "parameters"}`, sem texto em volta;
- `name` em snake_case, verbo + objeto (`get_order_status`);
- `description` dizendo quando o modelo deve chamar a tool; nome, descrição e parâmetros em inglês, mesmo com o pedido em outro idioma;
- `parameters` como JSON Schema `type: object`, cada propriedade com `type` e `description`, `required` só com o que a tool não pode adivinhar, `enum` quando os valores forem fechados;
- nomes reservados: os das system tools.

**Fluxo:**

```
POST /tools/generate {description, model?}
  valida description e resolve o modelo (400 antes de chamar o LLM)
  LlmGateway.chat(model, [system, user(description)])   sem tools
  extrai o objeto JSON (aceita ```json ... ```)
  valida nome + parâmetros
     ok    → 200 {name, description, parameters}
     falha → nova chamada com [..., assistant(resposta), user("invalid: <motivo>, answer again")]
             falha de novo → 502 server_error "The model did not return a valid tool: <motivo>"
```

**Exemplo:**

```json
POST /tools/generate {"description":"consulta o status de um pedido pelo número"}

{"name":"get_order_status",
 "description":"Consulta o status atual de um pedido pelo número.",
 "parameters":{"type":"object",
   "properties":{"order_id":{"type":"string","description":"Número do pedido, por exemplo A-1001"}},
   "required":["order_id"]}}
```

No editor de assistant, a mesma resposta vira `{"type":"function","function":{...}}` antes de entrar no JSON de tools.

## Critérios de aceite globais cobertos

- **CA-18:** no front, com um assistant selecionado, gerar uma tool a partir de "consulta o status de um pedido pelo número", adicioná-la e salvar. Uma mensagem como "qual o status do pedido A-1001?" leva a um `tool_call` dessa tool com o número `A-1001` no parâmetro gerado (o nome do parâmetro é escolha do modelo, por exemplo `numero_pedido`).

## Arquivos afetados

- **backend:**
  - novos: `tools/ToolGenerator` (prompt, extração, validação e nova tentativa) e `ToolGeneratorTest`;
  - alterados: `ToolController` (`POST /tools/generate`).
- **front:**
  - novo: `components/ToolGenerator.tsx` (campo, botão, carregando e erro);
  - alterados: `Sidebar.tsx`, `AssistantEditor.tsx`, `services/api.ts`, `services/mappers.ts` e testes.
- **docs:** `README.md`, `frontend/README.md`.
- **specs:** `tool-registry` (geração de tool) e `web-frontend` (gerar na sidebar e no editor).

## Riscos

- **R-17:** cada geração é uma chamada paga ao modelo, e qualquer um com acesso ao front pode chamar a rota. Mitigação: a mesma autenticação do resto da API, descrição limitada a 2.000 caracteres e no máximo duas chamadas por geração.
- **Tool plausível mas errada:** o modelo pode inventar parâmetros. Mitigação: a tool nunca é gravada sem revisão, e o JSON fica editável antes de salvar.
