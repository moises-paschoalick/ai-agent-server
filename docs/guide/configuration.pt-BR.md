<p align="right"><a href="configuration.md">ENG</a> | <strong>PT</strong></p>

# Configuração

[← Voltar ao README](../../README.pt-BR.md)

## TL;DR

- **Para começar:** copie `.env.example` para `.env` e defina a chave de um provedor. O resto tem valor padrão.
- **Para manter as conversas:** `AGENT_STORE=postgres` e `DATABASE_URL`. O padrão, `memory`, as perde no restart.
- **Em produção:** `FRONTEND_USER` e `FRONTEND_PASSWORD`, uma chave por programa em `AGENT_API_KEYS` e `AGENT_SECRETS_KEY` quando o disco não persiste.

## Pré-requisitos

- Java 21 ou mais novo
- A chave de API de pelo menos um provedor de LLM (OpenAI por padrão)
- Node.js 22 (frontend)
- Docker com Compose v2 (opcional: execução em container e testes E2E)

Não é preciso instalar o Gradle; use `./gradlew` dentro de `backend/`.

> **Vindo da estrutura antiga, de projeto único:** o projeto Java agora fica em `backend/`. No IntelliJ, abra a raiz do repositório e vincule `backend/` como projeto Gradle (ou abra `backend/` direto). Rode o servidor a partir de `backend/`; a pasta de dados padrão passa a ser `backend/data/` (mova a sua `data/` antiga para lá ou defina `AGENT_DATA_DIR`).

## O arquivo `.env`

Copie o modelo e preencha a chave de um provedor: é só o que uma execução local precisa. Um único `.env` na raiz do repositório serve para tudo: o backend o importa (a partir de `backend/`, lê `../.env` e depois um `.env` local, se houver), o servidor de desenvolvimento do frontend o lê e o `docker compose` o usa. Ele é ignorado pelo git.

```bash
cp .env.example .env
```

```properties
OPENAI_API_KEY=sk-...
# opcional, ativa mais provedores:
OPENROUTER_API_KEY=sk-or-...
# opcional, chaves dos seus próprios programas (veja Autenticação)
AGENT_API_KEYS=<pelo menos 24 caracteres aleatórios>
```

O [`.env.example`](../../.env.example) traz só o que muda entre rodar local e em produção: as chaves dos provedores e, depois, `AGENT_API_KEYS`, o login do playground, o armazenamento, `AGENT_SECRETS_KEY` e o modelo padrão. As demais variáveis estão neste guia ([Configurações gerais](#configurações-gerais), [Outras configurações](#outras-configurações)) e funcionam do mesmo jeito no `.env`.

### Provedores

Um provedor fica ativo quando a chave dele está definida; sem chave, continua declarado, mas inativo. Sem nenhuma chave o servidor sobe mesmo assim: as chamadas a um modelo respondem 400 dizendo o que definir, e o playground abre as configurações.

**Chaves pelo playground:** o menu do canto superior esquerdo, **Settings → LLM providers**, recebe a chave da OpenAI, da Anthropic e do OpenRouter (a API, `GET /providers` e `PUT`/`DELETE /providers/{id}/key`, aceita qualquer provedor declarado). A chave é cifrada com a chave dos segredos (AES-GCM, como os tokens dos bots), guardada em `provider-keys.json` no diretório de dados ou na tabela `provider_keys` com `AGENT_STORE=postgres`, e vale na hora, sem reiniciar. Ela nunca volta inteira: só os 7 primeiros e os 4 últimos caracteres. Uma chave definida por variável de ambiente prevalece e aparece só para leitura. Sem `AGENT_LLM_DEFAULT`, o modelo padrão acompanha as chaves: o recomendado do primeiro provedor que tiver uma. Quem abre o playground pode trocar essas chaves: defina `FRONTEND_USER` e `FRONTEND_PASSWORD` antes de expô-lo.

| Id do provedor | Tipo | Variável da chave | URL base | Testado com chave real |
| --- | --- | --- | --- | --- |
| `openai` | `openai-compatible` | `OPENAI_API_KEY` (ou `LLM_API_KEY`) | `AGENT_LLM_BASE_URL`, padrão `https://api.openai.com/v1` | sim |
| `openrouter` | `openai-compatible` | `OPENROUTER_API_KEY` | `https://openrouter.ai/api/v1` | veja o [teste rápido](development.pt-BR.md#teste-rápido-com-provedores-reais) |
| `xai` (Grok) | `openai-compatible` | `XAI_API_KEY` | `https://api.x.ai/v1` | veja o [teste rápido](development.pt-BR.md#teste-rápido-com-provedores-reais) |
| `anthropic` | `anthropic` | `ANTHROPIC_API_KEY` | padrão do provedor | ainda não ([teste rápido](development.pt-BR.md#teste-rápido-com-provedores-reais)) |
| `gemini` | `gemini` | `GEMINI_API_KEY` | padrão do provedor | ainda não ([teste rápido](development.pt-BR.md#teste-rápido-com-provedores-reais)) |

Qualquer outra API compatível com a da OpenAI só precisa de configuração, por exemplo:

```properties
agent.llm.providers.groq.type=openai-compatible
agent.llm.providers.groq.base-url=https://api.groq.com/openai/v1
agent.llm.providers.groq.api-key=${GROQ_API_KEY:}
```

Azure OpenAI, AWS Bedrock e modelos nos seus próprios servidores: veja [provedores compatíveis](providers.pt-BR.md).

### Escolha do modelo

Onde um `model` é aceito, ele é resolvido nesta ordem:

1. vazio → `agent.llm.default`
2. nome de um apelido (alias) → o destino do apelido
3. `provedor:modelo`, quando o prefixo é um provedor declarado (a divisão é no primeiro `:`, então `openrouter:meta-llama/llama-3.3-70b-instruct:free` funciona)
4. qualquer outro valor → o provedor padrão, com o valor inteiro como nome do modelo

Apelidos:

```properties
agent.llm.aliases.fast.model=openrouter:meta-llama/llama-3.3-70b-instruct:free
agent.llm.aliases.fast.temperature=0.2
```

### Modelos recomendados

A chave de um provedor basta: o servidor escolhe os modelos.

| Provedor | Escreve assistants e tools | Modelo padrão do chat |
| --- | --- | --- |
| OpenAI | `gpt-6.2-sol` | `gpt-5.4-mini` |
| Anthropic | `claude-sonnet-5-5` | `claude-haiku-5-5` |
| Gemini | `gemini-4-hydrogen` | `gemini-3.8-flash` |
| OpenRouter | `anthropic/claude-sonnet-5.5` | `anthropic/claude-haiku-5.5` |
| xAI | `grok-4.7` | `grok-4.7` |

Com várias chaves, o primeiro nesta ordem é o provedor padrão. `AGENT_LLM_DEFAULT` muda o modelo padrão, e a geração usa o modelo recomendado do provedor dele. Com outra `AGENT_LLM_BASE_URL` (Ollama, um proxy), a geração usa o modelo global de `/model`. `POST /assistants/generate` e `POST /tools/generate` também aceitam `model`.

### Configurações gerais

| Variável | Padrão | Para que serve |
| --- | --- | --- |
| `AGENT_LLM_DEFAULT` | o modelo de chat [recomendado](#modelos-recomendados) do primeiro provedor com chave | modelo padrão (`provedor:modelo`) |
| `AGENT_LLM_TEMPERATURE` | `0.3` | temperatura padrão (chamada > apelido > esta) |
| `AGENT_LLM_TIMEOUT` | `60s` | tempo limite por chamada ao LLM (pode mudar por provedor); numa conversa, a maior espera pelo próximo pedaço da resposta |
| `AGENT_LLM_MAX_RETRIES` | `2` | novas tentativas do cliente (pode mudar por provedor) |
| `AGENT_LLM_MAX_TOKENS` | `4096` | máximo de tokens em cada resposta de uma conversa (playground, `/v1` e canais), em todos os provedores, inclusive a Anthropic; uma resposta cortada termina a run como `incomplete` (`max_completion_tokens`). O raciocínio também conta: aumente se um modelo que raciocina der respostas cortadas ou vazias. `0` desliga o limite |
| `AGENT_STORE` | `memory` | onde os dados ficam: `memory` (conversas e runs na memória, assistants e tools em `AGENT_DATA_DIR`) ou `postgres` (tudo no PostgreSQL, veja [Armazenamento](#armazenamento)) |
| `DATABASE_URL` | (vazio) | PostgreSQL para `AGENT_STORE=postgres`: `postgresql://user:password@host:port/db` (como a Railway fornece) ou `jdbc:postgresql://...`; a senha nunca vai para o log |
| `AGENT_AUDIT_RETENTION` | `90d` | eventos de auditoria mais antigos que isso são apagados uma vez por dia |
| `AGENT_DATA_DIR` | `./data` | pasta de `tools.json`, `assistants.json` e `channels.json` e das chaves geradas `playground.key` e `secrets.key` (todos ignorados pelo git); com `postgres`, os arquivos JSON só são lidos na primeira importação. Um backup da pasta leva as chaves junto dos tokens cifrados |
| `AGENT_SECRETS_KEY` | (vazio) | cifra todos os segredos que o servidor guarda: tokens dos canais, segredos das [conexões dos fluxos](tool-flows.pt-BR.md), credenciais [MCP](mcp.pt-BR.md) e chaves de provedor digitadas em **Settings** (veja [Chaves](#chaves)): 32 bytes em base64. Vazia = uma chave gerada com o primeiro segredo em `secrets.key`, no diretório de dados |
| `AGENT_CHANNELS_RETENTION` | `30d` | mensagens de canal encerradas há mais tempo que isso são apagadas uma vez por dia; as threads ficam |
| `AGENT_FLOWS_ENABLED` | `true` | [fluxos de tools](tool-flows.pt-BR.md); `false` = `/flows` e `/flow-connections` respondem 404 e nenhum fluxo é oferecido ao modelo |
| `AGENT_FLOWS_ALLOWED_HOSTS` | (vazio) | hosts que o nó HTTP de um fluxo pode chamar mesmo em endereços privados ou de loopback, separados por vírgula (nomes ou IPs exatos) |
| `AGENT_FLOWS_ENV` | (vazio) | variáveis de ambiente que os fluxos podem ler como `{{env.NOME}}`, separadas por vírgula |
| `AGENT_FLOWS_EXECUTION_RETENTION` | `30d` | execuções de fluxo mais antigas que isso são apagadas uma vez por dia; os outros limites em [Fluxos de tools](tool-flows.pt-BR.md#limites) |
| `AGENT_CHANNELS_MAX_AUDIO` | `10m` | áudios mais longos enviados a um canal são recusados sem chamar o modelo |
| `AGENT_CHANNELS_CLIENT_TOOL_WAIT` | `30s` | quanto tempo uma tool do cliente chamada num canal espera o resultado antes de o modelo continuar sem ele; `0s` nunca espera |
| `AGENT_TIMEZONE` | `America/Sao_Paulo` | fuso horário das tools de sistema de data e hora |
| `AGENT_SYSTEM_TOOLS_MODE` | `all` | tools de sistema nas execuções com assistant: `all` = todas; `declared` = só as que o assistant declara (veja [Tools de sistema](sync-api.pt-BR.md#tools-de-sistema)) |
| `AGENT_ASSISTANTS_PERSIST` | `true` | assistants do `/v1` salvos em `data/assistants.json`; `false` os mantém só na memória (use com dados reais ou sensíveis) |
| `AGENT_MAX_TOOL_ROUNDS` | `10` | rodadas de tools do servidor por mensagem do usuário antes de parar |
| `PORT` | `8947` (`8080` dentro das imagens) | porta HTTP (plataformas como a Railway a definem) |
| `AGENT_<PROVIDER>_MODELS` | (vazio) | modelos daquele provedor listados em `GET /models`, separados por vírgula (`AGENT_OPENAI_MODELS`, `AGENT_ANTHROPIC_MODELS`, `AGENT_GEMINI_MODELS`, `AGENT_OPENROUTER_MODELS`, `AGENT_XAI_MODELS`) |
| `AGENT_MODEL_SCORES` | `openrouter` | notas (inteligência, top semanal) e, quando o provedor não informa, o preço dos modelos servidos direto pela OpenAI, Anthropic, Gemini e xAI, a partir do mesmo modelo na lista pública da OpenRouter (sem chave); `off` = sem essa consulta |
| `AGENT_RUN_EXPIRES` | `600s` | quanto tempo uma run do `/v1` pode esperar em `requires_action` antes de virar `expired` |
| `AGENT_CHAT_SYSTEM_PROMPT` | (vazio) | prompt de sistema inicial do `/chat` (pode ser trocado com `PUT /system-prompt`) |

### Outras configurações

| Variável | Padrão | Para que serve |
| --- | --- | --- |
| `AGENT_LLM_DISCOVERY` | `true` | `GET /v1/models` também lista os modelos que cada provedor ativo publica; `false` = só os favoritos (`AGENT_<PROVEDOR>_MODELS`). Para um provedor só: `agent.llm.providers.<id>.discover=false` |
| `AGENT_LLM_DISCOVERY_TTL` | `1h` | por quanto tempo a lista de modelos de um provedor é guardada |
| `AGENT_LLM_DISCOVERY_FAILURE_TTL` | `1m` | quanto tempo uma listagem que falhou espera para ser tentada de novo |
| `AGENT_LLM_DISCOVERY_TIMEOUT` | `5s` | espera máxima pela listagem de um provedor |
| `AGENT_EMBEDDING_MODEL` | (vazio) | `provedor:modelo` que as novas bases de conhecimento usam quando nenhum é escolhido. Vazia: `openai:text-embedding-3-small` com chave da OpenAI, senão `gemini:gemini-embedding-001` com chave do Gemini. Veja [modelos de embedding](providers.pt-BR.md#modelos-de-embedding) |
| `AGENT_KNOWLEDGE_MAX_CHUNKS` | `40000` | trechos que um assistant pode pesquisar, somando as bases de conhecimento dele. Ligar uma base que passa disso devolve 400; quando uma base já ligada cresce além do limite, tudo continua sendo pesquisado e o painel avisa que a busca pode ficar lenta |
| `APIFY_TOKEN` | (vazio) | token de uma conta no [Apify](https://apify.com), que busca as legendas dos [vídeos do YouTube](knowledge-bases.pt-BR.md#vídeos-do-youtube) adicionados às bases de conhecimento e cobra por cada um. Vazio: só os vídeos ficam indisponíveis |
| `AGENT_MCP_ENABLED` | `true` | [servidores MCP](mcp.pt-BR.md); `false` = `/mcp-servers` responde 404 e nenhuma tool MCP é oferecida ou executada |
| `AGENT_MCP_ALLOWED_HOSTS` | (vazio) | hosts de servidores MCP liberados mesmo em endereços privados ou de loopback, e com `http://`, separados por vírgula (nomes ou IPs exatos). `AGENT_FLOWS_ALLOWED_HOSTS` não vale para o MCP |
| `AGENT_IMAGE_MODEL` | (vazio) | geração de imagens (tool `generate_image`), desligada quando vazia, por exemplo `openai:gpt-image-2`: cada imagem é uma chamada paga à OpenAI, com a chave da openai. Ligada, o `/chat` sem assistant pode gerar imagens, e um assistant do `/v1` só quando declara uma function chamada `generate_image` |
| `AGENT_IMAGE_SIZE` | `1024x1024` | `1024x1024`, `1536x1024` ou `1024x1536` |
| `AGENT_IMAGE_MAX_PER_MESSAGE` | `2` | imagens por mensagem do usuário |
| `AGENT_IMAGE_TIMEOUT` | `120s` | espera máxima por uma imagem |
| `AGENT_FLOWS_MAX_CONCURRENT` | `20` | execuções de [fluxos](tool-flows.pt-BR.md#limites) ao mesmo tempo; as seguintes esperam |
| `AGENT_FLOWS_TIMEOUT` | `30s` | uma execução de fluxo |
| `AGENT_FLOWS_MAX_STEPS` | `200` | nós executados numa execução |
| `AGENT_FLOWS_MAX_MSG_BYTES` | `1MB` | mensagem passada entre os nós |
| `AGENT_FLOWS_HTTP_MAX_BYTES` | `1MB` | resposta lida pelo nó HTTP |
| `AGENT_FLOWS_HTTP_TIMEOUT` | `10s` | uma chamada do nó HTTP |
| `AGENT_FLOWS_POSTGRES_STATEMENT_TIMEOUT` | `5s` | um comando do nó Postgres |
| `AGENT_FLOWS_POSTGRES_MAX_ROWS` | `1000` | linhas que o nó Postgres devolve |
| `AGENT_TELEGRAM_API_URL` | `https://api.telegram.org` | endereço da Bot API, só para um servidor local da Bot API ou um falso em testes |
| `AGENT_WHATSAPP_API_URL` | `https://graph.facebook.com` | endereço da Graph API, só para o [simulador local](whatsapp.pt-BR.md#testar-sem-conta-na-meta) |
| `AGENT_WHATSAPP_GRAPH_VERSION` | `v27.0` | versão da Graph API usada pelos canais do WhatsApp |
| `AGENT_WEB_CHAT_MESSAGES_PER_MINUTE_PER_IP`, `AGENT_WEB_CHAT_MESSAGES_PER_HOUR_PER_VISITOR`, `AGENT_WEB_CHAT_MESSAGES_PER_DAY_PER_CHANNEL` | `10`, `30`, `1000` | limites padrão de mensagens do [chat web](web-channel.pt-BR.md#segurança-e-limites); cada canal pode ter os seus |
| `AGENT_WEB_CHAT_VISITORS_PER_HOUR_PER_IP` | `20` | visitantes novos do chat web por IP por hora |
| `AGENT_WEB_CHAT_TOKEN_TTL` | `24h` | por quanto tempo o token do visitante vale sem uso; cada resposta o renova. Depois, o widget começa uma conversa nova |
| `AGENT_WEB_CHAT_TOKEN_MAX_AGE` | `7d` | por quanto tempo o mesmo visitante vale, mesmo em uso |
| `AGENT_TRUSTED_PROXIES` | `127.0.0.0/8,::1/128,100.64.0.0/10` | proxies cujo `X-Forwarded-For` vale quando a tela de login limita as senhas erradas e o chat web limita as mensagens por IP (CIDR, separados por vírgula); acrescente o proxy reverso da empresa, senão todo visitante conta como esse proxy |
| `AGENT_PLAYGROUND_KEY_FILE` | `playground.key` em `AGENT_DATA_DIR` | arquivo da [chave do playground](#chaves) gerada |
| `BACKEND_URL` | `http://localhost:8947` (`http://backend:8080` na imagem) | endereço do backend para o servidor de desenvolvimento do front (`npm run dev`) e a imagem dele; o `docker compose` define o seu |
| `FRONTEND_PORT`, `AGENT_PORT` | `3947`, `8947` | portas do playground e da API nesta máquina, publicadas pelo `docker compose` |
| `AGENT_BIND` | `127.0.0.1` | interface em que o `docker compose` publica as duas portas; `0.0.0.0` abre na rede (troque antes `FRONTEND_PASSWORD`) |
| `POSTGRES_USER`, `POSTGRES_PASSWORD`, `POSTGRES_DB` | `agent` | credenciais do serviço `postgres` do compose; troque fora do uso local |

`LLM_API_KEY`, `AGENT_LLM_MODEL` e `AGENT_LLM_BASE_URL`, de configurações antigas, continuam funcionando. Variáveis de ambiente funcionam tanto quanto o `.env`. Nunca faça commit de chaves.

### Armazenamento

Com o padrão `AGENT_STORE=memory`, conversas e runs ficam na memória (um restart as apaga), e assistants e tools são salvos em `AGENT_DATA_DIR`. Com `AGENT_STORE=postgres` e `DATABASE_URL`, **tudo** vai para o PostgreSQL: assistants, tools, threads, mensagens, runs e auditoria. Assim, um novo deploy mantém todas as conversas, e o backend não precisa de volume. As tabelas vão para o schema da conexão: `public`, ou o de `?currentSchema=` num banco dividido com outros sistemas ([deploy](../deployment.pt-BR.md#um-banco-compartilhado-um-schema-para-o-agent-server)).

- **Tabelas:** são criadas pelas migrações do Flyway na subida (`backend/src/main/resources/db/migration`).
- **Primeira subida em um banco vazio:** `assistants.json`, `tools.json`, os fluxos, as conexões deles, os servidores MCP (`mcp-servers.json`) e as chaves de provedor salvas no playground (`provider-keys.json`) de `AGENT_DATA_DIR` são importados com os mesmos ids, então o `assistant_id` dos flows existentes continua valendo. Sem `tools.json`, o catálogo começa com as tools de exemplo. Uma tabela que já tem linhas nunca recebe importação.
- **Depois de um restart:** runs que estavam em `queued` ou `in_progress` viram `failed` com `server_error` ("The server restarted while the run was in progress."); `cancelling` vira `cancelled`; `requires_action` continua, e `submit_tool_outputs` a retoma.
- **Banco fora do ar:** o servidor não sobe (a mensagem mostra a `DATABASE_URL` sem a senha); se ele já estiver rodando, as rotas que precisam do banco respondem 503 `service_unavailable`, e `GET /health` continua no ar.
- **pgvector:** a imagem do compose (`pgvector/pgvector:pg17`) tem a extensão `vector`, de que as [bases de conhecimento](knowledge-bases.pt-BR.md) precisam. Sem ela, só elas ficam indisponíveis; o log de subida diz se ela existe.

```bash
# .env: AGENT_STORE=postgres e DATABASE_URL=postgresql://agent:agent@postgres:5432/agent
docker compose --profile postgres up --build
```

#### Auditoria

Cada chamada ao modelo, chamada de tool, mudança de status de run e alteração de assistants, tools e threads gera um evento, com `latency_ms` e tokens quando se aplicam. Os eventos nunca guardam texto de mensagem, argumentos ou resultados de tools, instruções ou chaves: quem chamou aparece como um hash de 12 caracteres da chave de API. Eles continuam existindo depois que a thread é apagada e são removidos após `AGENT_AUDIT_RETENTION`. As chamadas de um programa às rotas de conversa são eventos `api_call` (método, rota, status HTTP e hora; consultas seguidas da run agrupadas numa só), mostrados em Channels › **API** › **Calls** ([guia](telegram.pt-BR.md#calls)). Com `memory`, os últimos 1.000 eventos ficam na memória, todos os tipos juntos: os eventos `api_call` (cerca de 4 a 8 por run de um programa) deixam lugar para menos chamadas ao modelo, então o `GET /usage/costs` cobre um período mais curto. O PostgreSQL guarda todos até a retenção. É o primeiro lugar para olhar quando uma resposta demora:

```bash
curl -s -H "Authorization: Bearer $KEY" "http://localhost:8947/audit/events?thread_id=$ID&type=llm_call"
# [{"id":12,"at":"2026-11-03T14:02:11Z","type":"llm_call","thread_id":"thread_...","model":"openai:gpt-5.4-mini",
#   "latency_ms":2140,"prompt_tokens":812,"completion_tokens":64,"total_tokens":876,"outcome":"tool_call",...}]
```

### Chaves

| Chave | Quem usa | É gerada? | Quando definir |
| --- | --- | --- | --- |
| `OPENAI_API_KEY`, `ANTHROPIC_API_KEY`, `GEMINI_API_KEY`, `OPENROUTER_API_KEY`, `XAI_API_KEY` | o backend, para chamar o provedor | não; também pode ser digitada no playground (**Settings**), guardada cifrada com `AGENT_SECRETS_KEY` | ao menos uma, ou o playground pede |
| `AGENT_API_KEYS` | os seus programas (`Authorization: Bearer`) e o playground quando roda num serviço separado | não | em produção, uma chave por programa; ao menos 24 caracteres (`openssl rand -hex 24`) |
| chave do playground | o proxy do playground, que a acrescenta a toda chamada de `/api`; nunca chega ao navegador | sim: `playground.key` no diretório de dados, com `AGENT_PLAYGROUND_KEY_GENERATE` ligada | nunca, local ou no `docker compose`. Front e backend em serviços separados: uma chave só para o playground, em `AGENT_API_KEYS` e em `AGENT_PLAYGROUND_KEY` |
| `AGENT_PLAYGROUND_KEY` | o front (servidor de desenvolvimento e imagem): a chave que ele envia. No backend, só marca qual das `AGENT_API_KEYS` é a do playground, para as runs dele aparecerem em Channels › **Playground** e o **Settings** mostrá-la; fora da lista, é ignorada com aviso | não | só com front e backend em serviços separados, com o mesmo valor nos dois e presente em `AGENT_API_KEYS` |
| `AGENT_PLAYGROUND_KEY_GENERATE` | o backend | — | `true` (padrão) fora de container e no `docker compose`; `false` na imagem do backend e na imagem única, onde só valem as `AGENT_API_KEYS`. Defina `true` na imagem do backend com um front que lê o arquivo da chave de um volume em comum, como faz o compose |
| `AGENT_SECRETS_KEY` | o backend: a chave de todos os segredos que ele guarda. Os tokens dos bots do Telegram, o token de acesso e o app secret dos canais do WhatsApp, os segredos das [conexões dos fluxos](tool-flows.pt-BR.md), as credenciais [MCP](mcp.pt-BR.md) e as chaves de provedor digitadas em **Settings**. Também cifra os tokens dos visitantes do [chat web](web-channel.pt-BR.md) | sim: `secrets.key` no diretório de dados, com o primeiro segredo | quando o diretório de dados não persiste (por exemplo `AGENT_STORE=postgres` sem volume): copie o conteúdo de `secrets.key`. Com outra chave, todos os tokens e segredos precisam ser digitados de novo, e os visitantes do chat web começam outra conversa |
| `FRONTEND_USER`, `FRONTEND_PASSWORD` | a tela de login do playground; o backend confere | o `docker compose` usa `admin`/`admin` | antes de expor o playground; mesmos valores no front e no backend quando são serviços separados. Vazias as duas, o login fica desligado |

Nos exemplos de cliente (curl, a [coleção da API](../collection/README.md), [`examples/`](../../examples/README.pt-BR.md)), `API_KEY` é a chave que o programa envia: uma das `AGENT_API_KEYS`. O `AGENT_API_KEY` de instalações antigas deixou de ser lido: o backend e a imagem do front avisam no log, sem mostrar o valor.

### Autenticação

Todas as rotas exigem `Authorization: Bearer <chave>`, com uma chave listada em `AGENT_API_KEYS` (separadas por vírgula e independentes das chaves dos provedores de LLM) ou a chave do playground. Ficam abertos, sem chave: `GET /health`, o preflight de CORS (`OPTIONS`), o webhook dos [canais do WhatsApp](whatsapp.pt-BR.md) (`/public/whatsapp/`, conferido pela assinatura da Meta) e o [chat web](web-channel.pt-BR.md) (`/public/channels/` e `/public/web-chat.js`, com token de visitante e limites próprios).

- **`AGENT_CORS_ALLOWED_ORIGINS`:** páginas de outras origens que podem chamar a API pelo navegador, como uma referência da API com console **Try it** (separadas por vírgula; aceita padrões: `https://voce.github.io,http://localhost:*`). Só a origem, sem caminho: `https://moises-paschoalick.github.io`, não `.../ai-agent-server/`. Vazia por padrão: aí o navegador recusa outras origens, e o playground (mesma origem) e os programas fora do navegador continuam funcionando. O `docker compose` já traz por padrão a [documentação da API](https://moises-paschoalick.github.io/ai-agent-server/docs/) do projeto, para o **Try it** alcançar um servidor local; mude ou esvazie no `.env` e recrie o container (`docker compose up -d backend`). A chave continua indo em `Authorization`; o CORS só deixa o navegador enviá-la. Uma página da internet chamando `localhost` também pode precisar da permissão do navegador para acessar a rede local.

- **`AGENT_API_KEYS`:** as chaves dos seus próprios programas. Qualquer texto aleatório de pelo menos 24 caracteres serve (o servidor não sobe com uma menor); `openssl rand -hex 24` é uma forma de criar uma.
- **Chave do playground:** a que o proxy do playground envia. Com `AGENT_PLAYGROUND_KEY_GENERATE` ligada (local e no `docker compose`), o backend a gera uma vez em `playground.key`, no diretório de dados (`AGENT_PLAYGROUND_KEY_FILE` muda o arquivo), e o proxy a lê. O servidor de desenvolvimento só a lê para um backend na mesma máquina, em `backend/data/` (uma IDE que roda o backend a partir da raiz do repositório grava em `data/`: defina `AGENT_PLAYGROUND_KEY_FILE` para os dois). Front e backend em serviços separados, sem disco em comum, usam uma chave só para o playground: em `AGENT_API_KEYS` e em `AGENT_PLAYGROUND_KEY` nos dois (veja [Chaves](#chaves)). O playground mostra a chave em **Configuration → API key**, para copiar no curl, em scripts ou na documentação da API: `GET /playground/api-key` só a devolve para quem já a envia, que é o caso do proxy, e responde 404 para outra chave de `AGENT_API_KEYS`. Quem abre o playground já usa a API por ele; proteja um playground público com `FRONTEND_USER` e `FRONTEND_PASSWORD`.

```bash
export KEY=<uma chave de AGENT_API_KEYS>   # usada nos exemplos com curl
curl -s http://localhost:8947/health                                   # aberta: {"status":"UP"}
curl -s -H "Authorization: Bearer $KEY" http://localhost:8947/tools    # protegida
```

Sem uma chave válida, a resposta é 401 `{"error":{"message":"...","code":"invalid_api_key"}}` (em `/v1/`, também com `type` e `param`); uma chave errada aparece mascarada (`sk-lo***xyz`). Com `AGENT_API_KEYS` vazia, só a chave do playground gerada é aceita; sem nenhuma chave (geração desligada, ou um arquivo que não pode ser gravado), o servidor sobe mesmo assim, registra um aviso no log e responde 401 em todas as rotas protegidas. A API não guarda estado: não há sessão, cookie nem token CSRF.
