# 026 — O fluxo define a tool

**Depende de:** 023, 024 · **Change OpenSpec:** [`flow-tool-sync`](../../openspec/changes/flow-tool-sync/proposal.md) · **PRD:** [14](../prds/14-flow-tool-sync.md) · **Status:** implementada na branch `feat/flow-tool-sync`; falta conferir no navegador

## Objetivo

Uma tool de fluxo tinha duas definições: o gatilho do fluxo e a `function` nas tools do assistant. Agora o fluxo é a fonte: o servidor mantém a function do assistant igual ao gatilho. E importar um fluxo de outro servidor cria as conexões que faltam, sem recriá-las à mão.

## Como fica

- O primeiro **Save** de um fluxo novo declara a tool no assistant do canal; publicar atualiza a function em todo assistant que declara o fluxo; apagar o fluxo tira a function.
- Uma function com o nome de um fluxo guarda a definição do fluxo: `{"name": "consultar_pedido"}` basta para declarar.
- Declarado e não publicado fica fora da run.
- Dois fluxos não podem usar o mesmo nome de tool (409, e o editor marca o campo).
- Na sidebar e no editor de assistant, a tool de fluxo aparece com a etiqueta `flow` e o estado, só para leitura, com um atalho para o editor do fluxo.
- O gatilho se chama **Tool (input)** e o nó final **Tool (output)**, com cor e ícone próprios.
- **Export** (menu do espaço da run) leva o que recria cada conexão, nunca o segredo. **Import** abre um passo para escolher uma conexão existente ou criar a que falta.

## Decisões

- **BREAKING** (pequeno): um fluxo despublicado deixa de voltar como tool do cliente.
- O arquivo continua JSON; arquivos antigos abrem o formulário só com nome e tipo.

## Requisitos

- [x] Ouvinte de fluxo que reescreve as functions dos assistants (`AssistantFlowSync`)
- [x] `isDraftFlow` na política de tools
- [x] Nome de tool único entre fluxos
- [x] Export e import com as conexões
- [x] Tools de fluxo só leitura na sidebar e no editor de assistant
- [ ] Conferido no navegador (import com conexão faltando, sidebar ao voltar dos canais, **Edit** do fluxo pela sidebar)
