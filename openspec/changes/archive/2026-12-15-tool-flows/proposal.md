# Proposal

## Why

Hoje toda tool criada pelo usuário é executada por fora: a run para em `requires_action` e alguém (Node-RED, n8n, um script) precisa mandar o resultado pela API. No canal Telegram, isso significa que o contato fica sem resposta até uma pessoa preencher o resultado na tela **Channels**, ou até a run expirar. A ideia é que, no diagrama do canal, quem abre o nó **2. Run** consiga montar ali mesmo um fluxo que chama uma API REST ou consulta o Postgres, e o assistant passe a responder com esses dados sozinho. Esta change entrega isso a partir da feature 023 ([`docs/features/023-tool-calling-edit-flow.md`](../../../docs/features/023-tool-calling-edit-flow.md)): o motor de fluxos, os nós HTTP e Postgres, e o editor aberto pelo nó da run, sem código executado no servidor.

## What Changes

- **Fluxos de tool:** um novo recurso `/flows`. Um fluxo é um grafo de nós ligados por fios, no estilo do Node-RED: um objeto `msg` passa de nó em nó, e cada nó pode ter várias saídas e uma porta de erro.
  - **Um fluxo, uma tool:** o nó gatilho **Tool** define o nome, a descrição e os argumentos. Os argumentos chegam validados em `msg.payload`.
  - **Nós desta change:** Tool (gatilho), **HTTP request**, **Postgres**, **Switch**, **Set** e **Tool output**.
  - **Expressões de caminho** `{{msg.payload.id}}` e `{{env.NOME}}` nos campos dos nós, sem código.
  - **Rascunho e publicação:** o fluxo é salvo como rascunho e publicado como versão numerada. Só a versão publicada atende runs.
  - **Teste:** executa o rascunho com argumentos de exemplo, sem afetar runs reais, e mostra o resultado de cada nó.
  - **Execuções:** cada execução grava o caminho percorrido, com a entrada, a saída, a duração e o erro de cada nó. Há retenção, porque os dados podem ser pessoais.
- **Conexões:** um recurso `/flow-connections` com dois tipos.
  - **HTTP:** `baseUrl`, autenticação (nenhuma, Bearer, Basic ou header) e headers fixos.
  - **Postgres:** host, porta, banco, usuário, senha e modo SSL.
  - Os segredos são cifrados com o `SecretCipher` (a mesma chave dos tokens do Telegram) e nunca voltam pela API, pelos logs, pelo `msg` ou pelo detalhe da execução. Cada conexão tem um teste.
- **Nó Postgres:** SQL com parâmetros nomeados (`:id`), preenchidos por expressões e nunca por texto montado. Vem em modo somente leitura por padrão, com timeout e limite de linhas. Uma conexão para o próprio banco do Agent Server é recusada.
- **Proteção contra SSRF no nó HTTP:** o host é resolvido antes da chamada e a conexão usa o IP conferido. IPs privados, de loopback, link-local (incluindo `169.254.169.254`) e não roteáveis são bloqueados, também a cada redirecionamento. `AGENT_FLOWS_ALLOWED_HOSTS` abre exceções.
- **Execução pelo motor:** um assistant que declara uma function com o nome de um fluxo publicado tem essa tool executada no servidor, como as system tools e as internas.
  - Se todas as chamadas do turno forem do servidor, a run segue sem passar por `requires_action`. Isso vale nas runs do `/v1`, no `/chat` com `assistant_id` e no canal Telegram.
  - Numa execução mista, a run para em `requires_action` só com as chamadas do cliente.
  - Um erro do fluxo volta ao modelo como `{"error": "..."}`, e a conversa segue.
- **Tela:**
  - O nó **2. Run** do diagrama do canal mostra quantos fluxos o assistant tem. A configuração da etapa lista esses fluxos, com o estado de cada um, e tem o botão **Add flow**.
  - **Editor de fluxo:** abre a partir dessa lista, num canvas do React Flow editável. Tem uma paleta com os nós desta change, a configuração do nó selecionado num painel lateral e conexões criadas ali mesmo. Os botões **Test** e **Publish** ficam no topo.
  - **Publish** liga a tool ao assistant do canal, declarando a function nele. **Remove from assistant** desfaz a ligação.
  - **Test** pede os argumentos num formulário e pinta cada nó com o resultado.
  - Uma aba lista as execuções e mostra o caminho de cada uma no canvas.
- **Limites:** tempo total do fluxo, passos por execução (contra ciclos), tamanho do `msg`, tamanho e timeout da resposta HTTP, timeout e linhas do Postgres, e execuções simultâneas.
- **Catálogo:** `GET /tools` lista os fluxos publicados com `kind` `flow`. O nome de um fluxo fica reservado no catálogo.
- **Desligar tudo:** `AGENT_FLOWS_ENABLED=false` desliga a edição e a execução de fluxos, e a tela esconde o que é de fluxo.

Fora desta change:
- nó **Function** (JavaScript com GraalJS), que depende de decidir quem pode pôr código no servidor;
- contexto do fluxo (`flow.get`/`flow.set`);
- exportar e importar fluxos;
- outros gatilhos (HTTP de entrada, agenda, Telegram como gatilho);
- outros bancos (MySQL, Mongo);
- fluxos no `/chat` sem assistant.

## Capabilities

### New Capabilities

- `tool-flows`: o recurso de fluxos e de conexões: o modelo do grafo, a validação, rascunho, publicação e versões, os nós desta change e suas regras, as expressões, a proteção contra SSRF, os limites, o teste e o registro das execuções.

### Modified Capabilities

- `agent-engine`: o motor executa no servidor as tools de fluxo declaradas pelo assistant, no mesmo turno das system tools e das internas; o fim em `requires_action` passa a considerar só as chamadas do cliente.
- `tool-registry`: a listagem inclui os fluxos publicados com `kind` `flow`; o nome de um fluxo fica reservado no catálogo.
- `audit-log`: `tool_call` ganha o tipo `flow`, com a duração; a criação, edição, publicação e remoção de fluxos e conexões geram eventos, sem segredos.
- `persistence`: fluxos, conexões e execuções ficam no banco com `postgres` e em arquivos de `data/` com `memory` (execuções só na memória).
- `web-frontend`: o nó **2. Run** mostra os fluxos do assistant, e um editor de fluxo, aberto pela etapa da run, permite montar, testar, publicar e acompanhar fluxos.

## Impact

- **Backend:**
  - Novo pacote `flows`: modelo, validação, motor, nós, expressões, conexões, guarda de SSRF, pools do Postgres, execuções e controllers.
  - Alterados:
    - `AgentRunner`: terceiro tipo de tool executada no servidor.
    - `AssistantToolPolicy` e `RunConfig`: seleção de fluxos.
    - `ToolService` e `ToolKind`: listagem e nome reservado.
    - `AuditEvent`: tipo `flow` e eventos de fluxo.
    - `StoreConfiguration`: stores de fluxo.
- **Banco:** migração `V6__flows.sql` com `flows`, `flow_connections` e `flow_executions`.
- **Dependências:**
  - `org.apache.httpcomponents.client5:httpclient5`, com a versão gerenciada pelo Spring Boot. O `HttpClient` do Java não aceita um resolvedor de DNS por cliente, e sem ele a checagem de SSRF e a conexão usariam consultas de DNS diferentes (ver design D6).
  - O driver do PostgreSQL e o HikariCP já estão no projeto. O driver passa de `runtimeOnly` para `implementation`, porque o nó monta a configuração do pool com ele.
- **Front:**
  - Novos: `FlowEditor` (canvas editável, paleta, painel do nó, teste, execuções), `services/flows.ts` com o mapeamento entre o grafo da API e o do React Flow, e os tipos.
  - Alterados: `services/flow.ts` (linha de fluxos no nó da run) e `ChannelEditor` (lista de fluxos na etapa da run).
  - Nenhuma dependência nova: o `@xyflow/react` já está no projeto.
- **API:** `/flows` e `/flow-connections`, com a mesma autenticação das outras rotas. Hoje qualquer chave é administradora, então quem tem uma chave, ou quem abre o playground, pode criar fluxos que chamam APIs e bancos (risco R7 de `docs/security.md`). `AGENT_FLOWS_ENABLED=false` é a saída para quem não aceita isso até o P4.
- **Configuração:** `AGENT_FLOWS_ENABLED`, `AGENT_FLOWS_ALLOWED_HOSTS`, `AGENT_FLOWS_ENV`, `AGENT_FLOWS_EXECUTION_RETENTION` e os limites, em `application.properties` e `.env.example`.
- **Docs:** coleção da API (`docs/collection/`), um guia em `docs/guide/` com um exemplo completo, e a seção de riscos de `docs/security.md`.
