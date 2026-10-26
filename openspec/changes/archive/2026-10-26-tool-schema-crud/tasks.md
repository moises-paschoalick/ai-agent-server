# Tasks

## 1. Modelo e seed

- [x] 1.1 Criar o pacote `tools` com `ToolDefinition` (record, `parameters` como `Map<String,Object>` preservando a ordem), `ToolKind` e `ToolView` (design D1, D2); verificar com teste unitário que um JSON com enum, aninhamento e `["string","null"]` faz ida e volta pelo Jackson sem diferença
- [x] 1.2 Trocar `src/main/resources/tools.json` pelos mocks fictícios `get_weather(city, unit enum)`, `get_order_status(order_id)` e `list_orders(start_time, end_time, status ["string","null"] com enum)`; verificar que o arquivo é JSON válido e não cita nome real de pessoa, cliente ou empresa

## 2. Schema

- [x] 2.1 Criar o `SchemaValidator` (design D3); verificar com testes unitários cada cenário de "Validação do schema" da spec `tool-registry` (tipo raiz, tipo desconhecido com caminho na mensagem, `properties` inválido, `enum` vazio, `required` inexistente, palavra-chave desconhecida aceita) e as regras de nome
- [x] 2.2 Criar o `SchemaConverter` (design D4); verificar com testes unitários: os três mocks convertidos (enum, obrigatórios, `list_orders.status` como `anyOf` string-enum/null), objeto aninhado, array de objetos, `required` ausente sem NPE, descrição em todos os níveis e `$ref` caindo em `JsonRawSchema`

## 3. System tools

- [x] 3.1 Criar `ToolsConfiguration` com o bean `Clock`, adicionar `agent.timezone` e `agent.data-dir` ao `application.properties` e criar o `SystemToolExecutor` com `get_current_datetime` (design D6, D7); verificar com teste unitário usando `Clock` fixo em 2026-10-25T17:05:00Z que o resultado é `2026-10-25T14:05:00-03:00`

## 4. Persistência

- [x] 4.1 Criar o `ToolRepository` com catálogo em memória, seed na ausência do arquivo e escrita atômica (design D5); verificar com testes em diretório temporário: seed na primeira subida, escrita via `.tmp` + `move`, recarga após "reinício" (nova instância) e remoção do seed persistida
- [x] 4.2 Tratar o arquivo inválido na subida (log ERROR, catálogo vazio, backup `tools.json.invalid-<epoch>` na primeira escrita); verificar com teste que o conteúdo original sobrevive no backup

## 5. API

- [x] 5.1 Criar o `ToolService` (regras de nome único, conflito com system tool, `specifications()`) e o novo `ToolController` com `GET /tools`, `GET/PUT/DELETE /tools/{name}` e `POST /tools` (201), e remover as 7 classes antigas; verificar com MockMvc todos os cenários de listagem, consulta, criação, atualização e remoção da spec `tool-registry`, com `agent.data-dir` temporário
- [x] 5.2 Ajustar `src/test/resources/config/application.properties` para `agent.data-dir=build/test-data/default`; verificar que `./gradlew test` não cria `data/` na raiz do projeto

## 6. Documentação

- [x] 6.1 Atualizar o README: endpoints de `/tools` com exemplo de criação, `kind`, `data/tools.json` e como recomeçar o catálogo, `agent.data-dir` e `agent.timezone` (também no `.env.example`); verificar que os exemplos `curl` do README funcionam contra o servidor
- [x] 6.2 Atualizar o master spec (rotas `/tools/{name}`, `kind`, seed fictício), a feature 003 e o `check-list.md`; verificar que os links do checklist resolvem

## 7. Verificação integrada

- [x] 7.1 Rodar `./gradlew test` offline e sem `.env` e `openspec validate tool-schema-crud --strict`; ambos devem passar
- [x] 7.2 Smoke com o servidor: criar, listar, atualizar e remover uma tool via `curl`, reiniciar e confirmar a persistência em `data/tools.json`

## Workflow follow-up

- Arquivar com `/opsx:archive`, criando `openspec/specs/tool-registry`.
- Verificar o schema de `list_orders` no Gemini quando houver chave (R-8).
