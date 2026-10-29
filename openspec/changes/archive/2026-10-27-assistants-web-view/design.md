# Design

## Context

- **Backend:** o `AssistantRepository` já mantém os assistants em memória, na ordem de criação, e grava `data/assistants.json` inteiro a cada `save`/`delete` com `AtomicJsonFile`. O `AssistantRepositoryTest` cobre reinício, `persist=false` e ordem, mas com um assistant de poucos campos (sem descrição, `top_p`, `response_format`, e com metadata de uma chave).
- **API:** `GET /v1/assistants` (`limit` 1–100, `order`, `after`, `before`, `has_more`) e `GET /v1/assistants/{id}` já existem. A lista devolve o objeto completo de cada assistant.
- **Front:** o cliente (`services/api.ts`) faz tudo por `request()` sobre `/api`, e o proxy (Vite e nginx) repassa qualquer `/api/*` com a chave. Respostas viram tipos do front em `services/mappers.ts`, testado no Vitest. A sidebar é um componente grande (`Sidebar.tsx`) com config, tools e threads. O `HistoryView` é um painel absoluto à direita, aberto pelo `App`.

## Goals / Non-Goals

**Goals:**
- Provar por teste que o arquivo não perde nenhum campo.
- Ver, criar, editar e apagar no front, sem chamar a API na mão, tudo o que um assistant tem.
- Zero mudança no contrato `/v1`, no proxy e no código de produção do backend.

**Non-Goals:**
- Busca e filtro na lista; edição de `response_format` (o editor não o mostra, e o merge parcial o preserva).
- Fazer o chat usar o assistant por `assistant_id`: o contrato síncrono continua com estado global (modelo, prompt, registro de tools); "carregar no chat" só copia os valores para esse estado (decisão 6).

## Decisions

**1. Ler o `/v1` direto em vez de criar um endpoint para o front.**
O proxy já repassa `/api/v1/...`, e o objeto `/v1` já tem todos os campos. Um endpoint próprio (`GET /assistants` no contrato síncrono) duplicaria regras e criaria um segundo formato. Alternativa descartada: expor `updated_at` ou contadores de uso, porque mudaria o contrato OpenAI (D-21).

**2. Paginação no cliente, buscando tudo de uma vez.**
`listAssistants()` chama `?limit=100&order=desc` e, enquanto `has_more` for verdadeiro, repete com `after=<last_id>`. O backend ordena por criação, então `desc` já entrega o mais novo primeiro, sem ordenar no front. Para não entrar em laço se o backend responder errado, o laço para quando `last_id` vem vazio ou igual ao anterior. Alternativa descartada: paginação na tela, que só faz sentido com centenas de assistants, coisa que o armazenamento em arquivo não pretende atender.

**3. Detalhe por `GET /v1/assistants/{id}` no clique.**
A lista já traz o objeto completo, mas o detalhe pede de novo para mostrar o estado atual e o 404 de um assistant apagado (cenário do spec). O custo é uma chamada por clique.

**4. Tipos e mapeadores.**
`AssistantSummary` e `AssistantDetail` em `types.ts`, e `toAssistantSummary`/`toAssistantDetail` em `mappers.ts`, seguindo `toTools`. `created_at` (segundos) vira milissegundos. `toolCount` conta todas as tools. Para tools `function`, usa `function.name`, `function.description` e `function.parameters`. `raw` guarda o JSON recebido, para o bloco de "JSON completo".

**5. UI: dropdown no topo da sidebar e editor em modal (revisada em 2026-10-27).**
A primeira versão (painel somente leitura à direita, aberto por um botão) foi trocada depois da revisão da tela.
- `AssistantPicker` substitui o campo local "Assistant Name" no topo da sidebar. Ele tem:
  - um `<select>` com todos os assistants;
  - os botões criar (+), editar (✎) e apagar (🗑).

  O componente é autocontido: carrega a lista, guarda o id selecionado (com `localStorage` só como conveniência, em try/catch) e mostra os próprios erros. Assim a `Sidebar` só o inclui, e uma falha não afeta o chat (fora o carregamento da decisão 6, que é explícito). O `config.name` local deixa de ser exibido; o tipo continua, por causa do `localStorage` antigo.
- `AssistantEditor` é um modal (reusa o `Modal`) para criar e editar, com estes campos:
  - nome, descrição, modelo (`<select>` de `GET /models`, mais o modelo atual se não estiver na lista), instructions;
  - `temperature` e `top_p` (vazio = `null`);
  - tools e metadata, no `JsonEditor`.

  Na edição, o modal mostra o id com o botão de copiar e um bloco recolhível com o JSON completo, somente leitura.
- Tools são editadas como a lista no formato OpenAI (`[{"type":"function","function":{...}}]`), igual ao export. É o formato que o Node-RED e o `curl` já usam, e o backend valida as regras (tipos não suportados, schema). O front só valida que tools é um array e metadata é um objeto, ambos JSON.
- Salvar na edição manda os campos do editor no `POST /v1/assistants/{id}`. Como o backend faz merge parcial, `response_format` fica intacto por não ser enviado.
- Os erros do backend (400 com `error.message`, 404) aparecem dentro do modal ou abaixo do dropdown, não no `Toast` global.
- Apagar usa `window.confirm` com o nome e o id, igual ao padrão simples do resto do front.
- O painel `AssistantsView` e o botão 🤖 do cabeçalho são removidos.

**6. Teste de ida e volta no `AssistantRepositoryTest`.**
O teste monta um assistant com todos os campos:
- tool com `parameters` aninhados (objeto com `enum` e `required`);
- `metadata` com 16 chaves;
- `temperature`, `top_p` e `response_format` objeto.

Depois grava, reabre o repositório no mesmo `@TempDir` e compara com `isEqualTo`. Os records comparam por valor, inclusive o `JsonNode`. Um segundo caso cobre a ordem com três assistants. Se algum campo não voltar igual, a correção entra no `AssistantRepository`/`AtomicJsonFile` nesta mesma change.

6. **Selecionar carrega o assistant no chat (revisão de 2026-10-27).** Depois de conferir a tela, o usuário pediu que escolher um assistant leve o modelo, as instructions e as tools dele para o chat. O contrato síncrono não aceita modelo nem prompt por requisição, e não ganha campo novo; o front usa as rotas que já existem: `PUT /model` primeiro (é a que mais falha, e falhar antes evita estado pela metade), depois `PUT /system-prompt` e, por tool `function`, `PUT /tools/{name}` ou `POST /tools`. Nada é apagado do registro, porque ele é compartilhado; tools de sistema com o mesmo nome ficam como estão e o front avisa. O carregamento acontece ao escolher no seletor, ao salvar no editor e pelo link "Load into chat" (necessário quando só há um assistant e o `<select>` não dispara `onChange`). Recarregar a página não carrega, para não sobrescrever um prompt editado à mão. O handler fica no `App`, que já é dono de `config`, e chega ao `AssistantPicker` pela `Sidebar`.

7. **Sidebar recolhível.** Um wrapper no `App` anima a largura (`w-80` ↔ `w-0`, `transition-[width]`) e fica `inert` quando recolhido. O botão de fechar fica no cabeçalho da sidebar; o de abrir, no cabeçalho do `ChatContainer`, só quando recolhida. Estado em `localStorage` (`sidebar_open`), em try/catch.

## Risks / Trade-offs

- **Carregar muda o estado global do chat** → o prompt e o modelo do contrato síncrono são do backend inteiro; carregar um assistant troca para todos que usam o front. Igual ao botão Save do prompt que já existia; só acontece por ação explícita.

- [`instructions` com prompts reais ficam visíveis no front (R-14)] → README reforça basic auth (Q-12) antes de expor o front e `AGENT_ASSISTANTS_PERSIST=false` para dados reais (D-4).
- [Buscar todas as páginas fica lento com muitos assistants] → aceitável para o volume esperado com arquivo; se crescer, paginação na tela junto com a Q-7.
- [Sem volume na Railway, a lista some a cada deploy] → README trata o volume `/app/data` como obrigatório com `persist=true`; item no check-list para criar o volume.
- [Editar tools como JSON é menos amigável que um formulário por tool] → mantém o formato do export, que o usuário já usa no Node-RED; um formulário por tool fica para depois.
- [Qualquer pessoa com acesso ao front pode alterar e apagar assistants usados por flows em produção] → mesma mitigação do R-11/R-14: basic auth antes de expor o front.

## Migration Plan

1. Deploy normal dos dois serviços. O backend não muda, e o front novo só acrescenta chamadas `GET`.
2. Na Railway, criar o volume `/app/data` no serviço do backend antes do próximo deploy. Os assistants existentes sem volume já se perdem a cada deploy, então não há o que migrar.
3. Rollback: voltar a imagem anterior do front. O backend e os dados não são afetados.
