# Design

## Context

- Não há Spring Security no projeto (`build.gradle` só tem `spring-boot-starter-webmvc`), e o artefato ainda não está no cache do Gradle, então o primeiro build vai precisar de rede.
- Os erros síncronos saem do `SyncErrorAdvice` como `{"error":{"message","code"}}`. O formato /v1 (`type`, `param`) ainda não existe; o `V1ErrorAdvice` chega na 007.
- Todas as rotas atuais são síncronas: `/threads`, `/chat`, `/tools/**`, `/system-prompt`, `/model`, `/ai/joke`. Não há CORS configurado.
- Os testes MockMvc (`@SpringBootTest` + `@AutoConfigureMockMvc`) não enviam `Authorization`. São dezenas de chamadas em 9 classes.
- O Boot 4.1 oferece `org.springframework.boot.webmvc.test.autoconfigure.MockMvcBuilderCustomizer`, aplicado a todo `MockMvc` auto-configurado.

## Goals / Non-Goals

**Goals:**
- Recusar toda requisição sem chave válida antes de chegar a qualquer controller.
- Testes existentes continuam iguais (o header entra por padrão), e os testes de segurança cobrem o caminho sem chave.
- Nenhum segredo (chaves de API ou de LLM) em resposta ou log.

**Non-Goals:**
- Usuários, papéis, escopos por chave, rate limit.
- CORS para outras origens. O preflight só deixa de receber 401; os headers CORS ficam para quando houver um front em outra origem.

## Decisions

### D1. Filtro próprio dentro do Spring Security

O `ApiKeyAuthFilter` (`OncePerRequestFilter`) é registrado no `SecurityFilterChain` antes do `AnonymousAuthenticationFilter`. Ele lê `Authorization`; se for `Bearer <chave>` válida, coloca no `SecurityContext` um `PreAuthenticatedAuthenticationToken("api-key", ...)` autenticado. A chain declara:

- `/health` (GET), `OPTIONS /**` e `/error` → `permitAll`;
- `anyRequest().authenticated()`.

`SessionCreationPolicy.STATELESS`, CSRF, `httpBasic`, `formLogin` e `logout` ficam desligados. Um `UserDetailsService` vazio (`InMemoryUserDetailsManager()` sem usuários) evita a senha gerada no log.

*Alternativa:* `oauth2ResourceServer` ou `httpBasic`. Rejeitadas: a chave é opaca e o contrato /v1 usa `Bearer` sem JWT.

### D2. `AuthenticationEntryPoint` escreve o 401

O entry point responde 401 com `Content-Type: application/json`. O corpo vem do motivo guardado pelo filtro num atributo da requisição:

- header ausente ou inválido: `Missing API key. Send Authorization: Bearer <key>.`;
- chave desconhecida: `Incorrect API key provided: <mascarada>`;
- servidor sem chaves: `No API keys are configured on the server.`

O formato depende do caminho. Começando com `/v1/`, inclui `type: invalid_request_error` e `param: null`; senão, só `message` e `code`. O JSON é montado com o `ObjectMapper` do Jackson 3, nunca por concatenação.

### D3. `ApiKeys`: parsing e comparação em tempo constante

Lê `agent.api-keys` (string separada por vírgula, com trim, ignorando vazios) no startup e loga WARN se a lista estiver vazia. `matches(candidate)` compara com `MessageDigest.isEqual` sobre bytes UTF-8 contra **todas** as chaves e acumula o resultado com `|=`, sem `break`. `mask(key)` aplica a regra 5 + `***` + 3, ou só `***` para 8 caracteres ou menos.

### D4. `/health` sem o Actuator

Um `HealthController` simples devolve `{"status":"UP"}`. O Actuator traria endpoints extras e configuração própria de segurança; não vale para um único endpoint.

### D5. Testes com header padrão

`src/test/resources/config/application.properties` ganha `agent.api-keys=test-api-key`. Um `@Component` de teste implementa `MockMvcBuilderCustomizer` e chama `builder.defaultRequest(get("/").header(AUTHORIZATION, "Bearer test-api-key"))`. Assim os 9 testes existentes passam sem mudança.

O `SecurityTest` monta o próprio `MockMvc` com `MockMvcBuilders.webAppContextSetup(ctx).addFilters(springSecurityFilterChain)`, sem o header padrão, para exercitar os 401. O caso "servidor sem chaves" sobe outro contexto com `agent.api-keys=` vazio.

### D6. Purpose da `sync-api`

O texto "sem autenticação" é trocado diretamente em `openspec/specs/sync-api/spec.md` por "protegido por API key (ver `api-auth`)", como o OpenSpec orienta para Purpose. Nenhum requisito da `sync-api` muda.

## Risks / Trade-offs

- [Sem `AGENT_API_KEYS`, o uso local fica bloqueado (só `/health` responde)] → É a consequência direta de Q-3 com Q-8. O `.env.example` e o README mostram como gerar e configurar uma chave local; o WARN no startup aponta o motivo.
- [Front-web em outra origem pode precisar de CORS] → Fora do escopo; o preflight já não recebe 401.
- [Uma rota inexistente sem chave responde 401 em vez de 404] → Comportamento seguro: não revela quais rotas existem.
- [Download do Spring Security exige rede no primeiro build] → Única etapa com rede; os testes continuam offline depois.
- [Comparação em tempo constante contra várias chaves cresce com o número de chaves] → Desprezível para poucas chaves.

## Migration Plan

1. Gerar uma chave (por exemplo `openssl rand -hex 24`) e definir `AGENT_API_KEYS` no `.env` local e na Railway.
2. Front-web e Postman passam a enviar `Authorization: Bearer <chave>`.
3. Rollback: reverter os commits; nenhum dado muda.
