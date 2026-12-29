<p align="right"><a href="README.md">ENG</a> | <strong>PT</strong></p>

<h1 align="center">Agent Server</h1>

<p align="center"><strong>Servidor próprio para agentes de IA, com qualquer modelo</strong></p>
<p align="center">Uma API para assistants, conversas e tools, compatível com a Assistants API da OpenAI.<br/>Já vem com playground web e bots do Telegram.</p>

<p align="center">
  <a href="https://github.com/moises-paschoalick/ai-agent-server/actions/workflows/ci.yml"><img src="https://github.com/moises-paschoalick/ai-agent-server/actions/workflows/ci.yml/badge.svg" alt="CI" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/licen%C3%A7a-Apache--2.0-blue?style=flat-square" alt="Licença Apache 2.0" /></a>
  <img src="https://img.shields.io/badge/Java-21-e76f00?style=flat-square" alt="Java 21" />
  <img src="https://img.shields.io/badge/Spring%20Boot-4.1-6db33f?style=flat-square&logo=springboot&logoColor=white" alt="Spring Boot 4.1" />
  <img src="https://img.shields.io/badge/React-19-61dafb?style=flat-square&logo=react&logoColor=black" alt="React 19" />
</p>

<p align="center">
  <a href="#início-rápido">Início rápido</a> •
  <a href="#telegram">Telegram</a> •
  <a href="#api">API</a> •
  <a href="#arquitetura">Arquitetura</a> •
  <a href="#deploy">Deploy</a> •
  <a href="#documentação">Documentação</a>
</p>

<p align="center">🇺🇸 <a href="README.md"><strong>Read in English</strong></a></p>

<p align="center">
  <img src=".github/assets/demo.gif" alt="Demonstração: um PDF é lido no playground, o cliente responde a uma chamada de tool e a mesma conversa continua no Telegram" width="900" />
</p>

<p align="center"><sub>O playground com um modelo real e dados fictícios; o lado do Telegram é simulado.</sub></p>

---

## Por que o Agent Server?

| | |
| --- | --- |
| 🔁 **Mantenha seu código da Assistants API** | Assistants, threads, messages e runs em `/v1`. Troque o endereço, a chave e o `assistant_id` ([diferenças](docs/guide/assistants-api.pt-BR.md#diferenças-conhecidas-em-relação-à-openai)) |
| 🧠 **Qualquer modelo** | OpenAI, Anthropic, Gemini, Grok, OpenRouter e qualquer API compatível com a da OpenAI, escolhidos como `provedor:modelo` |
| 🔧 **As tools ficam com você** | O servidor pede, o seu sistema executa a tool e responde. Suas credenciais nunca vão para o agente |
| 💬 **Telegram sem código extra** | Conecte um bot a um assistant pela tela e acompanhe cada mensagem, passo a passo |
| 📎 **Áudio, imagens e PDF** | Envie pelo playground, pela API ou pelo Telegram. O texto de áudios e PDFs fica na conversa para as próximas perguntas |
| 🗄️ **Seus dados** | Em memória com arquivos, ou tudo no PostgreSQL, com auditoria das chamadas ao modelo, dos tokens e da latência |

## Início rápido

Você precisa do Docker com Compose v2 e da chave de um provedor de modelos: OpenAI, Anthropic ou OpenRouter.

```bash
docker compose up --build
```

Abra o playground e entre com **admin** / **admin**. Na primeira vez ele pede a chave do provedor (**Settings**, no menu do painel Configuration) e a guarda cifrada no servidor. Você também pode colocá-la no `.env` (`cp .env.example .env`, depois `OPENAI_API_KEY`, `ANTHROPIC_API_KEY`...); a chave de lá prevalece. O servidor gera sozinho a chave do playground. Para os seus programas chamarem a API, coloque uma chave em `AGENT_API_KEYS` (pelo menos 24 caracteres aleatórios: `openssl rand -hex 24`). O compose publica as duas portas só nesta máquina; para abrir na rede, defina `AGENT_BIND=0.0.0.0` no `.env` e troque antes `FRONTEND_PASSWORD` (`FRONTEND_USER` e `FRONTEND_PASSWORD` vazios desligam o login).

| | |
| --- | --- |
| **Playground** | http://localhost:3947 |
| **API** | http://localhost:8947 |

O menu no canto superior esquerdo do painel **Configuration** tem **Settings** (as chaves dos provedores e a chave de API do playground) e **Sign out**.

<details>
<summary>Rodar sem Docker</summary>

Com Java 21 e Node.js 22, cada comando em um terminal:

```bash
cd backend && ./gradlew bootRun
cd frontend && npm install && npm run dev
```

</details>

## Telegram

1. Crie um bot com o **@BotFather** no Telegram e copie o token.
2. No playground, abra **Channels**, crie um canal com o token e um assistant e clique em **Activate**.

```text
1. Message  →  2. Run  →  3. Output
```

Não é preciso endereço público nem webhook. Cada contato tem a própria thread, e você pode trocá-la por outra, como uma thread em que você já enviou um PDF pelo playground. Áudio, imagens, PDF e respostas em voz são ligados em cada canal. Sem um grupo obrigatório, qualquer pessoa que encontrar o bot é respondida, e cada mensagem usa o modelo.

Mais em [Canais do Telegram](docs/guide/telegram.pt-BR.md).

**Fluxos de tools:** em **2. Run**, um fluxo transforma uma tool em nós que o próprio servidor executa (HTTP request, Postgres, Switch, Set), e o modelo recebe dados de APIs e bancos sem `requires_action`. Veja [Fluxos de tools](docs/guide/tool-flows.pt-BR.md).

**Bases de conhecimento:** em **Knowledge**, envie arquivos PDF, TXT e Markdown e ligue-os a assistants: o modelo pesquisa neles antes de responder, no chat, na API (`file_search`) e nos canais. Precisam de PostgreSQL com pgvector. Veja [Bases de conhecimento](docs/guide/knowledge-bases.pt-BR.md).

**Servidores MCP:** em **MCP**, conecte serviços que publicam tools, como a busca na web do Exa, e marque em cada assistant as que o modelo pode chamar. O servidor as executa no chat, na API e nos canais. Veja [Servidores MCP](docs/guide/mcp.pt-BR.md).

**Log da run e bancos:** clicar numa mensagem de um canal mostra o que a run fez: cada chamada ao modelo, as tools com argumentos e resultados e os nós de um fluxo. A aba **Databases** do **2. Run** mostra as tabelas das conexões Postgres dos fluxos (Supabase incluído), só para leitura. As mensagens enviadas pelo playground aparecem em **Playground**, na tela **Channels**, com o mesmo log, e as chamadas de programas (`/chat` e `/v1`) em **API**, com a chave de cada uma.

## API

Todas as rotas, menos `/health`, exigem `Authorization: Bearer <uma das AGENT_API_KEYS>`.

### API síncrona: um pedido, uma resposta

```bash
export KEY=<uma das AGENT_API_KEYS>
ID=$(curl -s -X POST localhost:8947/threads -H "Authorization: Bearer $KEY" | jq -r .conversation_id)

curl -s localhost:8947/chat -H "Authorization: Bearer $KEY" -H "Content-Type: application/json" \
  -d "{\"conversation_id\":\"$ID\",\"prompt\":\"Qual é o status do pedido A-1001?\"}"
# {"type":"tool_call","tool":"get_order_status","tool_input":{"order_id":"A-1001"},"tool_call_id":"call_..."}

curl -s localhost:8947/tools/result -H "Authorization: Bearer $KEY" -H "Content-Type: application/json" \
  -d "{\"conversation_id\":\"$ID\",\"tool_name\":\"get_order_status\",\"tool_output\":\"enviado\"}"
# {"type":"message","content":"Seu pedido A-1001 foi enviado.", ...}
```

Acrescente `"stream": true` para receber o texto enquanto ele é escrito. Veja a [API síncrona](docs/guide/sync-api.pt-BR.md).

### `/v1`: compatível com a Assistants API da OpenAI

1. Cadastre o assistant: envie o JSON exportado da OpenAI para `POST /v1/assistants`.
2. No seu cliente, troque o endereço para `https://<seu-host>/v1`, a chave para uma das `AGENT_API_KEYS` e o `assistant_id` para o novo.

As runs funcionam por polling, com `requires_action` e `submit_tool_outputs`. `GET /v1/threads/{thread_id}/runs/{run_id}/steps` mostra o que a run fez. Não há streaming em `/v1`, e só são aceitas tools do tipo `function`. Veja a [API `/v1`](docs/guide/assistants-api.pt-BR.md).

## Provedores

| Provedor | Modelo | Chave |
| --- | --- | --- |
| OpenAI | `openai:...` | `OPENAI_API_KEY` |
| Anthropic | `anthropic:...` | `ANTHROPIC_API_KEY` |
| Google Gemini | `gemini:...` | `GEMINI_API_KEY` |
| xAI (Grok) | `xai:...` | `XAI_API_KEY` |
| OpenRouter | `openrouter:...` | `OPENROUTER_API_KEY` |

Um provedor fica ativo quando a chave dele está definida. Outras APIs compatíveis com a da OpenAI só precisam de configuração. Quais foram testados com chave real, apelidos e padrões: [Provedores](docs/guide/configuration.pt-BR.md#provedores).

## Arquitetura

```mermaid
flowchart LR
  P[Playground] --> S
  C["Seu cliente<br/>SDK, n8n, Node-RED"] --> V
  T[Telegram] <--> H
  subgraph A[Agent Server]
    S["API síncrona<br/>/chat"] --> E[Motor do agente]
    V["API /v1<br/>runs"] --> E
    H[Canais] --> E
    E --> R[Roteador de modelos]
    E --> D[(Memória ou PostgreSQL)]
  end
  R --> M["OpenAI, Anthropic, Gemini,<br/>Grok, OpenRouter"]
```

<details>
<summary>Estrutura do projeto</summary>

```text
backend/     Agent Server (Java 21, Spring Boot, LangChain4j, Gradle)
frontend/    Playground (React, Vite, Tailwind)
examples/    Clientes: Java, n8n, Node-RED
e2e/         Testes de ponta a ponta com Node-RED e LLM simulado, e o teste rápido dos provedores
docs/        Guia, referência da API, especificação geral e features
openspec/    Specs e changes (OpenSpec)
Dockerfile   Imagem única: backend e playground em um container
```

Pacotes e tecnologias: [Desenvolvimento](docs/guide/development.pt-BR.md).

</details>

## Deploy

O `Dockerfile` da raiz põe o backend e o playground em um só container, em uma só porta:

```bash
docker build -t agent-server .
docker run -p 127.0.0.1:3947:8080 -v agent-server-data:/data \
  -e OPENAI_API_KEY=... -e AGENT_API_KEYS=... \
  -e FRONTEND_USER=admin -e FRONTEND_PASSWORD=... \
  agent-server
```

- **Porta:** `127.0.0.1:3947` deixa o container só nesta máquina, para um proxy reverso com https na frente. Para publicar direto, tire o `127.0.0.1:`.
- **Proteja o playground:** defina `FRONTEND_USER` e `FRONTEND_PASSWORD` antes de expô-lo: ele passa a abrir numa página de login. Quem o abre pode ler, alterar e apagar todos os assistants, e trocar as chaves dos provedores.
- **Guarde as conversas:** use `AGENT_STORE=postgres`. Com o padrão `memory`, reiniciar apaga threads e runs.
- **Rode uma única instância:** ainda não há suporte a mais réplicas.

Railway, PostgreSQL e escala: [Deploy](docs/deployment.pt-BR.md).

## Documentação

| | |
| --- | --- |
| [Configuração](docs/guide/configuration.pt-BR.md) | variáveis, provedores, modelos, armazenamento, auditoria, autenticação |
| [Execução e deploy](docs/guide/running.pt-BR.md) | execução local, playground, Docker, rede com o Node-RED, Railway |
| [Canais do Telegram](docs/guide/telegram.pt-BR.md) | configuração, threads, áudio, imagens e PDF, migração de um bot do Node-RED |
| [Canais do WhatsApp](docs/guide/whatsapp.pt-BR.md) | número do WhatsApp Business, webhook, simulador local, custos |
| [Fluxos de tools](docs/guide/tool-flows.pt-BR.md) | tools que o servidor executa: nós HTTP e Postgres, conexões, publicação, execuções, visualizador de tabelas, limites, vindo do Node-RED |
| [Bases de conhecimento](docs/guide/knowledge-bases.pt-BR.md) | documentos que os assistants pesquisam antes de responder (RAG): requisitos, envio de arquivos, limites, custos, segurança |
| [Servidores MCP](docs/guide/mcp.pt-BR.md) | tools de outros serviços nos assistants: conexão, escolha, revisão de mudanças, limites, segurança |
| [API síncrona](docs/guide/sync-api.pt-BR.md) | `/chat`, streaming, arquivos, tools, erros |
| [API `/v1`](docs/guide/assistants-api.pt-BR.md) | rotas, migração, runs, diferenças em relação à OpenAI |
| [Referência da API](docs/collection/) | arquivo OpenAPI e coleção do Postman (em inglês) |
| [Deploy](docs/deployment.pt-BR.md) | imagem única, PostgreSQL, escala |
| [Desenvolvimento](docs/guide/development.pt-BR.md) | tecnologias, testes, pacotes, roadmap |
| [Exemplos](examples/README.pt-BR.md) | clientes em Python, Java, n8n e Node-RED |

## Licença

[Apache License 2.0](LICENSE).

O Agent Server é um projeto independente, sem vínculo com a OpenAI nem endosso dela. OpenAI e Assistants API são marcas da OpenAI.
