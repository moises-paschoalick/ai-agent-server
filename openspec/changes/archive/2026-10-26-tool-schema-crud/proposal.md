# Proposal

## Why

O catálogo de tools hoje é só leitura: `GET /tools` lê `tools.json` do classpath, e o modelo de dados (`ToolParameters`/`ToolProperty`) só aceita tipos primitivos. Ele perde `enum`, arrays, objetos aninhados e campos que aceitam nulo. O `ToolConverter` ainda quebra quando `required` vem ausente. O motor do agente (feature 004) precisa de schemas completos e de um catálogo que o cliente possa editar, então isso vem antes dele. Ver `docs/features/003-tools.md` e o master spec, Fase 3.

## What Changes

- Tools passam a guardar o JSON Schema de `parameters` como veio, sem perda, e a conversão para o formato do LangChain4j cobre `enum`, `array`, objetos aninhados, tipos que aceitam nulo e descrições em todos os níveis.
- CRUD de tools dinâmicas: `POST /tools`, `GET /tools`, `GET /tools/{name}`, `PUT /tools/{name}` e `DELETE /tools/{name}`, com validação de nome e schema.
- Catálogo persistido em `data/tools.json` com escrita atômica; reiniciar preserva as tools; arquivo corrompido não é perdido.
- Primeira system tool, `get_current_datetime`, executada no servidor. Ela aparece no `GET /tools` com `kind: "system"` e não pode ser editada nem removida.
- **BREAKING**: o catálogo inicial (seed) troca `get_weather`/`get_stock_price` pelos mocks fictícios do master: `get_weather` (com `unit` em enum), `get_order_status` e `list_orders` (com `status` que aceita nulo).
- **BREAKING**: os itens de `GET /tools` ganham o campo `kind`.

Fora desta change: execução de tools pelo motor (004), tools próprias de assistants (007) e ajuste de schema por provedor para o Gemini (R-8, sem chave para verificar).

## Capabilities

### New Capabilities

- `tool-registry`: catálogo de tools que o modelo pode chamar. Cobre o CRUD das dinâmicas, as regras de nome e schema, a persistência, as system tools e a fidelidade do schema entregue ao modelo.

### Modified Capabilities

Nenhuma. `sync-api` não tem requisito sobre `/tools` hoje; os erros seguem `error-handling` sem mudança.

## Impact

- Código: substitui `entity/ToolDefinition`, `entity/ToolParameters`, `entity/ToolProperty`, `agent/tool/ToolConverter`, `repository/ToolRepository`, `services/ToolRegistryService` e `controller/ToolController` por um pacote `tools`; novo `SchemaConverter` e `SystemToolExecutor`.
- Recursos: `src/main/resources/tools.json` vira o seed com os mocks fictícios.
- Configuração: `agent.data-dir` (padrão `./data`) e `agent.timezone` (padrão `America/Sao_Paulo`).
- API: `/tools` ganha escrita e o campo `kind`.
- Dependências: nenhuma nova.
