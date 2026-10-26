# Tasks

## 1. Base

- [x] 1.1 Adicionar `spring-boot-starter-security` ao `build.gradle`; verificar com `./gradlew dependencies --configuration runtimeClasspath | grep spring-security-web` que resolve pela versão gerida pelo Boot
- [x] 1.2 Criar `security/ApiKeys` (parsing de `agent.api-keys`, WARN se vazio, `matches` em tempo constante contra todas as chaves, `mask`) e adicionar `agent.api-keys=${AGENT_API_KEYS:}` ao `application.properties` (design D3); verificar com teste unitário: várias chaves, espaços e vazios ignorados, chave desconhecida, lista vazia e máscara longa/curta (`sk-lo***xyz`, `***`)

## 2. Filtro e configuração

- [x] 2.1 Criar `ApiKeyAuthFilter`, o entry point de 401 e o `SecurityConfig` (stateless, sem CSRF/basic/form, sem usuário gerado, rotas abertas) (design D1, D2); verificar que `./gradlew compileJava` passa e que o log de startup não mostra "Using generated security password"
- [x] 2.2 Criar o `HealthController` (`GET /health` → `{"status":"UP"}`) (design D4)
- [x] 2.3 Configurar os testes: `agent.api-keys=test-api-key` nas propriedades de teste e o `MockMvcBuilderCustomizer` com o header padrão (design D5); verificar que todos os testes existentes passam sem alteração

## 3. Testes de segurança

- [x] 3.1 Criar o `SecurityTest` com `MockMvc` sem header padrão; verificar todos os cenários da spec `api-auth`: chave válida, sem header, chave errada (sem chamar o modelo e sem gravar mensagem), esquema `Basic`, várias chaves, `/health` aberto, `OPTIONS` sem 401, formato síncrono sem `type`, formato /v1 com `type`/`param`, máscara longa e curta, POST sem CSRF e sem `Set-Cookie`
- [x] 3.2 Criar o teste de servidor sem chaves (contexto com `agent.api-keys=` vazio); verificar 401 com qualquer chave e `/health` 200

## 4. Documentação

- [x] 4.1 Atualizar o README (seção de autenticação, `AGENT_API_KEYS`, `/health`, header em todos os exemplos `curl`) e o `.env.example` (com instrução para gerar a chave); verificar os exemplos contra o servidor
- [x] 4.2 Atualizar o master spec (D-12 confirmada com o novo escopo, Q-3 e Q-8 respondidas, RNF-07 e RF-S03 ajustados), a feature 006, o `check-list.md` e o Purpose da `sync-api` (design D6); verificar que os links do checklist resolvem e que `openspec validate --specs --strict` passa

## 5. Verificação integrada

- [x] 5.1 Rodar `./gradlew test` offline e sem `.env` e `openspec validate api-key-security --strict`; ambos devem passar
- [x] 5.2 Smoke numa porta separada com `AGENT_API_KEYS` definido: `/health` sem chave 200, `/tools` sem chave 401, com chave 200, chave errada mostra máscara, `/ai/joke` com chave 200; e com `AGENT_API_KEYS` vazio: WARN no log e 401 com chave

## Workflow follow-up

- Arquivar com `/opsx:archive`, criando `openspec/specs/api-auth`.
- Definir `AGENT_API_KEYS` na Railway antes do próximo deploy.
- Atualizar o front-web e o Postman para enviar `Authorization: Bearer`.
