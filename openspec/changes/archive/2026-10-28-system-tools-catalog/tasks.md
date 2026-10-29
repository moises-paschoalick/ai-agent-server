# Tasks

## 0. Pré-requisito

- [x] 0.1 Arquivar `assistant-scoped-chat` (014). Verificar com `openspec list --json` (014 fora das changes ativas)

## 1. Backend: registro de system tools

- [x] 1.1 Interface `SystemTool` em `tools/system/`, `CurrentDateTimeTool` com o comportamento atual, `SystemToolExecutor` como registro (`definitions()` ordenado, `isSystem`, `execute`). Verificar com `./gradlew test` (testes atuais de `get_current_datetime` sem mudança)
- [x] 1.2 `SystemToolSelection` (`all()`/`only(names)`) no `RunConfig`, com padrão `all()`; `AgentRunner` oferece e executa só as permitidas, e uma não permitida vira "desconhecida". Testes no `AgentRunnerTest`. Verificar com `./gradlew test`
- [x] 1.3 `agent.tools.system-mode` (`all`/`declared`, env `AGENT_SYSTEM_TOOLS_MODE`) com falha na subida para valor inválido; `RunWorker` e `ChatService` (mensagem com `assistant_id`) montam a seleção e tiram as declarações de system tool da lista de tools do cliente. Testes MockMvc: `all` igual a hoje; `declared` com assistant só com `calculate` (sem `requires_action`); `declared` num `/chat` sem `assistant_id` recebe todas. Verificar com `./gradlew test`
- [x] 1.4 `AssistantService`: tool `function` com nome de system tool é aceita sem `parameters` e volta como enviada. Teste de criação e de ida e volta pelo arquivo. Verificar com `./gradlew test`

## 2. Backend: tools novas

- [x] 2.1 `CalculateTool` com parser próprio em `BigDecimal` (gramática do design, limites de 500 caracteres e profundidade 50). Teste de tabela: precedência, `^` à direita, sinal, funções, `0.1+0.2` = `0.3`, divisão por zero, raiz de negativo, texto não aritmético, expressão longa. Verificar com `./gradlew test`
- [x] 2.2 `BrazilHolidays` (fixos e Sexta-feira Santa por Meeus) e `DateCalcTool` (`add`/`diff`, unidades, `holidays`, `weekday`, erros de formato). Testes com os cenários da spec e os feriados de 2025 a 2028. Verificar com `./gradlew test`
- [x] 2.3 `ConvertTimezoneTool` (com e sem offset, `from` padrão, agora com `Clock` fixo, fuso inválido). Testes com os cenários da spec. Verificar com `./gradlew test`
- [x] 2.4 `GET /tools` lista as quatro system tools; `POST /tools` com `calculate` responde como hoje para nome de system tool. Verificar com `./gradlew test`

## 3. Front

- [x] 3.1 `mappers.ts`: `declaredSystemTools` e `toggleSystemTool` sobre o JSON de tools, com testes Vitest (marcar, desmarcar, preservar tools do cliente, JSON inválido intocado). Verificar com `npm test`
- [x] 3.2 `AssistantEditor`: seção "System tools" com caixas de seleção a partir de `GET /tools`; `Sidebar` mostra as declaradas com cadeado. Verificar com `npm run typecheck && npm run build`

## 4. Documentação e verificação

- [x] 4.1 README (tabela das system tools com exemplos, `AGENT_SYSTEM_TOOLS_MODE`, passo de migração para `declared`), `.env.example`, `frontend/README.md` e check-list (RF-K01 a RF-K09). Verificar lendo os arquivos e com `openspec validate system-tools-catalog --strict`
- [x] 4.2 Verificar ponta a ponta com o stack local: no modo `all`, uma pergunta de data continua usando `get_current_datetime`; com `AGENT_SYSTEM_TOOLS_MODE=declared` e um assistant só com `calculate`, "quanto é 15% de 1.250 mais 32?" responde 219,5 e o modelo não recebe `get_current_datetime` (CA-17). Rodar `./gradlew test`, `npm run typecheck && npm test && npm run build` e a checagem da chave no bundle

## Workflow follow-up

- `/opsx:archive system-tools-catalog` e commit no branch da feature.
