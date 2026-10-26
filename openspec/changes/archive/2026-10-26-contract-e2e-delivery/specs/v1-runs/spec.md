# Spec Delta

## ADDED Requirements

### Requirement: Campos sem efeito na run
Além dos campos do objeto da run, a run SHALL trazer `max_prompt_tokens` e `max_completion_tokens` (`null`), `truncation_strategy` (`{"type":"auto","last_messages":null}`) e `response_format` (`"auto"`), como no objeto `thread.run` da OpenAI. Nesta versão esses campos não têm efeito e os valores enviados pelo cliente são ignorados.

#### Scenario: Campos sem efeito
- **WHEN** o cliente cria uma run
- **THEN** a resposta tem `max_prompt_tokens` e `max_completion_tokens` `null`, `truncation_strategy` `{"type":"auto","last_messages":null}` e `response_format` `"auto"`
