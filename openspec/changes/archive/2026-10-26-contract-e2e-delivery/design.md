# Design

## Context

Ver proposal.md (Why). O que existe hoje:

- **Testes:**
  - `./gradlew test` roda offline, com o provedor `stub` (`StubChatModel`) e as propriedades de teste em `src/test/resources/config/`.
  - O `VendorIsolationTest` (CA-10) já existe.
  - Os testes do `/v1` checam campos com `jsonPath`, um a um, sem um contrato central.
- **Views do `/v1`:** `AssistantView`, `ThreadView`, `MessageView`, `RunView`, `ListResponse` e `DeletedResponse` (snake_case via `@JsonNaming`). Faltam campos do objeto oficial da OpenAI (ver specs `v1-*`).
- **Configuração:**
  - `.env` é importado como opcional (`spring.config.import=optional:file:.env[.properties]`), então o container funciona só com variáveis de ambiente.
  - Não há `server.port`.
  - O provedor `openai` aceita `AGENT_LLM_BASE_URL`, o que permite apontá-lo para um mock.
- **Ambiente:** não há CI nem `Dockerfile`. Gradle 9.3.1 via wrapper; Java 21.
- **Chaves:** o `.env` local só tem chave da OpenAI (`LLM_API_KEY`).

## Goals / Non-Goals

**Goals:**
- Uma divergência de formato em qualquer objeto do `/v1` quebra o `./gradlew test`, com o caminho do campo na mensagem.
- O E2E roda com um comando, determinístico, sem chave real.
- A mesma imagem serve ao compose local, ao E2E e à Railway.

**Non-Goals:**
- Validar contra o OpenAPI oficial da OpenAI. As fixtures são escritas à mão a partir da documentação.
- Rodar o E2E no CI (Q-4).
- Publicar a imagem em registry ou automatizar o deploy.

## Decisions

### D1. Formato próprio de fixture, não JSON Schema

Cada fixture (`src/test/resources/contract/<objeto>.json`) é um exemplo do objeto em que cada valor é um marcador de tipo:

```json
{"id": "id:run", "object": "const:thread.run", "created_at": "integer",
 "required_action": "null", "usage": {"prompt_tokens": "integer", ...},
 "tools": [{"type": "string", "function": {"name": "string", ...}}],
 "metadata": "map", "temperature": "number|null", "tool_choice": "any"}
```

**Marcadores:**
- tipos: `string`, `integer`, `number`, `boolean`, `null`, `map` (objeto de strings), `any`;
- uniões com `|`;
- `const:<valor>`;
- `id:<prefixo>` (`^<prefixo>_[A-Za-z0-9]{24}$`);
- `call-id` (`^call_`);
- `json-string` (string que é um objeto JSON).

Objeto aninhado vira sub-fixture; array com um elemento valida todos os itens, e `[]` exige array vazio.

Um `ContractValidator` (test support) compara a resposta com a fixture e junta todos os erros (`$.data[0].usage.total_tokens: expected integer, got string`, campo faltando, campo extra) antes de falhar.

Para status de run, há uma fixture por status (`run-requires_action.json`, `run-completed.json` etc.), porque o que é `null` muda com o status.

- **Alternativa:** JSON Schema com `networknt/json-schema-validator`. Traz uma dependência nova e fixtures bem mais verbosas para o mesmo ganho.
- **Alternativa:** snapshot da resposta inteira. Ids e datas variam, então exigiria normalização e falharia por valores, não por formato.

### D2. `ContractTest` usa o servidor real com o modelo stub

Um `@SpringBootTest` com MockMvc e a `ClockConfig` mutável (a mesma ideia do `RunExpirationTest`) produz cada objeto pelo fluxo normal:

- **assistant:** de um export;
- **thread e message:** com uma resposta do assistente, o que preenche `assistant_id` e `run_id`;
- **runs:**
  - `queued` (resposta da criação);
  - `requires_action`;
  - `completed` com `usage`;
  - `failed` (falha do stub);
  - `incomplete` (`max-tool-rounds=1`);
  - `cancelled`;
  - `expired` (relógio avançado);
- **outros:** as listas de assistants, messages e runs, os dois `*.deleted` e um erro 404.

Cada resposta passa pelo validador com a fixture do objeto.

### D3. Campos novos nas views, com valores constantes

- **`AssistantView`:** `tool_resources` com `Map.of()`.
- **`ThreadView`:** `tool_resources` com `Map.of()`.
- **`MessageView`:**
  - `status` `"completed"`;
  - `incomplete_details` `null`;
  - `completed_at` igual a `created_at`;
  - `incomplete_at` `null`.
- **`RunView`:**
  - `max_prompt_tokens` e `max_completion_tokens` `null`;
  - `truncation_strategy` `{"type":"auto","last_messages":null}`;
  - `response_format` `"auto"`.

Nada disso é guardado no modelo de domínio: é constante de apresentação. Na entrada, os valores enviados pelo cliente nesses campos continuam ignorados. Os testes atuais que conferem o conjunto de campos são atualizados.

### D4. Imagem multi-stage, porta via `PORT`

**`Dockerfile`:**
1. **Estágio `build`:** `eclipse-temurin:21-jdk`. Copia primeiro o wrapper e os arquivos do Gradle (cache de dependências) e depois `src`; roda `./gradlew bootJar -x test`.
2. **Estágio final:** `eclipse-temurin:21-jre`:
   - usuário `app` não-root;
   - `WORKDIR /app`, com `AGENT_DATA_DIR=/app/data` e `VOLUME /app/data`;
   - `EXPOSE 8080`;
   - `HEALTHCHECK` com `curl -fs http://localhost:${PORT:-8080}/health`. Se a imagem JRE não trouxer `curl`, ele é instalado.
   - `ENTRYPOINT ["java","-XX:MaxRAMPercentage=75","-jar","app.jar"]`.

**`.dockerignore`:** exclui `.env*` (exceto `.env.example`), `data/`, `build/`, `.gradle/`, `.idea/`, `.claude/`, `e2e/` e `docs/`.

**Porta:** `server.port=${PORT:8080}` em `application.properties`. A Railway injeta `PORT`; localmente fica 8080 (Q-5).

**`docker-compose.yml`:** serviço `agentcore` com build `.`, `env_file: .env` (opcional, `required: false`), porta `${AGENTCORE_PORT:-8080}:8080` e volume nomeado `agentcore-data:/app/data`. Foi escolhido um volume nomeado em vez do bind `./data`: o container roda com um uid próprio (10001), que não teria permissão de escrita no `data/` do host, e assim os dados do container não se misturam com os do app rodando na IDE.

**Railway:** usa o `Dockerfile` direto. Volume em `/app/data`, se quiser manter tools e assistants. As variáveis são as do `.env.example`. Não há arquivo de config da Railway; o README documenta.

- **Alternativa:** buildpacks (`bootBuildImage`). Menos controle sobre usuário, healthcheck e volume, e não serve igual ao compose do E2E.

### D5. E2E: quatro serviços no compose, scripts em Node sem dependências

Em `docker-compose.e2e.yml`:

| Serviço | Imagem | Papel |
| --- | --- | --- |
| `mock-llm` | `node:22-alpine` + `e2e/mock-llm/server.mjs` | `POST /v1/chat/completions` no formato da OpenAI; healthcheck em `/health` |
| `agentcore` | build do `Dockerfile` | `OPENAI_API_KEY=mock-key`, `AGENT_LLM_BASE_URL=http://mock-llm:4010/v1`, `AGENT_LLM_DEFAULT=openai:mock-model`, `AGENT_API_KEYS=e2e-key`, `AGENT_ASSISTANTS_PERSIST=false`; healthcheck da imagem |
| `node-red` | `nodered/node-red:4.0.9` | o entrypoint roda `e2e/scripts/setup.mjs`, que cadastra `e2e/assistants/{orders-support,weather}.json` e grava `ORDERS_ASSISTANT_ID` e `WEATHER_ASSISTANT_ID` em `/tmp/assistants.env`; depois exporta essas variáveis, junta os três flows em `/data/e2e-flows.json` (`FLOWS=e2e-flows.json`) e inicia o Node-RED; healthcheck em `127.0.0.1:1880` |
| `e2e-runner` | `node:22-alpine` + `e2e/scripts/run.mjs` | chama `POST http://node-red:1880/e2e/{orders,weather,retry}`, confere cada resultado, imprime PASS/FAIL e sai com 0 ou 1 |

A ordem é garantida por `depends_on` com `condition: service_healthy`.

O setup roda dentro do container do Node-RED porque `--exit-code-from` implica `--abort-on-container-exit`: um serviço one-shot de setup terminando, mesmo com código 0, derrubava o ambiente antes do runner. A imagem do Node-RED já traz um `/data/flows.json` do root, sem permissão de escrita; por isso o arquivo gerado é outro, apontado por `FLOWS`.

Os scripts usam só `fetch` e `node:http`, sem `npm install`, o que mantém o E2E offline depois do pull das imagens. A porta do `agentcore` não é publicada no host; só a do Node-RED (`E2E_NODE_RED_PORT`, padrão 1880), para inspecionar os flows.

- **Alternativa:** serviço `setup` separado, com volume compartilhado. É incompatível com `--exit-code-from`, como explicado acima.
- **Alternativa:** `setup.sh` com `curl` e `jq`. Exigiria uma imagem a mais.

### D6. Mock decide pelo conteúdo, não pela ordem

O `server.mjs` olha a última mensagem do request:

- **`role: tool`:** responde texto `"<resumo>: <conteúdo da tool>"` (orders: `Order <id> status: <output>`; weather: `Weather in <city>: <output>`), usando a tool call anterior para saber qual era.
- **`role: user`:**
  - com `order` e um id no padrão `[A-Z]-\d+`: responde `tool_calls` com `get_order_status` e `{"order_id":"<id>"}`;
  - com `weather` e uma cidade: responde `get_weather` com `{"city":"<cidade>","unit":"celsius"}`;
  - qualquer outro texto: responde `"Hello from the mock."`.

As respostas seguem o formato oficial (`id`, `object`, `created`, `model`, `choices[0].message`, `finish_reason`, `usage`), e o id da tool call é `call_` com 24 caracteres. Por ser função do conteúdo, cenários em paralelo e retries do cliente HTTP não dessincronizam o mock.

### D7. Flows com nós nativos e um endpoint por cenário

Cada flow é uma aba com `http in` (`POST /e2e/<cenário>`) → nós `function` que montam cada chamada → `http request` (URL e header vindos de `env.get(...)`) → `switch` no `status` com `delay` de 500 ms para o polling (máximo de 40 voltas) → `http response` com um resumo JSON (`status`, `answer`, códigos HTTP observados).

A tool do cliente é simulada num `function` (`get_order_status` → `"shipped"`; `get_weather` → `"22 C, sunny"`), como faria um flow real que consulta um sistema. Cada flow usa `ASSISTANTS_BASE_URL` e `ASSISTANTS_API_KEY`, e o seu próprio id (`ORDERS_ASSISTANT_ID` ou `WEATHER_ASSISTANT_ID`; o retry usa o de orders). Nos nós do flow, isso fica num único `function` de config que copia o id para `msg.assistantId`, de modo que apontar para a OpenAI muda só variáveis (CA-01).

O `retry-flow` executa:
1. cria a thread e a run;
2. espera `requires_action`;
3. tenta `POST messages` e registra o 400;
4. faz `cancel` e espera `cancelled`;
5. reenvia a mensagem e registra o 200.

### D8. CI

`.github/workflows/ci.yml`:
- **gatilhos:** `push` (todas as branches) e `pull_request` para `main`;
- **runner:** `ubuntu-latest`;
- **passos:** `actions/checkout`, `actions/setup-java` (temurin 21), `gradle/actions/setup-gradle` (cache) e `./gradlew test`;
- os relatórios de teste vão como artifact quando o build falha.

Nenhum secret é usado: os testes já rodam com o `stub` e sem `.env`.

### D9. Smoke multi-provedor (CA-12) fora dos testes automáticos

É um roteiro no README, seção "Smoke test", e um script `e2e/smoke-providers.sh`. O script recebe a base URL e a chave, cadastra o assistant de orders uma vez e roda o ciclo do T-01 para cada `model` passado (por exemplo `openai:gpt-5.4-mini anthropic:claude-... gemini:gemini-...`), imprimindo o status final de cada um. Ele roda com chaves reais na máquina do desenvolvedor.

## Risks / Trade-offs

- [Faltam chaves da Anthropic e do Gemini no `.env` local, então o CA-12 não pode ser fechado sem elas] → A task de smoke roda o script com os provedores que tiverem chave e registra quais faltaram. O CA-12 fica aberto no checklist até rodar com os três.
- [Build da imagem baixa as dependências do Gradle (lento na primeira vez, precisa de internet)] → Camadas separadas para wrapper e scripts de build, cacheando as dependências; o E2E offline vale depois do primeiro build.
- [Flows de Node-RED em JSON são difíceis de revisar] → Um flow por cenário, nós com nomes claros e um README em `e2e/` explicando cada um; o resumo devolvido pelo `http response` deixa a falha legível no runner.
- [Campos novos no `/v1` podem conflitar com testes existentes que contam campos] → Atualizados junto, na mesma task das views.
- [A imagem `nodered/node-red` muda o entrypoint entre versões] → Versão fixada (tag exata) no compose.
- [Mock e LangChain4j divergirem no formato (por exemplo, `parallel_tool_calls` enviado)] → O mock ignora campos desconhecidos do request e responde só o mínimo oficial; um teste rápido de subida do E2E valida o par.

## Migration Plan

- `server.port=${PORT:8080}`: sem `PORT`, nada muda localmente.
- Campos novos no `/v1` são aditivos.
- Rollback: reverter os commits; a imagem e o compose são arquivos novos.

## Open Questions

- Nome exato dos modelos da Anthropic e do Gemini para o smoke do CA-12: decidido quando as chaves estiverem disponíveis. Não muda o script.
