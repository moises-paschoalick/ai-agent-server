# Tasks

## 1. Backend: o fluxo manda na tool

- [x] 1.1 `FlowTools.isDraftFlow` e `FlowCatalog.definitionOf(name)` com a regra de D3 (publicado, nunca publicado, despublicado, rascunhos com o mesmo gatilho). Verificar com testes de unidade de `FlowToolExecutor`
- [x] 1.2 `AssistantToolPolicy` descarta functions de fluxo não publicado (D5). Verificar com teste de unidade e com um teste de run: assistant declara um rascunho e a run termina sem `requires_action`; ajustar o teste que esperava tool do cliente após despublicar
- [x] 1.3 `AssistantService.create/update` grava a definição do fluxo no lugar da enviada (D4), sem efeito com fluxos desligados. Verificar com teste de API: declarar só pelo nome, definição divergente, fluxos desligados
- [x] 1.4 `FlowToolListener` chamado por `FlowService` em criar, salvar, publicar e apagar, e `AssistantFlowSync` que regrava os assistants (D2, D3): descrição e argumentos novos na publicação, troca de nome na mesma posição sem duplicar, rascunho nunca publicado renomeado, remoção ao apagar, Save de rascunho de fluxo publicado sem efeito. Verificar com testes de unidade e um teste de API

## 2. Frontend: declarar e mostrar

- [x] 2.1 `FlowEditor`: o primeiro Save declara a tool no assistant do canal pelo nome (D6); Publish deixa de declarar; aviso de falha mantido. Verificar com teste Vitest das funções de `services/flows.ts` envolvidas
- [x] 2.2 Sidebar de tools e editor de assistant: functions de fluxo com etiqueta `flow` e estado, sem editar, com o aviso e a ação de tirar do assistant (D9). Verificar com teste Vitest da função que marca as tools de fluxo

## 3. Frontend: export e import com conexões

- [x] 3.1 `exportFlow` grava os dados da conexão sem segredo (D7). Verificar com teste Vitest: Postgres com senha e HTTP com auth `header` não levam segredo
- [x] 3.2 `importFlow` devolve `MissingConnection[]` e aceita o mapa ref → id local; arquivo antigo sem dados da conexão (D8). Verificar com testes Vitest
- [ ] 3.3 Modal **Connections to set up** no `RunWorkspace`, com "Use existing" e **Create** pelo `ConnectionForm` preenchido; Import só com todas resolvidas; cancelar não cria o fluxo (D8). Verificar com `npm run typecheck` e no navegador

## 4. Ajustes de uso

- [ ] 4.1 Ao voltar dos canais, a sidebar lê de novo o assistant selecionado e os fluxos. Verificar com `npm run typecheck` e no navegador
- [ ] 4.2 Menu sanduíche no canto superior direito do espaço de trabalho com **Export** (aba aberta) e **Import**; sem Export e sem **Remove from assistant** no editor; **Publish** em vermelho com alterações não publicadas. Verificar com `npm run typecheck` e no navegador
- [ ] 4.3 Tool de fluxo na sidebar com a ação de abrir o editor no espaço de trabalho da run de um canal do assistant, na aba do fluxo. Verificar com teste Vitest de `flowToolStates` e no navegador
- [ ] 4.4 **Tool (input)** e **Tool (output)** com nome, cor e ícone próprios no canvas, na paleta, no painel e no Debug. Verificar com `npm run typecheck` e no navegador

- [x] 4.5 Nome de tool único entre fluxos no servidor (409 em criar e salvar), aviso no editor com Test e Publish desabilitados, import renomeando para `<nome>_2`, e editor sem Save (Test e Publish salvam). Verificado com testes de API (`FlowApiTest`, `FlowToolSyncTest`) e Vitest de `namesOfOtherFlows` e `freeName`
- [x] 4.6 **Delete** no menu do espaço de trabalho da run apaga o fluxo da aba ativa (com confirmação) e a tool sai dos assistants

## 5. Documentação e verificação

- [x] 5.1 Guia de fluxos (en e pt-BR): a tool é definida só no fluxo, declaração no primeiro Save, rascunho declarado fica fora da run, o que o export leva e o passo de conexões do import; `docs/security.md` com o que vai no arquivo; coleção da API (`generate.py`) com a normalização das tools do assistant
- [x] 5.2 Testes do backend da change, `npm test`, `npm run typecheck`, `npm run build`, `openspec validate flow-tool-sync --strict`, e o compose refeito para o teste na 3001
