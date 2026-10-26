# Spec Delta

## MODIFIED Requirements

### Requirement: Criação de assistant
O sistema SHALL criar um assistant em `POST /v1/assistants` e responder 200 com o objeto `{"id","object":"assistant","created_at","name","description","model","instructions","tools","tool_resources","metadata","temperature","top_p","response_format"}`, em que `id` é `asst_` seguido de 24 caracteres alfanuméricos gerado pelo servidor e `created_at` é epoch em segundos. Campos opcionais ausentes saem como `null` (ou `[]`/`{}` para `tools`/`metadata`).

#### Scenario: Assistant mínimo
- **WHEN** o cliente envia `POST /v1/assistants` com `{"model":"stub:stub-model"}`
- **THEN** a resposta é 200 com `id` casando `^asst_[A-Za-z0-9]{24}$`, `object` `assistant`, `tools` `[]`, `tool_resources` `{}`, `metadata` `{}` e `name` `null`

#### Scenario: Export da OpenAI
- **WHEN** o cliente envia um assistant exportado com `id` `asst_original`, `object`, `created_at`, `tool_resources` preenchido e campos desconhecidos
- **THEN** a resposta é 200 com um `id` novo, diferente de `asst_original`, e `created_at` do servidor
- **AND** os campos conhecidos (nome, instruções, tools, metadata, temperatura) vêm como enviados

## ADDED Requirements

### Requirement: Recursos de tools do assistant
O campo `tool_resources` do assistant SHALL ser sempre `{}`, porque `code_interpreter` e `file_search` não são suportados; valores enviados pelo cliente são ignorados.

#### Scenario: tool_resources enviado
- **WHEN** o cliente cria um assistant com `tool_resources` `{"code_interpreter":{"file_ids":[]}}`
- **THEN** a resposta traz `tool_resources` `{}`
