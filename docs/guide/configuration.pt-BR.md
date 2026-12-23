<p align="right"><a href="configuration.md">ENG</a> | <strong>PT</strong></p>

# Configuração

[← Voltar ao README](../../README.pt-BR.md)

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

O [`.env.example`](../../.env.example) lista todas as variáveis aceitas.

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
| `AGENT_SECRETS_KEY` | (vazio) | cifra os tokens dos bots do Telegram e os segredos das [conexões dos fluxos](tool-flows.pt-BR.md): 32 bytes em base64. Vazia = uma chave gerada com o primeiro [canal](telegram.pt-BR.md) em `secrets.key`, no diretório de dados |
| `AGENT_CHANNELS_RETENTION` | `30d` | mensagens de canal encerradas há mais tempo que isso são apagadas uma vez por dia; as threads ficam |
| `AGENT_FLOWS_ENABLED` | `true` | [fluxos de tools](tool-flows.pt-BR.md); `false` = `/flows` e `/flow-connections` respondem 404 e nenhum fluxo é oferecido ao modelo |
| `AGENT_FLOWS_ALLOWED_HOSTS` | (vazio) | hosts que o nó HTTP de um fluxo pode chamar mesmo em endereços privados ou de loopback, separados por vírgula (nomes ou IPs exatos) |
| `AGENT_FLOWS_ENV` | (vazio) | variáveis de ambiente que os fluxos podem ler como `{{env.NOME}}`, separadas por vírgula |
| `AGENT_FLOWS_EXECUTION_RETENTION` | `30d` | execuções de fluxo mais antigas que isso são apagadas uma vez por dia; os outros limites em [Fluxos de tools](tool-flows.pt-BR.md#limites) |
| `AGENT_CHANNELS_MAX_AUDIO` | `10m` | áudios mais longos enviados a um canal são recusados sem chamar o modelo |
| `AGENT_TIMEZONE` | `America/Sao_Paulo` | fuso horário das tools de sistema de data e hora |
| `AGENT_SYSTEM_TOOLS_MODE` | `all` | tools de sistema nas execuções com assistant: `all` = todas; `declared` = só as que o assistant declara (veja [Tools de sistema](sync-api.pt-BR.md#tools-de-sistema)) |
| `AGENT_ASSISTANTS_PERSIST` | `true` | assistants do `/v1` salvos em `data/assistants.json`; `false` os mantém só na memória (use com dados reais ou sensíveis) |
| `AGENT_MAX_TOOL_ROUNDS` | `10` | rodadas de tools do servidor por mensagem do usuário antes de parar |
| `PORT` | `8080` | porta HTTP (plataformas como a Railway a definem) |
| `AGENT_<PROVIDER>_MODELS` | (vazio) | modelos daquele provedor listados em `GET /models`, separados por vírgula (`AGENT_OPENAI_MODELS`, `AGENT_ANTHROPIC_MODELS`, `AGENT_GEMINI_MODELS`, `AGENT_OPENROUTER_MODELS`, `AGENT_XAI_MODELS`) |
| `AGENT_MODEL_SCORES` | `openrouter` | notas (inteligência, top semanal) e, quando o provedor não informa, o preço dos modelos servidos direto pela OpenAI, Anthropic, Gemini e xAI, a partir do mesmo modelo na lista pública da OpenRouter (sem chave); `off` = sem essa consulta |
| `AGENT_RUN_EXPIRES` | `600s` | quanto tempo uma run do `/v1` pode esperar em `requires_action` antes de virar `expired` |
| `AGENT_CHAT_SYSTEM_PROMPT` | (vazio) | prompt de sistema inicial do `/chat` (pode ser trocado com `PUT /system-prompt`) |

`LLM_API_KEY`, `AGENT_LLM_MODEL` e `AGENT_LLM_BASE_URL`, de configurações antigas, continuam funcionando. Variáveis de ambiente funcionam tanto quanto o `.env`. Nunca faça commit de chaves.

### Armazenamento

Com o padrão `AGENT_STORE=memory`, conversas e runs ficam na memória (um restart as apaga), e assistants e tools são salvos em `AGENT_DATA_DIR`. Com `AGENT_STORE=postgres` e `DATABASE_URL`, **tudo** vai para o PostgreSQL: assistants, tools, threads, mensagens, runs e auditoria. Assim, um novo deploy mantém todas as conversas, e o backend não precisa de volume. As tabelas vão para o schema da conexão: `public`, ou o de `?currentSchema=` num banco dividido com outros sistemas ([deploy](../deployment.pt-BR.md#um-banco-compartilhado-um-schema-para-o-agent-server)).

- **Tabelas:** são criadas pelas migrações do Flyway na subida (`backend/src/main/resources/db/migration`).
- **Primeira subida em um banco vazio:** `assistants.json`, `tools.json`, os fluxos, as conexões deles e as chaves de provedor salvas no playground (`provider-keys.json`) de `AGENT_DATA_DIR` são importados com os mesmos ids, então o `assistant_id` dos flows existentes continua valendo. Sem `tools.json`, o catálogo começa com as tools de exemplo. Uma tabela que já tem linhas nunca recebe importação.
- **Depois de um restart:** runs que estavam em `queued` ou `in_progress` viram `failed` com `server_error` ("The server restarted while the run was in progress."); `cancelling` vira `cancelled`; `requires_action` continua, e `submit_tool_outputs` a retoma.
- **Banco fora do ar:** o servidor não sobe (a mensagem mostra a `DATABASE_URL` sem a senha); se ele já estiver rodando, as rotas que precisam do banco respondem 503 `service_unavailable`, e `GET /health` continua no ar.
- **pgvector:** a imagem do compose (`pgvector/pgvector:pg17`) tem a extensão `vector` para RAG no futuro; o log de subida diz se ela está disponível. Nada a usa ainda.

```bash
# .env: AGENT_STORE=postgres e DATABASE_URL=postgresql://agent:agent@postgres:5432/agent
docker compose --profile postgres up --build
```

#### Auditoria

Cada chamada ao modelo, chamada de tool, mudança de status de run e alteração de assistants, tools e threads gera um evento, com `latency_ms` e tokens quando se aplicam. Os eventos nunca guardam texto de mensagem, argumentos ou resultados de tools, instruções ou chaves: quem chamou aparece como um hash de 12 caracteres da chave de API. Eles continuam existindo depois que a thread é apagada e são removidos após `AGENT_AUDIT_RETENTION`. As chamadas de um programa às rotas de conversa são eventos `api_call` (método, rota, status HTTP e hora; consultas seguidas da run agrupadas numa só), mostrados em Channels › **API** › **Calls** ([guia](telegram.pt-BR.md#calls)). Com `memory`, os últimos 1.000 eventos ficam na memória, todos os tipos juntos: os eventos `api_call` (cerca de 4 a 8 por run de um programa) deixam lugar para menos chamadas ao modelo, então o `GET /usage/costs` cobre um período mais curto. O PostgreSQL guarda todos até a retenção. É o primeiro lugar para olhar quando uma resposta demora:

```bash
curl -s -H "Authorization: Bearer $KEY" "http://localhost:8080/audit/events?thread_id=$ID&type=llm_call"
# [{"id":12,"at":"2026-11-03T14:02:11Z","type":"llm_call","thread_id":"thread_...","model":"openai:gpt-5.4-mini",
#   "latency_ms":2140,"prompt_tokens":812,"completion_tokens":64,"total_tokens":876,"outcome":"tool_call",...}]
```

### Autenticação

Todas as rotas exigem `Authorization: Bearer <chave>`, com uma chave listada em `AGENT_API_KEYS` (separadas por vírgula e independentes das chaves dos provedores de LLM) ou a chave do playground. Só `GET /health` e o preflight de CORS (`OPTIONS`) são abertos.

- **`AGENT_CORS_ALLOWED_ORIGINS`:** páginas de outras origens que podem chamar a API pelo navegador, como uma referência da API com console **Try it** (separadas por vírgula; aceita padrões: `https://voce.github.io,http://localhost:*`). Só a origem, sem caminho: `https://moises-paschoalick.github.io`, não `.../ai-agent-server/`. Vazia por padrão: aí o navegador recusa outras origens, e o playground (mesma origem) e os programas fora do navegador continuam funcionando. O `docker compose` e o `.env.example` já trazem a [documentação da API](https://moises-paschoalick.github.io/ai-agent-server/docs/) do projeto, para o **Try it** alcançar um servidor local; mude ou esvazie no `.env` e recrie o container (`docker compose up -d backend`). A chave continua indo em `Authorization`; o CORS só deixa o navegador enviá-la. Uma página da internet chamando `localhost` também pode precisar da permissão do navegador para acessar a rede local.

- **`AGENT_API_KEYS`:** as chaves dos seus próprios programas. Qualquer texto aleatório de pelo menos 24 caracteres serve (o servidor não sobe com uma menor); `openssl rand -hex 24` é uma forma de criar uma.
- **Chave do playground:** a que o proxy do playground envia. É `AGENT_API_KEY` ou, sem ela, uma chave que o backend gera uma vez em `playground.key`, no diretório de dados (`AGENT_PLAYGROUND_KEY_FILE` muda o arquivo), e o proxy lê. O servidor de desenvolvimento só a lê para um backend na mesma máquina, em `backend/data/` (uma IDE que roda o backend a partir da raiz do repositório grava em `data/`: defina `AGENT_PLAYGROUND_KEY_FILE` para os dois, ou `AGENT_API_KEY`). Front e backend em serviços separados, sem disco em comum, precisam de `AGENT_API_KEY` com o mesmo valor nos dois. O playground mostra a chave em **Configuration → API key**, para copiar no curl, em scripts ou na documentação da API: `GET /playground/api-key` só a devolve para quem já a envia, que é o caso do proxy, e responde 404 para uma chave de `AGENT_API_KEYS`. Quem abre o playground já usa a API por ele; proteja um playground público com `FRONTEND_USER` e `FRONTEND_PASSWORD`.

```bash
export KEY=<uma chave de AGENT_API_KEYS>   # usada nos exemplos com curl
curl -s http://localhost:8080/health                                   # aberta: {"status":"UP"}
curl -s -H "Authorization: Bearer $KEY" http://localhost:8080/tools    # protegida
```

Sem uma chave válida, a resposta é 401 `{"error":{"message":"...","code":"invalid_api_key"}}` (em `/v1/`, também com `type` e `param`); uma chave errada aparece mascarada (`sk-lo***xyz`). Com `AGENT_API_KEYS` vazia, só a chave do playground é aceita; sem nenhuma chave (nem variável, nem arquivo que possa ser gravado), o servidor sobe mesmo assim, registra um aviso no log e responde 401 em todas as rotas protegidas. A API não guarda estado: não há sessão, cookie nem token CSRF.
