# Proposal

## Why

As instructions de um assistant aparecem em dois lugares: no **System prompt** da sidebar e no editor do assistant. Dois campos para o mesmo texto confundem: não fica claro qual vale, e o aviso de conversa nova só existe num deles. Além disso, criar um assistant começa por um formulário vazio, sem ajuda para escrever as instructions nem as tools.

## What Changes

- **Instructions só no System prompt.** O editor do assistant deixa de ter o campo de instructions. Na edição, ele mostra um atalho que fecha o editor e abre o System prompt do assistant.
- **Onboarding ao criar um assistant.** O editor de criação começa pedindo o nome, o que o assistant vai fazer e o modelo. **Generate** pede ao modelo uma proposta de instructions e tools. A pessoa revisa a proposta (as instructions só para leitura, as tools podendo ser tiradas) e **Create** salva o assistant. **Start blank** cria só com o nome, sem chamar o modelo.
- **Geração de assistant no backend.** Rota nova que devolve instructions e tools a partir do nome e da descrição, sem gravar nada, no mesmo estilo de `POST /tools/generate`. A proposta pode usar fluxos publicados e tools de sistema que já existem, e criar tools novas.
- **Aviso de conversa nova no System prompt.** O aviso que hoje aparece ao salvar instructions no editor passa a aparecer ao salvar o System prompt de um assistant com uma conversa aberta.

**Fora do escopo** (ficam para uma change seguinte): guia do primeiro uso, assistant de exemplo e o fim da opção "No assistant". O prompt global continua editado pelo System prompt com "No assistant" selecionado. A API `/v1/assistants` não muda: `instructions` continua aceito em criar e editar.

## Capabilities

### New Capabilities
- `assistant-generator`: proposta de instructions e tools de um assistant a partir do nome e do que ele vai fazer, sem salvar nada.

### Modified Capabilities
- `web-frontend`: editor de assistant sem instructions, onboarding na criação, atalho para o System prompt e aviso de conversa nova ao salvar o System prompt.

## Impact

- **Backend:** `POST /assistants/generate`, ao lado do gerador de tools, usando as mesmas regras de nome de tool.
- **Front:** `AssistantEditor` (criação em dois passos; edição sem instructions), `AssistantPicker`, `Sidebar` (abrir o System prompt pelo atalho; aviso ao salvar) e `App`.
- **Docs:** guia de assistants (en/pt) e coleção da API.
- **Custo:** cada **Generate** é uma chamada paga ao modelo escolhido, com uma nova tentativa quando a resposta vem inválida.
