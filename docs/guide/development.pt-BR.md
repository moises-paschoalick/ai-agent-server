<p align="right"><a href="development.md">ENG</a> | <strong>PT</strong></p>

# Desenvolvimento

[← Voltar ao README](../../README.pt-BR.md)

## TL;DR

- **Tecnologias:** Java 21, Spring Boot e LangChain4j em `backend/`; React, Vite e TypeScript em `frontend/`.
- **Testes:** `./gradlew test` no backend e `npm run typecheck && npm test && npm run build` no frontend, sem chave de provedor.
- **Provedores reais:** o smoke test e o teste das bases de conhecimento são manuais e custam alguns tokens.

## Tecnologias

| Camada | Escolha | Versão |
| --- | --- | --- |
| Linguagem | Java (toolchain do Gradle) | 21 |
| Framework | Spring Boot (webmvc) | 4.2.1 |
| LLM | LangChain4j (via BOM): `open-ai`, `anthropic`, `google-ai-gemini` | 1.25.0 |
| Concorrência | Virtual threads | Java 21 |
| Build | Gradle wrapper | — |
| Frontend | React, Vite, TypeScript, Tailwind CSS (Vitest nos testes; nginx no container) | 19, 8, 7, 4 |

## Testes

```bash
cd backend && ./gradlew test
cd frontend && npm run typecheck && npm test && npm run build
```

Os testes do backend rodam sem rede e sem depender do `.env`: `backend/src/test/resources/config/application.properties` envia todas as chamadas a um provedor falso, mantém os provedores reais inativos e define uma chave de API de teste, que o `MockMvc` dos testes envia por padrão. Os testes do frontend (Vitest) cobrem o cliente da API e a conversão das respostas. O GitHub Actions roda os dois a cada push e pull request ([`ci.yml`](../../.github/workflows/ci.yml)) e confere que o build do frontend nunca contém a chave de API.

- **Testes de contrato do armazenamento**: as mesmas suítes (`ConversationStoreContract`, `RunStoreContract`, `AssistantRepositoryContract`, `ToolRepositoryContract`, `AuditLogContract`) rodam nas implementações em memória/arquivo e no PostgreSQL. O lado do PostgreSQL sobe `pgvector/pgvector:pg17` com Testcontainers e é pulado quando não há Docker; `PostgresRestartTest` sobe a aplicação duas vezes sobre o mesmo banco para conferir o que sobrevive a um novo deploy.
- **Testes de contrato** (`ContractTest`): cada objeto do `/v1`, e cada status de run, é comparado campo a campo com os exemplos de [`backend/src/test/resources/contract/`](../../backend/src/test/resources/contract/). A comparação confere o conjunto de campos, os tipos, `null` só onde é permitido, o prefixo e o tamanho dos ids e `function.arguments` como uma string JSON.
- **Ponta a ponta com Node-RED**: flows reais de clientes no estilo da OpenAI contra o servidor, com um LLM simulado (sem chave). Veja [`e2e/README.md`](../../e2e/README.md).

```bash
docker compose -f docker-compose.e2e.yml up --build --exit-code-from e2e-runner
docker compose -f docker-compose.e2e.yml down -v
```

### Teste rápido com provedores reais

O [`e2e/smoke-providers.sh`](../../e2e/smoke-providers.sh) confere que o mesmo assistant completa o ciclo de tools do cliente em vários provedores, mudando só o `model` da run. Ele cadastra o assistant fictício de pedidos e, para cada modelo: thread → run → `requires_action` com `get_order_status` → `submit_tool_outputs` → `completed`. Como usa chaves reais (e gasta alguns tokens), ele é manual e não faz parte do `./gradlew test`.

```bash
# servidor rodando com as chaves dos provedores no .env (ex.: docker compose up --build)
API_KEY=<uma chave de AGENT_API_KEYS> e2e/smoke-providers.sh \
  openai:gpt-5.4-mini anthropic:claude-sonnet-4-5 gemini:gemini-2.5-flash
# PASS openai:gpt-5.4-mini: get_order_status {"order_id":"A-1001"} -> Order A-1001 is **shipped**. (466 tokens)
# FAIL anthropic:claude-sonnet-4-5: run not created: {"message":"Provider 'anthropic' is not configured.", ...}
```

O padrão de `BASE_URL` é `http://localhost:8947/v1`. O script precisa de `curl` e `jq` e termina com `1` se algum modelo falhar.

O [`tools/knowledge-recall/recall.py`](../../tools/knowledge-recall/recall.py) mede a busca das [bases de conhecimento](knowledge-bases.pt-BR.md): com que frequência a passagem esperada está entre os 5 primeiros trechos, num conjunto fixo de documentos fictícios. Ele chama o provedor de embeddings real (menos de um centavo de dólar), então também é manual. Rode antes e depois de mudar a divisão dos textos ou a busca:

```bash
BASE_URL=http://localhost:8947 API_KEY=<uma chave de AGENT_API_KEYS> python3 tools/knowledge-recall/recall.py
```

## Estrutura do projeto

```
backend/src/main/java/ai/agent/
├── AgentServerApplication.java
├── api/v1/           controllers do /v1 (assistants, threads, messages, runs) e DTOs
├── assistants/        modelo e regras do assistant; AssistantRepository (implementação em arquivo: data/assistants.json)
├── audit/             auditoria: AuditLog (memória), decorators dos stores, GET /audit/events, rotina de retenção
├── channels/          Telegram, WhatsApp e chat web: ChannelTransport, ChannelProcessor (um executor por contato), WebChatService, clientes em telegram/ e whatsapp/
├── common/            Ids, paginação (ListQuery/Page), regras de metadata, AtomicJsonFile
├── configuration/     AgentLlmProperties (agent.llm.*), bean Clock, executor de runs e agendamento
├── controller/        controllers de chat, threads, modelos, playground e runs da API
├── costs/             preço de cada chamada, GET /usage/costs
├── dto/               DTOs de pedido e resposta
├── errors/            hierarquia de ApiException + ApiErrorAdvice (formato escolhido pelo caminho)
├── flows/             fluxos de tools: grafo, nós (HTTP, Postgres, Switch, Set), conexões, execuções
├── knowledge/         bases de conhecimento: leitura de documentos, trechos, embeddings, search_knowledge
├── llm/               ModelRouter, ProviderRegistry, LlmGateway
│   └── provider/      adaptadores compatível com OpenAI, Anthropic e Gemini (único lugar com classes de fornecedores)
├── engine/            AgentRunner (ciclo do agente), RunOutcome, MessageMapper, LlmFailures
├── mcp/               servidores MCP: conexão, tools aceitas, chamadas
├── media/             imagens, áudio e PDF das mensagens
├── memory/            ConversationStore (implementação em memória), StoredMessage (modelo próprio do histórico)
├── persistence/       StoreConfiguration (AGENT_STORE), stores do PostgreSQL, Flyway, importação de arquivos, recuperação de runs
├── runs/              máquina de estados da run: RunService, RunWorker (virtual threads), ThreadLocks, RunExpirationJob
├── security/          chaves da API, login do playground, cifra dos segredos, proxies confiáveis
├── services/          ChatService, JokeDictionary
└── tools/             catálogo de tools: CRUD, validação e conversão de schema, persistência, tools de sistema
```

Com `AGENT_STORE=memory`, conversas (threads) e runs ficam na memória e se perdem no restart, e tools e assistants são salvos em `data/`; com `postgres`, tudo isso fica no banco.

Fora de `backend/src/`: `backend/Dockerfile`, `Dockerfile` e `docker/single/` (imagem única: backend + frontend atrás do nginx), `docker-compose.yml` (backend + frontend), `docker-compose.integration.yml` (rede compartilhada com o Node-RED e outros projetos), `docker-compose.e2e.yml` e `e2e/` (E2E do Node-RED com LLM simulado), `.github/workflows/ci.yml`, `backend/src/test/resources/contract/` (exemplos do contrato) e [`examples/`](../../examples/) (exemplos de clientes: flows do n8n, Node-RED, Python, JavaScript, Java).

```
frontend/
├── App.tsx, components/   interface do playground (painel: modelo, prompt, tools, threads; chat com chamadas de tools)
├── services/api.ts        cliente da API síncrona, sempre por /api na mesma origem
├── services/flow.ts       canal e mensagem → nós e ligações do fluxo (testado com Vitest)
├── services/mappers.ts    respostas do backend → tipos da interface (testado com Vitest)
├── vite.config.ts         servidor de desenvolvimento e o proxy /api com a chave
├── nginx.conf.template    container: arquivos estáticos + proxy /api (+ página de login opcional)
└── Dockerfile
```

## Roadmap

Entregue em changes do OpenSpec, nesta ordem: correções da base → LLM com vários provedores (OpenAI, Anthropic, Gemini, Grok, OpenRouter) → schema completo e CRUD de tools → motor do agente → contrato síncrono → segurança do `/v1` → assistants, threads e messages do `/v1` → runs do `/v1` → testes de contrato, E2E e container. Veja [`docs/features/check-list.md`](../features/check-list.md).

O playground (frontend) entrou no repositório na feature 011, que também o transformou em monorepo.

Desde então: assistants no frontend, chat por assistant, tools de sistema, gerador de tools, armazenamento no PostgreSQL com auditoria (017), streaming das respostas do `/chat` (018), canais do Telegram (019), áudio e imagens nos canais (020), áudio e PDF no chat (021) e a escolha da thread de cada contato (022). As bases de conhecimento com pgvector e o `file_search` (030), os canais do WhatsApp e do chat web e os servidores MCP vieram depois. Próximos: busca híbrida nas bases de conhecimento, OpenTelemetry, streaming nas runs do `/v1` e a suíte E2E no CI.
