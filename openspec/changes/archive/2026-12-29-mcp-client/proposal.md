# Proposal

## Why

Ligar um assistant a um serviço novo exige hoje montar um fluxo com nós HTTP ou programar uma tool do cliente. Muitos serviços já publicam as próprias tools por MCP, e o servidor não tem cliente MCP. Origem: [PRD 29](../../../docs/prds/29-mcp-client.md).

## What Changes

- **Servidores MCP:** cadastro com nome, URL e credencial cifrada. Ao conectar, o servidor lê e guarda a lista de tools.
- **Tools no assistant:** a pessoa escolhe quais tools de cada servidor o modelo pode chamar. Todas começam desmarcadas.
- **Execução no servidor:** o Agent Server chama o MCP e a run continua, sem `requires_action`, no playground, no `/chat`, no `/v1` e nos canais.
- **Descrições revisadas:** o modelo recebe a descrição guardada na conexão. Uma mudança feita no serviço só passa a valer depois que alguém a vê e aceita.
- **Rede protegida:** endereços internos bloqueados, com lista de exceções.
- **Painel:** tela **MCP** e seção no editor do assistant.

**Fora do escopo:**
- login OAuth (Gmail, Drive) e o atalho do Notion, que ficam para as próximas etapas do PRD;
- nó MCP no editor de fluxos (PRD 31);
- STDIO, HTTP+SSE antigo, `resources` e `prompts`;
- ser servidor MCP;
- aprovação humana antes de cada chamada;
- limites de uso por contato e canal (PRD 33).

## Capabilities

### New Capabilities

- `mcp-client`: cadastro de servidores MCP, lista de tools revisada, chamada das tools e proteção de rede.

### Modified Capabilities

- `v1-assistants`: tipo `mcp` na lista `tools`.
- `v1-runs`: `tools` da run com MCP e o tipo nos passos.
- `agent-engine`: execução de tools MCP na run.
- `audit-log`: eventos dos servidores MCP e das chamadas.
- `persistence`: tabela dos servidores MCP.
- `web-frontend`: tela MCP, seção no editor e log da run.

## Impact

- **Backend:** pacote novo `mcp`; `AgentRunner`, `RunConfig`, `AssistantToolPolicy` e `AssistantService`. `AddressGuard` e `GuardedDnsResolver` passam a servir também ao MCP.
- **API:** rotas novas `/mcp-servers`; um assistant sem MCP responde como antes.
- **Banco:** migração `V9` em `db/migration`, com uma tabela nova.
- **Configuração:** `AGENT_MCP_ENABLED` e `AGENT_MCP_ALLOWED_HOSTS`.
- **Dependências:** `langchain4j-mcp` e `langchain4j-http-client-apache`, na versão do BOM já usado (`1.25.0-beta35`).
- **Serviços externos:** o servidor MCP recebe os argumentos que o modelo escreve, que podem conter partes da conversa.
- **Documentação:** guia de MCP (EN e PT), segurança, configuração, diferenças para a OpenAI e coleção da API.
