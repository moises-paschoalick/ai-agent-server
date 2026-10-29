# Proposal

## Why

Hoje há uma única system tool (`get_current_datetime`), que entra em toda execução sem que o assistant possa escolher. Faltam tools para tarefas em que o LLM erra com frequência: contas, aritmética de datas com dias úteis e conversão de fuso. Ver `docs/features/015-system-tools.md` e o master spec (D-24, D-25, Fase 12).

## What Changes

- **System tools como catálogo fixo do servidor, com opt-in por assistant:**
  - o assistant declara uma system tool como tool `function` com o mesmo nome;
  - a definição do servidor prevalece e a execução fica no servidor.
- **Modo `agent.tools.system-mode` (`AGENT_SYSTEM_TOOLS_MODE`):**
  - `all` (padrão): todas as system tools em toda execução, como hoje;
  - `declared`: execuções com assistant recebem só as declaradas; sem assistant, todas.
- **Tools novas:** `calculate` (expressão aritmética, sem `eval`), `date_calc` (somar e diferença de datas, dias úteis com feriados nacionais do Brasil) e `convert_timezone` (fusos IANA).
- **Front:** caixas de seleção de system tools no editor de assistant; na sidebar, as declaradas aparecem com cadeado.
- **Docs:** README (tabela de system tools, modo e migração), `.env.example`, master spec.

Fora: tools com acesso externo, `validate_document`/`convert_units`/`generate_id`, feriados estaduais e municipais.

## Capabilities

### New Capabilities

Nenhuma.

### Modified Capabilities

- `tool-registry`: o catálogo de system tools ganha `calculate`, `date_calc` e `convert_timezone`; a seleção de system tools por modo.
- `agent-engine`: o motor oferece e executa só as system tools habilitadas para a execução.
- `v1-assistants`: tool `function` com nome de system tool é uma declaração de system tool.
- `v1-runs`: a run recebe as system tools conforme o modo e as declarações.
- `web-frontend`: system tools no editor de assistant e na sidebar.

## Impact

- **Pré-requisito:** arquivar `assistant-scoped-chat` (014). As mensagens do `/chat` com `assistant_id` seguem a mesma regra das runs, e o front parte da sidebar ligada ao assistant.
- **Código backend:** `SystemToolExecutor` vira registro de `SystemTool`; novas classes em `tools/system/`; `RunConfig`, `AgentRunner`, `ChatService`, `RunWorker`, validação de tools do assistant, `application.yml`.
- **Código front:** `AssistantEditor.tsx`, `Sidebar.tsx`, `services/mappers.ts`.
- **APIs:** nenhuma rota nova. `GET /tools` lista mais três system tools, e `POST /tools` com esses nomes passa a responder conflito, como já acontece com `get_current_datetime`.
- **Compatibilidade (R-16):** no modo `all` nada muda para os clientes atuais. A troca para `declared` exige declarar as tools nos assistants antes.
