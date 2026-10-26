# 002 — Provedores de LLM

**Fase:** 2 · **Depende de:** 001 · **Change OpenSpec sugerida:** `multi-provider-llm`
**Fonte:** `docs/prds/agentcore-master-spec.md` §3 (D-6, D-11), §6, §10, R-6..R-9
**Status:** concluída (change `archive/2026-10-26-multi-provider-llm`) · D-11 confirmada

## Objetivo

Trocar o bean único `ChatModel` por um registro de provedores, para que cada execução use OpenAI, Anthropic, Gemini, Grok, OpenRouter ou qualquer API compatível com OpenAI, escolhida pelo campo `model`.

## Escopo

**Dentro:** `AgentProperties`, `ProviderRegistry`, `LlmProvider` e três adaptadores, `ModelRouter`, aliases, tradução de parâmetros, fail-fast, teste de isolamento de fornecedor.

**Fora:** uso pelo motor (feature 004), validação de `model` em assistants (feature 007), extended thinking (R-7).

## Requisitos

| ID | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-L01 | Registro de provedores | `agent.llm.providers.<id>` com `type`, `api-key`, `base-url`, `timeout`, `max-retries`, `max-tokens`; cada provedor com chave vira um `LlmProvider`; provedor sem chave fica declarado mas desativado |
| RF-L02 | Adaptadores | `openai-compatible` (`OpenAiChatModel` + `baseUrl`), `anthropic` (`AnthropicChatModel`), `gemini` (`GoogleAiGeminiChatModel`); provedor compatível com OpenAI exige só configuração |
| RF-L03 | Roteamento de modelo | Regras de resolução abaixo; provedor declarado sem chave → `ValidationException` `Provider '<id>' is not configured.` |
| RF-L04 | Tradução de parâmetros | `LlmProvider.parameters(CallOptions)` devolve `ChatRequestParameters` do adaptador (tabela abaixo) |
| RF-L05 | Fail-fast | Startup falha se o provedor de `agent.llm.default` não tiver chave |
| RF-V02 | Aliases | `agent.llm.aliases.<nome>` → `provider:modelo` + temperatura opcional |

## Detalhes

**Resolução do `model` (D-11, confirmada):**

1. vazio → `agent.llm.default`
2. alias → alvo do alias
3. prefixo antes do **primeiro** `:` igual a um id de provedor declarado → esse provedor; o resto é o modelo
4. caso contrário → provedor padrão com a string inteira

Exemplos: `fast` (alias), `anthropic:claude-sonnet-4-5`, `openrouter:meta-llama/llama-3.3-70b-instruct:free`, `gpt-5.4-mini`.

**Precedência:** temperatura/`top_p` run → assistant → alias → `agent.llm.temperature`; modelo run → assistant → `agent.llm.default`.

**Tradução por adaptador:**

| Recurso | `openai-compatible` | `anthropic` | `gemini` |
| --- | --- | --- | --- |
| Uma tool por vez | `parallelToolCalls=false` | `disableParallelToolUse=true` | sem flag (fallback no motor) |
| `tool_choice` | `ToolChoice` | `ToolChoice` / `toolChoiceName` | configuração de tool do adaptador |
| `strict` | `strictTools` global `false` | ignorado | ignorado |
| `max-tokens` | opcional | definido no provedor | opcional |

**Isolamento (D-6):** só `llm/provider/` importa `dev.langchain4j.model.openai`, `.anthropic` ou `.googleai`.

**Dependências novas:** `dev.langchain4j:langchain4j-anthropic`, `dev.langchain4j:langchain4j-google-ai-gemini` (versão pelo BOM 1.21.0).

**Configuração:** substitui `agent.llm.api-key=${LLM_API_KEY}` por `agent.llm.providers.<id>.api-key`; padrões globais `agent.llm.timeout` (60 s) e `agent.llm.max-retries` (2). Ver exemplo completo no master §6.

## Arquivos afetados

- `build.gradle`, `application.properties`, `.env` de exemplo no README
- substitui `configuration/LangChainConfig.java`
- novos: `config/AgentProperties.java`, `llm/*`, `llm/provider/*`
- `PromptController` (se mantido) passa a usar o provedor padrão

## Testes

- T-15 roteamento: alias, `provider:modelo`, `...:free`, nome puro, provedor sem chave → 400.
- T-16 tradução de parâmetros por adaptador (unitário, sem rede).
- Teste de isolamento de fornecedor (CA-10).
- Teste de contexto: startup falha sem chave do provedor padrão.

## Spikes recomendados

- R-9: confirmar que `RateLimitException` e `TimeoutException` saem iguais nos três adaptadores.
- R-8: enviar o schema de `list_orders` ao Gemini.
