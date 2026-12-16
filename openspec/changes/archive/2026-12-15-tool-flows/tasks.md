# Tasks

## 1. Modelo, configuração e armazenamento

- [x] 1.1 Criar o pacote `flows` com `FlowGraph`, `Node` (com `position`), `Edge`, `Flow`, `FlowVersion` e `FlowConnection` (tipos `http` e `postgres`) (design D1, D7) e `FlowSettings` com `agent.flows.*` em `application.properties` e a checagem na subida (design D9); verificar com testes de contexto: padrões carregados, e limite zero ou negativo, `ALLOWED_HOSTS` com curinga ou retenção inválida impedem a subida com mensagem que cita a variável
- [x] 1.2 `FlowStore`, `FlowConnectionStore` e `FlowExecutionStore` com as implementações `Memory` (`data/flows.json`, `data/flow-connections.json` com `AtomicJsonFile`, execuções num buffer limitado) e o decorador do `ConversationStore` que apaga as execuções da thread (design D8); verificar com testes unitários de gravação, releitura do arquivo, limite do buffer e remoção junto com a thread
- [x] 1.3 Migração `V6__flows.sql` e as implementações `Postgres` dos três stores, ligadas no `StoreConfiguration`, e a importação de `data/` no `FileImporter` (design D8); verificar com testes Testcontainers: ida e volta de fluxo com versões, conexão com segredo cifrado, execução apagada em cascata com a thread, importação em tabelas vazias e cenários da spec `persistence`
- [x] 1.4 Documentar as variáveis `AGENT_FLOWS_*` em `.env.example`, com o aviso de que os fluxos chamam APIs e bancos, e conferir que o arquivo continua sem valores reais

## 2. Motor de fluxos e nós sem rede

- [x] 2.1 `FlowNodeType`, `NodeResult`, `NodeContext` e o registro por tipo; a validação do grafo (tipos, ids, fios, portas, schema do gatilho pelas regras do catálogo) e a checagem de publicação (Tool output alcançável) (design D2); verificar com testes unitários para cada cenário de "Validação do grafo" e "Publicação"
- [x] 2.2 Expressões `{{msg...}}` e `{{env...}}` com o parser de caminhos, tipo mantido no campo inteiro, texto quando misturado, vazio para caminho inexistente e `env` restrito a `AGENT_FLOWS_ENV` (design D5); verificar com testes unitários dos cenários de "Expressões", inclusive índices e caminhos com `-`
- [x] 2.3 Nós Tool, Set, Switch (os 14 operadores, modos "primeira" e "todas", `else` só no fim) e Tool output; verificar com testes unitários por nó, incluindo `between 200 299` com 200 e 500 e o caso sem regra que casa
- [x] 2.4 `FlowExecutor` em fila: validação dos argumentos, cópia do `msg` por fio, porta de erro, primeiro Tool output vence, fim sem resultado, limites de tempo, passos e tamanho, semáforo de execuções simultâneas, cancelamento antes de cada nó e o registro dos passos (design D3); verificar com testes unitários: ciclo para em 200 passos, argumento obrigatório ausente, erro sem porta vira `{"error":...}`, cancelamento interrompe antes do próximo nó, a 21ª execução espera

## 3. HTTP, SSRF e conexões HTTP

- [x] 3.1 Adicionar `org.apache.httpcomponents.client5:httpclient5` sem versão no `build.gradle` (BOM do Spring Boot) e criar o cliente do pacote `flows` com `GuardedDnsResolver`, redirecionamentos desligados e sem proxy do sistema (design D6); verificar com `./gradlew dependencies` mostrando a versão do BOM e testes unitários do resolvedor para loopback, `10/8`, `172.16/12`, `192.168/16`, `169.254.169.254`, `100.64/10`, `::1`, `fc00::/7`, `fe80::/10`, IPv4 mapeado em IPv6, host com um endereço público e um privado, e host de `AGENT_FLOWS_ALLOWED_HOSTS`
- [x] 3.2 Nó HTTP request: os quatro métodos, headers, corpo com expressões, timeout, 4xx e 5xx pela porta 0, JSON pelo content-type, limite de bytes, checagem de IP direto na URL e redirecionamentos seguidos à mão com a mesma checagem (design D6); verificar com testes usando um servidor HTTP local liberado por `ALLOWED_HOSTS` (404 pela porta 0, timeout pela porta de erro, 5 MB recusados) e testes de bloqueio para `http://169.254.169.254/` e para um 302 que aponta para `127.0.0.1`
- [x] 3.3 Conexões HTTP: segredo cifrado pelo `SecretCipher`, edição que mantém o segredo, `secret_set` na resposta, uso no nó HTTP (`baseUrl` + caminho, Bearer, Basic e header), teste com `GET` e a máscara do segredo no detalhe, no resultado e nos logs (design D7); verificar com testes: a resposta da API não tem o token, o arquivo de `memory` não tem o token aberto, e uma API que ecoa o `Authorization` aparece mascarada no detalhe

## 4. Postgres

- [x] 4.1 Passar `org.postgresql:postgresql` para `implementation`; conexões Postgres (host, porta, banco, usuário, senha cifrada, modo SSL), teste com `select 1`, recusa do banco do próprio servidor ao salvar e ao executar, e o cache de pools com fechamento na edição, na remoção e no desligamento (design D11); verificar com testes Testcontainers: teste de conexão ok e com senha errada (sem a senha na mensagem), conexão igual ao `DATABASE_URL` recusada, pool fechado depois de editar
- [x] 4.2 Nó Postgres: SQL com `:nome`, parâmetros por expressão, `{{` recusado no SQL, transação somente leitura por padrão, `statement_timeout`, `max-rows` com `msg.truncated`, linhas para consulta e `rowCount` para comando, e a conversão de tipos (design D11); verificar com testes Testcontainers para os cenários de "Nó Postgres" e "Postgres somente leitura por padrão": injeção pelo parâmetro devolve lista vazia, `delete` em modo somente leitura falha sem apagar, `pg_sleep` passa do timeout, `numeric`, `timestamptz`, `jsonb` e arrays convertidos

## 5. API de fluxos e conexões

- [x] 5.1 `FlowController`: `POST/GET/PUT/DELETE /flows`, `POST /flows/{id}/publish` e `/unpublish`, com versões, nome livre no catálogo (409) e eventos de auditoria `flow_*` (design D1, D10); verificar com testes de controller para os cenários de "Cadastro de fluxos", "Publicação", "Despublicação e remoção" e "Eventos de alteração de fluxos"
- [x] 5.2 `POST /flows/{id}/test` com os argumentos salvos no fluxo, e `GET /flows/{id}/executions` (filtro `status=error`) e `GET /flows/{id}/executions/{execution_id}`; verificar com testes de controller: teste com erro no HTTP mostra o passo e não muda nenhuma run, e o detalhe lista os passos em ordem com a porta do Switch
- [x] 5.3 `FlowConnectionController`: CRUD dos dois tipos, `POST /flow-connections/{id}/test` e 409 para conexão em uso, listando os fluxos; eventos `flow_connection_*`; verificar com testes de controller dos cenários de "Conexões" e "Segredos das conexões"
- [x] 5.4 `AGENT_FLOWS_ENABLED=false`: as rotas respondem 404 e o executor não oferece nem executa fluxos (design D9); verificar com teste de contexto com a variável desligada
- [x] 5.5 `FlowRetentionJob` com a limpeza diária das execuções; verificar com teste unitário com relógio fixo: as mais velhas que o prazo somem e as outras ficam

## 6. Motor do agente e catálogo

- [x] 6.1 `FlowToolSelection` em `RunConfig`, `AssistantToolPolicy` tirando das tools do cliente as functions com nome de fluxo publicado, `ChatService` sem assistant com `none` e `RunWorker` repassando (design D4); verificar com testes do `AssistantToolPolicy` (declarado recebe com o schema publicado; não declarado não recebe; despublicado volta a ser do cliente) e do `ChatService`
- [x] 6.2 `FlowToolExecutor` e o ramo no `AgentRunner`: definições na lista de tools, execução em sequência, resultado gravado, auditoria `tool_call` com o tipo `flow` e a duração, rodadas no limite, versão publicada lida na hora da chamada e deduplicação por `tool_call_id` (design D4); verificar com testes do motor para os cenários da spec `agent-engine`: só fluxo, fluxo com tool do cliente, erro no fluxo, cancelamento e a mesma tool call que não executa duas vezes
- [x] 6.3 Catálogo: `ToolKind.FLOW`, `flow_id` e `flow_version` no `ToolView`, nome de fluxo publicado reservado na criação e na geração de tools, e 409 em `PUT` e `DELETE /tools/{nome}` de fluxo (design D10); verificar com testes do `ToolController` para os cenários da spec `tool-registry`
- [x] 6.4 `/v1` e Telegram: verificar com um teste de run que um assistant que declara a tool de um fluxo completa a run sem `requires_action`, e com um teste do processador do canal que o contato recebe a resposta sem ninguém preencher o resultado

## 7. Front: fluxos no nó da run

- [x] 7.1 Tipos e `api.ts` para `/flows`, `/flow-connections`, teste e execuções; `services/flows.ts` com a conversão entre o grafo da API e os `nodes`/`edges` do React Flow (posições, portas, porta de erro) e o mapa de passos para estado (design D13); verificar com `flows.test.ts`: ida e volta do grafo sem perda, Switch com três regras gera três handles, passos viram estados e fios percorridos
- [x] 7.2 Nó **2. Run** com a linha "N flows" (`toFlow` com a contagem) e a lista de fluxos do assistant com estado e **Add flow** na etapa da run do `ChannelEditor`; 404 em `/flows` esconde tudo (design D13); verificar com `flow.test.ts` (linha com 0, 1 e 2 fluxos) e no navegador com fluxos ligados e desligados

## 8. Front: editor de fluxo

- [x] 8.1 `FlowEditor`: canvas editável com a paleta (HTTP request, Postgres, Switch, Set, Tool output), ligar e apagar com Delete, gatilho não apagável, painel do nó selecionado, **Save** do rascunho, erro do backend destacando o nó e confirmação ao sair sem salvar (design D13); verificar no navegador os cenários de "Editor de fluxo" e com `npm run typecheck`
- [x] 8.2 Painéis de cada nó: Tool (argumentos em lista sincronizada com o `JsonEditor`), HTTP, Postgres (SQL em fonte mono, parâmetros, aviso ao desligar o somente leitura), Switch (regras que mudam as saídas com `useUpdateNodeInternals`), Set e Tool output; verificar com testes Vitest da sincronização lista ↔ JSON Schema e no navegador o cenário "Switch com mais regras"
- [x] 8.3 Conexões no painel dos nós HTTP e Postgres: escolher, criar, editar sem reenviar o segredo e testar; verificar no navegador os cenários de "Conexões no editor"
- [x] 8.4 **Test** com o formulário dos argumentos (os últimos usados preenchidos), nós pintados, fios percorridos e entrada e saída do nó selecionado; aba de execuções com "Only errors" e o caminho no canvas; verificar no navegador os cenários "Teste com 404" e "Execução de uma conversa"
- [x] 8.5 **Publish** (salva, publica e declara a function no assistant do canal quando ainda não declarada), **Remove from assistant** e o aviso de que vale para todo uso do assistant (design D12); verificar no navegador: publicar um fluxo novo, mandar uma mensagem no canal e ver a resposta sem `requires_action`; e o caso 409 sem mudar o assistant

- [x] 8.6 Debug por nó (pedido durante o apply): botão de debug em cada nó, guardado no navegador por fluxo, e aba **Debug** com o `msg.payload` (ou o `msg` inteiro) que saiu de cada nó na execução mostrada; verificado com `flows.test.ts` (`debugEntries`) e no navegador
- [x] 8.7 Exportar e importar (pedido durante o apply; antes fora do escopo): **Export** baixa `<tool>.flow.json` com o rascunho e as conexões só por id, nome e tipo, sem segredo; **Import** na etapa da run cria um rascunho, liga cada nó à conexão local de mesmo nome e tipo e recusa, listando, as conexões que não existem; verificado com `flows.test.ts` e no navegador

## 9. Documentação

- [x] 9.1 Guia `docs/guide/tool-flows.md` e `.pt-BR.md` com um exemplo completo feito pela tela do canal (conexão HTTP, fluxo de consulta de pedido com HTTP, Switch e Set; e uma variação com Postgres), os limites, o risco de repetir um `POST` e a comparação com um flow do Node-RED; verificar refazendo o exemplo no servidor local
- [x] 9.2 Coleção da API: `/flows`, `/flow-connections` e o `kind` `flow` em `docs/collection/generate.py`, regenerados; verificar que as `$ref` do `openapi.yaml` resolvem
- [x] 9.3 `docs/security.md` e `.pt-BR.md`: a nova superfície (fluxos chamam APIs e bancos, qualquer chave cria fluxos), a checagem de SSRF, o banco do servidor protegido, a máscara dos segredos e o `AGENT_FLOWS_ENABLED=false` no checklist "Antes de expor"; verificar que os links e âncoras funcionam
- [x] 9.4 Atualizar `docs/features/023-tool-calling-edit-flow.md` (o que a `tool-flows` entregou e o que ficou: Function, contexto, exportar/importar) e a linha 023 do `docs/features/check-list.md`

## 10. Verificação integrada

- [x] 10.1 Rodar `openspec validate tool-flows --strict`, `cd backend && ./gradlew test` e `cd frontend && npm test && npm run typecheck && npm run build`; todos devem passar
- [x] 10.2 Rodar o E2E e confirmar que os flows do Node-RED passam sem nenhum fluxo publicado e com `AGENT_FLOWS_ENABLED=false`
- [ ] 10.3 Smoke real pela tela: num canal do Telegram, abrir o nó **2. Run**, criar um fluxo HTTP para uma API pública de teste e outro com Postgres de teste, testar, publicar, e perguntar ao bot; conferir a resposta sem ninguém preencher resultados, o detalhe das execuções, o evento `tool_call` com o tipo `flow`, e que `http://169.254.169.254/` é bloqueado

## Workflow follow-up

- Arquivar com `/opsx:archive tool-flows`, criando `tool-flows` e atualizando `agent-engine`, `tool-registry`, `audit-log`, `persistence` e `web-frontend`.
- Próximas changes da feature 023: nó Function (GraalJS, depois de decidir quem pode pôr código no servidor), contexto do fluxo e exportar/importar.
