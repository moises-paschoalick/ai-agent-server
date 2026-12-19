# 14. O fluxo define a tool

- **Mudança:** [`flow-tool-sync`](../../openspec/changes/flow-tool-sync/proposal.md)
- **Feature:** [026](../features/026-fluxo-define-a-tool.md)
- **Origem:** conferência da [`tool-flows`](../../openspec/changes/archive/2026-12-15-tool-flows/proposal.md): a mesma tool tinha duas definições
- **Branch:** `feat/flow-tool-sync` (sobre `feat/run-log`)
- **Depende de:** [`table-viewer`](12-table-viewer.md) (espaço de trabalho da run e campos `provider`/`transaction_pooler` levados no export)

## História

Como quem configura um assistant com fluxos, quero que o fluxo seja o único lugar onde se define a tool (nome, descrição e argumentos), para não ter duas definições que divergem; e quero importar um fluxo de outro servidor sem recriar as conexões à mão.

## Andamento

- [x] Proposta
- [x] Specs, design e tasks (`/opsx:propose flow-tool-sync`)
- [x] Implementação do backend e da maior parte do front (`/opsx:apply flow-tool-sync`)
- [ ] Conferência no navegador: passo de conexões do import, sidebar ao voltar dos canais, menu Export/Import, **Edit** da tool de fluxo na sidebar, **Tool (input)**/**Tool (output)**
- [ ] Arquivamento (`/opsx:archive flow-tool-sync`)

## Itens do PRD

- [x] A function de um fluxo nas tools de um assistant é uma cópia mantida pelo servidor
- [x] O primeiro **Save** de um fluxo novo declara a tool no assistant do canal
- [x] Publicar atualiza a function em todo assistant que declara o fluxo (inclusive numa troca de nome)
- [x] Criar ou editar um assistant com uma function de mesmo nome de um fluxo grava a definição do fluxo
- [x] Apagar um fluxo tira a function dos assistants
- [x] Declarado e não publicado fica fora da run (antes virava tool do cliente e a run esperava em `requires_action`)
- [x] Dois fluxos não podem ter o mesmo nome de tool (409)
- [x] Na sidebar e no editor de assistant, tool de fluxo é só leitura, com a etiqueta `flow` e o estado
- [x] Export leva o que recria a conexão (sem senha, token ou valor de header de auth)
- [x] Import abre um passo para escolher ou criar cada conexão que falta

## Decisões

- [x] **BREAKING** (pequeno): um fluxo despublicado não volta a ser tool do cliente
- [x] O formato do arquivo continua JSON; YAML fica para outra mudança
- [x] Arquivos antigos (só id, nome e tipo da conexão) abrem o formulário com o nome e o tipo

## Como conferir

- [ ] Criar um fluxo pelo espaço da run e salvar: o assistant do canal passa a declarar a tool
- [ ] Mudar a descrição do fluxo e publicar: a sidebar mostra a descrição nova
- [ ] Despublicar: a tool aparece como "not published" e o modelo não a recebe
- [ ] Exportar um fluxo com conexão Postgres, apagar a conexão e importar: o passo de conexões aparece com o formulário preenchido, pedindo só a senha
