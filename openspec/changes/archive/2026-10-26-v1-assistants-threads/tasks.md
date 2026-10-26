# Tasks

## 1. Base comum

- [x] 1.1 Criar `common/ListQuery` e `common/Page` (paginação do design D7), `common/MetadataRules` e `common/AtomicJsonFile`; verificar com testes unitários: duas páginas com `after`, `before`, `order` asc/desc, `limit` fora da faixa → 400, cursor desconhecido → 400, lista vazia com `first_id`/`last_id` `null`, limites de metadata, e escrita atômica com backup de arquivo inválido
- [x] 1.2 Unificar o tratador de erros em `ApiErrorAdvice` com formato escolhido pelo caminho (design D8); verificar com MockMvc os cenários da spec `error-handling` (/v1: 404 de recurso, `param` de campo, rota inexistente, JSON malformado, 405) e que o formato síncrono não mudou

## 2. Threads e mensagens no armazenamento

- [x] 2.1 Guardar `createdAt` e `metadata` por thread no `ConversationStore` e adicionar `metadata` ao `StoredMessage` (design D2, D3); verificar que todos os testes existentes do síncrono passam sem alteração e com testes unitários dos novos métodos

## 3. Assistants

- [x] 3.1 Criar `Assistant`, `AssistantTool`, `AssistantService` com as regras de criação, tools, model, campos e atualização parcial (design D4); verificar com testes unitários: export com `id`/`object`/`created_at`/campos desconhecidos, sem `model` → `param` `model`, provedor inativo, `code_interpreter`/`file_search`/tipo desconhecido → 400, `retrieval` descartada, schema inválido citando a propriedade, temperatura e `top_p` fora da faixa, metadata acima dos limites, `response_format` guardado como veio, atualização só das instruções
- [x] 3.2 Criar o `AssistantRepository` com persistência opcional (design D5); verificar com testes: reinício preserva com persistência ligada, nada é escrito com `persist=false`, ordem de listagem por criação
- [x] 3.3 Criar o `AssistantsController` (`POST/GET /v1/assistants`, `GET/POST/DELETE /v1/assistants/{id}`) e os DTOs; verificar com MockMvc os cenários da spec `v1-assistants`, incluindo o objeto completo com `null`/`[]`/`{}`, 404 com a mensagem exata e `assistant.deleted`

## 4. Threads e mensagens no /v1

- [x] 4.1 Criar o `ThreadsController` (`POST /v1/threads` com mensagens iniciais, `GET/POST/DELETE /v1/threads/{id}`) e os DTOs; verificar com MockMvc os cenários de criação, thread compartilhada com `/threads`, metadata, `thread.deleted` e 404 no formato /v1
- [x] 4.2 Criar o `MessagesController` (`POST/GET /v1/threads/{id}/messages`, `GET .../messages/{msg_id}`) com as regras do design D6; verificar com MockMvc: conteúdo string e em partes, imagem e `attachments` → 400, `role` inválido → 400, objeto `thread.message` completo, só mensagens visíveis (conversa síncrona com system tool), `limit=2` com a resposta em `data[0]`, paginação com `after`, filtro `run_id` e 404 de mensagem
- [x] 4.3 Verificar o CA-08: as mesmas chamadas com `OpenAI-Beta: assistants=v2` e `OpenAI-Organization` dão o mesmo resultado

## 5. Documentação

- [x] 5.1 Atualizar o README (seção /v1 com assistants, threads e messages, exemplo de cadastro a partir de export, `AGENT_ASSISTANTS_PERSIST`) e o `.env.example`; verificar os exemplos `curl` contra o servidor
- [x] 5.2 Marcar D-13 como confirmada e Q-2 como respondida no master spec, atualizar a feature 007 (corrigindo o recuo acidental do título) e o `check-list.md`; verificar que os links do checklist resolvem

## 6. Verificação integrada

- [x] 6.1 Rodar `./gradlew test` offline e sem `.env` e `openspec validate v1-assistants-threads --strict`; ambos devem passar
- [x] 6.2 Smoke numa porta separada: cadastrar um assistant a partir de um JSON de export fictício, criar thread com mensagem, listar mensagens com `limit=2`, reiniciar e conferir que o assistant continua lá

## Workflow follow-up

- Arquivar com `/opsx:archive`, criando `openspec/specs/v1-assistants` e `v1-threads-messages` e atualizando `error-handling`.
- A 008 adiciona as runs e a recusa de mensagem com run ativa.
