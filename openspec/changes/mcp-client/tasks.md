# Tasks

## 1. Conexão

- [x] 1.1 Provar a proteção de rede com a biblioteca (D7) antes do resto: cliente Apache próprio no transporte, contra um servidor MCP falso local. Verificar com testes: IP interno na URL, nome que resolve para IP interno, nome que muda depois do cadastro, redirecionamento sem seguir e resposta acima de 1 MB interrompida. Se falhar, aplicar o plano alternativo do D7 e registrar no design
- [x] 1.2 `McpClients` (D6): listar, chamar, tempo limite, interrupção, sessão expirada e fechamento. Verificar com o servidor falso que uma chamada com tempo esgotado chega uma vez só, que o cancelamento é avisado e que resposta em JSON e em SSE funcionam
- [x] 1.3 `AGENT_MCP_ENABLED` e `AGENT_MCP_ALLOWED_HOSTS`. Verificar com testes que a lista dos fluxos não vale para o MCP e que o MCP funciona com os fluxos desligados

## 2. Servidores MCP

- [x] 2.1 Migração `V9` e armazenamento em memória e em PostgreSQL. Verificar com Testcontainers, incluindo a migração sobre um banco com dados
- [x] 2.2 `/mcp-servers`: cadastro, edição, remoção e credencial (D1, D8). Verificar com testes de API os cenários de "Cadastro", "URL aceita", "Segredo", "Edição" e "Remoção"
- [x] 2.3 Lista guardada, `check` e `refresh` com `digest` (D2), e tools indisponíveis (D4). Verificar com os cenários de "Lista de tools revisada" e "Tool indisponível", com schemas reais que usam `$ref`, `anyOf` e tipos anuláveis

## 3. Assistant e run

- [x] 3.1 Item `mcp` no assistant (D3, D4). Verificar com testes de contrato os cenários de `v1-assistants`, que um assistant sem MCP responde igual a antes e que a versão anterior lê um assistant gravado com o campo novo
- [x] 3.2 Execução no `AgentRunner`, com permissão conferida na chamada, resultado marcado e cortado (D9), falha e cancelamento. Verificar com os cenários de `agent-engine` e de "Limites da chamada"
- [x] 3.3 `tools` da run e passos com `kind` `mcp` (D10). Verificar com os cenários de `v1-runs`
- [x] 3.4 Mesmo comportamento no `/chat` com assistant e nos canais. Verificar com um teste em cada caminho
- [x] 3.5 Auditoria. Verificar que nenhum evento traz argumentos, resultado, URL ou credencial

## 4. Painel

- [x] 4.1 Tela **MCP**, com atalhos, erros claros e remoção recusada. Verificar com Vitest e no navegador
- [x] 4.2 **Check for changes** e **Accept changes**. Verificar com Vitest e no navegador, com um servidor falso que muda uma descrição
- [x] 4.3 Seção **MCP servers** no editor, com os avisos. Verificar com Vitest e no navegador
- [x] 4.4 Tool MCP no log da run. Verificar no navegador uma chamada com sucesso e uma com falha

## 5. Documentação e verificação integrada

- [x] 5.1 `docs/guide/mcp.md` e `.pt-BR.md`, segurança, configuração, diferenças para a OpenAI e CHANGELOG. Verificar os comandos e os links internos
- [x] 5.2 Rotas e o tipo `mcp` em `docs/collection/generate.py`, com a coleção regenerada. Verificar que os `$ref` do `openapi.yaml` resolvem
- [x] 5.3 Rodar `openspec validate mcp-client --strict`, `./gradlew test` em `backend` e `npm test`, `npm run typecheck` e `npm run build` em `frontend`; tudo deve passar
- [x] 5.4 Teste real com o Exa, com e sem chave: pergunta sobre uma notícia do dia no `/chat` e num canal (Exa e modelo reais, Telegram simulado), com as fontes na resposta; **Stop** durante uma chamada; e um assistant com MCP lido e regravado pelo SDK da OpenAI

## Workflow follow-up

- Arquivar depois da revisão e do teste real.
- Próximas etapas do PRD 29: Notion e serviços da rede interna; depois, OAuth para Gmail e Drive.
