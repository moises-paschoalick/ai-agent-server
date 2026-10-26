# Tasks

## 1. Dependências e propriedades

- [x] 1.1 Adicionar `dev.langchain4j:langchain4j-anthropic` e `dev.langchain4j:langchain4j-google-ai-gemini` (versões do BOM) ao `build.gradle`; verificar com `./gradlew dependencies --configuration runtimeClasspath | grep -E "anthropic|gemini"` mostrando a versão 1.21.0
- [x] 1.2 Criar `config/AgentLlmProperties` (`agent.llm`: default, temperature, timeout, max-retries, providers, aliases) e reescrever o `application.properties` com os cinco provedores declarados e as reservas `LLM_API_KEY`, `AGENT_LLM_MODEL` e `AGENT_LLM_BASE_URL` (design D4); verificar com teste de binding que as propriedades de exemplo são lidas

## 2. Provedores e roteamento

- [x] 2.1 Criar `llm/LlmProvider`, `LlmProviderFactory`, `CallOptions` e `ResolvedModel`, e as três fábricas em `llm/provider/` com cache de `ChatModel` por modelo (design D1, D2); verificar com teste unitário que cada fábrica cria um cliente sem chamar a rede e reaproveita o mesmo cliente para o mesmo modelo
- [x] 2.2 Implementar a tradução de `CallOptions` por tipo (temperatura, `top_p`, tokens, uma tool por vez); verificar com teste unitário (T-16) que `openai-compatible` leva chamadas paralelas desligadas, `anthropic` leva uso paralelo desabilitado e `gemini` não leva controle
- [x] 2.3 Criar o `ProviderRegistry` com a validação de inicialização (design D5); verificar com testes: tipo desconhecido, default fora do formato, default inativo e alias para provedor inexistente impedem a subida com mensagem citando o id ou o alias
- [x] 2.4 Criar o `ModelRouter` (design D3); verificar com teste unitário (T-15) todos os cenários de resolução da spec `llm-providers`: vazio, alias, `provider:modelo` com `:` no nome, nome puro, prefixo que não é provedor, provedor inativo → 400 e precedência de temperatura
- [x] 2.5 Criar o `LlmGateway` e remover `configuration/LangChainConfig`; verificar com teste que uma chamada via gateway chega ao provedor resolvido com os parâmetros traduzidos

## 3. Testes sem rede

- [x] 3.1 Trocar o `StubChatModelConfig` por uma `StubProviderFactory` (`@Component`, tipo `stub`) e atualizar as propriedades de teste (design D7); verificar que `./gradlew test` sobe todos os contextos sem `.env`
- [x] 3.2 Criar o teste de isolamento de fornecedor (design D6, CA-10); verificar que ele falha se um import de `dev.langchain4j.model.openai` for colocado fora de `llm/provider` e passa no código final

## 4. Health check

- [x] 4.1 Trocar o `ChatModel` do `PromptController` pelo `LlmGateway`, adicionar `?model=` (máximo 200 caracteres) e o campo `provider` (design D8); verificar com MockMvc os cenários de `llm-health-check`: GET padrão com `provider`, `?model=stub:outro` chega ao stub com esse modelo, provedor inativo → 400 sem chamada, `model` longo → 400, e os testes anteriores continuam passando

## 5. Documentação

- [x] 5.1 Atualizar o README: variáveis por provedor (`OPENAI_API_KEY`/`LLM_API_KEY`, `ANTHROPIC_API_KEY`, `GEMINI_API_KEY`, `OPENROUTER_API_KEY`, `XAI_API_KEY`, `AGENT_LLM_DEFAULT`), formato do `model` e aliases, com Anthropic e Gemini marcados como não verificados ao vivo; verificar que os nomes no README batem com o `application.properties`
- [x] 5.2 Marcar D-11 como confirmada no master spec e atualizar a feature 002 e o `check-list.md`; verificar que não sobra "proposta" para D-11

## 6. Verificação integrada

- [x] 6.1 Rodar `./gradlew test` offline e sem `.env` e `openspec validate multi-provider-llm --strict`; ambos devem passar
- [x] 6.2 Smoke real com o `.env` atual: `GET /ai/joke` responde com `provider` `openai`; com `OPENROUTER_API_KEY` ou `XAI_API_KEY` disponível, `GET /ai/joke?model=openrouter:<modelo>` (ou `xai:<modelo>`) responde 200 com o provedor correspondente; `?model=anthropic:x` sem chave responde 400

## Workflow follow-up

- Arquivar com `/opsx:archive`, criando `openspec/specs/llm-providers` e atualizando `llm-health-check`.
- Smoke real de Anthropic e Gemini fica para o CA-12 (feature 009).
