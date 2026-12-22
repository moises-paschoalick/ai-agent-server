# model-ranking Specification

## Purpose

Dar a cada modelo uma nota de qualidade e a popularidade, lidas ao vivo da OpenRouter, para escolher o modelo de melhor custo-benefício sem gravar nem redistribuir dados de terceiros.

## Requirements

### Requirement: Notas lidas da OpenRouter
A descoberta da OpenRouter SHALL guardar, por modelo, o Intelligence Index da Artificial Analysis que a lista de modelos informa (`benchmarks.artificial_analysis.intelligence_index`) e a posição do modelo no top semanal (`sort=most-popular`), começando em 1. Sem a informação, cada valor fica desconhecido. O projeto não grava essas notas: elas vêm da lista a cada atualização do cache.

#### Scenario: Modelo com nota
- **WHEN** a OpenRouter informa `intelligence_index` 65 para um modelo e ele é o terceiro do top semanal
- **THEN** o modelo fica com inteligência 65 e popularidade 3

#### Scenario: Modelo sem nota
- **WHEN** a OpenRouter informa `intelligence_index` `null`
- **THEN** a inteligência do modelo fica desconhecida

#### Scenario: Top semanal indisponível
- **WHEN** a consulta do top semanal falha e a lista de modelos responde
- **THEN** os modelos continuam listados, com notas e sem popularidade

### Requirement: Notas para outros provedores
Um modelo de outro provedor ativo SHALL receber a nota, a popularidade e, quando o provedor não informa preço, o preço do modelo de mesmo nome na lista pública da OpenRouter, com o criador como prefixo (`openai:gpt-5.4-mini` → `openai/gpt-5.4-mini`, `anthropic:` → `anthropic/`, `gemini:` → `google/`, `xai:` → `x-ai/`). A consulta não exige chave da OpenRouter e é desligada com `AGENT_MODEL_SCORES=off`.

#### Scenario: Modelo da OpenAI direta
- **WHEN** o provedor `openai` lista `gpt-5.4-mini` e a lista da OpenRouter tem `openai/gpt-5.4-mini` com inteligência 48
- **THEN** `openai:gpt-5.4-mini` fica com inteligência 48 e com o preço que a OpenRouter informa para ele

#### Scenario: Consulta desligada
- **WHEN** `AGENT_MODEL_SCORES=off`
- **THEN** o servidor não consulta a OpenRouter para outros provedores e esses modelos ficam sem notas

### Requirement: Modelos de áudio curados
O projeto SHALL ter uma lista curada de modelos de transcrição e de voz, cada um com o id, se é recomendado e uma nota curta, mantida à mão.

#### Scenario: Recomendado de transcrição
- **WHEN** a lista curada marca `openai:gpt-4o-mini-transcribe` como recomendado
- **THEN** ele aparece entre os modelos de transcrição como recomendado
