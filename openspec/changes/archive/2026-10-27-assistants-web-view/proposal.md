# Proposal

## Why

Assistants são cadastrados pelo `/v1` (Node-RED, `curl`, script de setup), mas o front não mostra nenhum deles: para saber o `assistant_id`, o modelo, as instructions ou as tools de um assistant é preciso chamar a API na mão. Além disso, na Railway não há volume em `/app/data`, então cada redeploy apaga o `assistants.json`. Ver `docs/features/013-assistants-no-front.md` e o master spec (D-20, D-21, Fase 10).

Decisões:
- **D-20:** o armazenamento continua no arquivo `data/assistants.json` (`AssistantRepository`), com volume persistente; banco fica para a Q-7.
- **D-21:** o front lê os assistants direto de `GET /v1/assistants` e `GET /v1/assistants/{id}` pelo proxy `/api` e faz o CRUD pelas mesmas rotas (`POST`, `POST /{id}`, `DELETE /{id}`). O contrato `/v1` não ganha campo nem rota. Revisada em 2026-10-27: a primeira versão era somente leitura, num painel à direita; depois da revisão da tela, o usuário pediu um dropdown na sidebar e o CRUD.

## What Changes

- **Backend (só testes):** um teste de ida e volta prova que todos os campos de um assistant (incluindo tools com `parameters` aninhados, `metadata` com 16 chaves, `temperature`, `top_p` e `response_format` objeto) voltam iguais depois de recarregar o arquivo. Nenhuma mudança de código de produção é esperada; se o teste achar um campo perdido, a correção entra aqui.
- **Front:**
  - `apiService.listAssistants()` percorre todas as páginas de `/api/v1/assistants`; `getAssistant`, `createAssistant`, `updateAssistant` e `deleteAssistant` completam o CRUD;
  - mapeadores para os tipos `AssistantSummary` e `AssistantDetail`, e do formulário para o corpo do `/v1`;
  - no topo da sidebar, um dropdown com todos os assistants (no lugar do campo local "Assistant Name") e as ações criar, editar e apagar (com confirmação);
  - criar e editar abrem um editor em modal com todos os campos; o chat continua no contrato síncrono, sem relação com o assistant selecionado.
- **Documentação:** README do monorepo (tela de assistants; volume `/app/data` obrigatório na Railway com `AGENT_ASSISTANTS_PERSIST=true`) e `frontend/README.md`.

Fora desta change:
- PostgreSQL;
- persistência de threads e runs;
- usar um assistant do `/v1` no chat do front, que continua no contrato síncrono (Q-1).

## Capabilities

### New Capabilities

Nenhuma.

### Modified Capabilities

- `web-frontend`: assistants na sidebar: dropdown com a lista e CRUD pelo `/v1`, via proxy, separado do chat.
- `v1-assistants`: a persistência passa a exigir que todos os campos do assistant sobrevivam ao reinício, não só a existência do id.

O volume na Railway é documentação de operação. O comportamento do `delivery` (dados num diretório montável, volume no compose) já cobre isso, e esse spec não muda.

## Impact

- **Código:** `frontend/services/api.ts`, `frontend/services/mappers.ts`, `frontend/types.ts`, `frontend/components/Sidebar.tsx`, `frontend/App.tsx`; novos `frontend/components/AssistantPicker.tsx` e `frontend/components/AssistantEditor.tsx`; testes em `frontend/services/*.test.ts` e `backend/src/test/java/com/agentcore/assistants/AssistantRepositoryTest.java`.
- **APIs:** nenhuma mudança; o front passa a ser cliente de `GET`/`POST /v1/assistants` e `GET`/`POST`/`DELETE /v1/assistants/{id}`.
- **Dependências:** nenhuma nova.
- **Operação:** criar o volume `/app/data` no serviço do backend na Railway.
- **Segurança (R-14):** as `instructions` ficam visíveis para quem acessa o front. Mitigação: basic auth antes de expor o front (Q-12); dados reais com `AGENT_ASSISTANTS_PERSIST=false` (D-4).
