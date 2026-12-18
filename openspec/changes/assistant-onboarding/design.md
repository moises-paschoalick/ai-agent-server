# Design

## Context

- O **System prompt** da sidebar já edita as instructions do assistant selecionado: guarda um rascunho e salva com `POST /v1/assistants/{id}` só com `instructions`. Com "No assistant", edita o prompt global (`PUT /system-prompt`).
- O `AssistantEditor` tem um formulário único para criar e editar, com o campo de instructions, o JSON de tools, as caixas de system tools, **Generate tool**, metadata, `temperature`, `top_p` e **Parallel tool calls**.
- O aviso de conversa nova (`NewChatNotice`) é disparado hoje pelo `onSaved` do editor, que informa se as instructions mudaram.
- `ToolGenerator` (`POST /tools/generate`) pede uma tool ao modelo, valida com as regras do catálogo (nome, nomes reservados de sistema/internas/fluxos, schema) e tenta uma segunda vez com o motivo.
- Tools de sistema são declaradas no assistant como `{"type":"function","function":{"name":"<nome>"}}`. Tools de fluxo publicadas são declaradas com a definição do fluxo e mantidas em sincronia pelo servidor.

## Goals / Non-Goals

**Goals:**
- Um só lugar para editar instructions: o System prompt.
- Criar um assistant a partir de nome e objetivo, com instructions e tools propostas pelo modelo e revisadas antes de gravar.

**Non-Goals:**
- Editar as instructions na revisão: elas são só leitura ali e se editam depois no System prompt.
- Editar as tools propostas campo a campo na revisão: dá para tirar; ajustar é pelo editor depois de criar.
- Mudar a API `/v1/assistants`.

## Decisions

### D1. `POST /assistants/generate`, num `AssistantGenerator` ao lado do `ToolGenerator`

O pedido é `{name, description, model?}` e a resposta `{instructions, tools}` no formato OpenAI. O prompt de sistema lista os fluxos publicados e as tools de sistema (nome e descrição) e pede um único objeto JSON:

```json
{"instructions": "...", "tools": [{"use": "consultar_pedido_loja"}, {"name": "...", "description": "...", "parameters": {}}]}
```

- `{"use": X}` reaproveita uma tool que existe: um fluxo publicado vira a definição do fluxo; uma tool de sistema vira `{"type":"function","function":{"name":X}}`. `use` com um nome que não existe é resposta inválida.
- Uma tool nova passa pela mesma checagem do `ToolGenerator`. Essa checagem sai do `parse` dele para um método compartilhado, sem mudar o comportamento de `/tools/generate`.
- Nomes repetidos na proposta, instructions vazias ou ausentes e JSON fora do formato são resposta inválida: uma nova tentativa com o motivo e, falhando de novo, 502 (`LlmUpstreamException`), como no gerador de tools.
- Rota fora de `/v1`, como `/tools/generate`: é uma ajuda da tela, não faz parte do contrato da OpenAI. Usa a mesma autenticação das outras rotas.

*Alternativa:* chamar `POST /tools/generate` uma vez por tool, a partir do front. Descartada: o modelo não saberia quais tools as instructions citam, e seriam várias chamadas pagas.

### D2. Editor com dois modos

- **Criar:** `AssistantOnboarding`, com dois passos no mesmo modal: onboarding (nome, descrição, modelo, **More settings**) e revisão. A descrição digitada também vai como `description` do assistant, cortada em 512 caracteres (limite da OpenAI).
- **Editar:** o formulário atual sem o campo de instructions. `AssistantForm` perde `instructions`; `fromAssistantForm` deixa de enviar `instructions`, e o backend mantém o valor atual quando o campo está ausente. **Edit instructions** chama `onEditInstructions`, que fecha o editor e pede à sidebar para abrir o modal do System prompt.
- A origem de cada tool na revisão (nova, fluxo, sistema) é calculada no front, comparando o nome com as system tools de `GET /tools` e com os fluxos publicados.

### D3. Abrir o System prompt de fora da sidebar

O estado do modal do System prompt continua na `Sidebar`; ela passa a receber um contador `openInstructions` vindo do `App`. Quando o contador muda, a sidebar abre o modal com o rascunho do assistant selecionado e abre a própria sidebar, se estiver fechada.

*Alternativa:* subir o estado do modal para o `App`. Descartada: mexe em mais código para o mesmo efeito.

### D4. O aviso de conversa nova sai do editor e vai para o salvar do System prompt

O `App` já faz o `POST /v1/assistants/{id}` das instructions pela sidebar. Ali ele compara as instructions anteriores com as salvas e, havendo conversa aberta, mostra o `NewChatNotice`. O `onSaved` do editor volta a receber só o assistant.

## Risks / Trade-offs

- **Proposta genérica ou errada** → a revisão mostra tudo antes de gravar, **Generate again** pede outra, e tudo continua editável depois. A pessoa precisa ler a proposta.
- **Custo** → cada **Generate** é uma ou duas chamadas ao modelo escolhido. O botão fica desabilitado enquanto uma geração está em andamento.
- **Instructions longas** → o System prompt já é um modal com área grande; não há limite novo.
- **Quem editava instructions no editor** → passa a usar o System prompt. O atalho **Edit instructions** e o guia explicam a mudança.
