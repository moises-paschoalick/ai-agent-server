# Proposal

## Why

Hoje existe um único `ChatModel`, fixo na API da OpenAI e configurado por `agent.llm.*`. O AgentCore precisa atender OpenAI, Anthropic, Gemini, Grok, OpenRouter e outras APIs compatíveis, escolhendo o modelo por execução. O motor (feature 004) e o /v1 (features 007 e 008) dependem dessa escolha, então ela vem antes. Ver `docs/features/002-provedores-llm.md` e as decisões D-6 e D-11 do master spec. A D-11 foi confirmada nesta change.

## What Changes

- Registro de provedores por configuração (`agent.llm.providers.<id>`), com três tipos de adaptador: `openai-compatible` (OpenAI, OpenRouter, Grok e afins, mudando só a base URL), `anthropic` e `gemini`. Provedor sem chave fica declarado, mas desativado.
- Roteamento do campo `model`: alias configurado; `provider:modelo` quando o prefixo antes do primeiro `:` é um provedor declarado; nome puro vai para o provedor padrão.
- Aliases (`agent.llm.aliases.<nome>`) com modelo e temperatura opcional.
- Parâmetros traduzidos por adaptador (temperatura, `top_p`, limite de tokens e o pedido de uma tool por vez).
- A aplicação não sobe se o provedor padrão estiver sem chave, ou se um alias apontar para um provedor não declarado.
- `/ai/joke` aceita `?model=` para checar um provedor específico, e a resposta ganha o campo `provider`.
- **BREAKING**: `agent.llm.api-key`, `agent.llm.base-url` e `agent.llm.model` são substituídos por `agent.llm.default` e `agent.llm.providers.*`. A variável `LLM_API_KEY` continua aceita como chave do provedor `openai`, para não quebrar o `.env` atual.
- Classes de fornecedor do LangChain4j só podem ser usadas no pacote de adaptadores, verificado por teste.

Fora desta change: uso pelo motor (004), validação do `model` de assistants (007), extended thinking e smoke real de Anthropic e Gemini (sem chave agora; fica para o CA-12 da feature 009).

## Capabilities

### New Capabilities

- `llm-providers`: declaração e ativação de provedores, resolução do campo `model` (alias, `provider:modelo`, nome puro), regras de inicialização e o pedido de uma tool por vez traduzido para cada tipo de provedor.

### Modified Capabilities

- `llm-health-check`: o health check passa a aceitar a escolha do modelo, e a resposta passa a informar o provedor.

## Impact

- Código: substitui `configuration/LangChainConfig.java`; novos pacotes `llm` e `llm.provider`; `PromptController` passa a usar o roteamento; `application.properties`; propriedades de teste.
- Dependências: `dev.langchain4j:langchain4j-anthropic` e `dev.langchain4j:langchain4j-google-ai-gemini`, com versão do BOM 1.21.0.
- Configuração: novas variáveis por provedor (`OPENAI_API_KEY`, `ANTHROPIC_API_KEY`, `GEMINI_API_KEY`, `OPENROUTER_API_KEY`, `XAI_API_KEY`, `AGENT_LLM_DEFAULT`).
- Documentação: README (variáveis por provedor), master spec (D-11 confirmada) e `check-list.md`.
