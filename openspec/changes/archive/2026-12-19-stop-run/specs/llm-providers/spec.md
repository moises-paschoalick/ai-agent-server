# Spec Delta

## ADDED Requirements

### Requirement: Limite de tokens por resposta
Toda chamada ao modelo feita por uma conversa, seja pelo `/chat`, pelo `/v1` ou por um canal, SHALL levar o limite de tokens de saída de `AGENT_LLM_MAX_TOKENS`, com padrão 4096, em todos os tipos de provedor. O valor `0` desliga esse limite, e então vale o do provedor. Um valor negativo impede a inicialização, com uma mensagem que cita a variável.

#### Scenario: Padrão
- **WHEN** a variável não foi definida e uma conversa chama um modelo de cada tipo de provedor
- **THEN** as três requisições levam o limite de 4096 tokens

#### Scenario: Modelo da OpenAI que raciocina
- **WHEN** a conversa usa um modelo da OpenAI que recusa `max_tokens`
- **THEN** o limite vai em `max_completion_tokens` e a chamada é aceita

#### Scenario: Limite desligado
- **WHEN** `AGENT_LLM_MAX_TOKENS` é `0`
- **THEN** a requisição usa o limite próprio do provedor, quando houver

#### Scenario: Geração de assistants e tools
- **WHEN** o servidor gera um assistant ou uma tool com o modelo
- **THEN** o limite das conversas não se aplica a essa chamada

### Requirement: Novas tentativas no streaming
Uma chamada em streaming que falhar com erro passageiro antes do primeiro pedaço SHALL ser repetida até o número de vezes de `AGENT_LLM_MAX_RETRIES`, como na chamada sem streaming. Depois do primeiro pedaço, a falha não é repetida. Um cancelamento encerra as tentativas.

#### Scenario: Falha passageira
- **WHEN** o provedor responde 503 e depois aceita a chamada
- **THEN** a resposta chega normalmente

#### Scenario: Falha no meio do texto
- **WHEN** a conexão cai depois do primeiro pedaço
- **THEN** a chamada falha, sem repetir o texto já enviado
