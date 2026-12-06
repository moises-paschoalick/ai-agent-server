# Spec Delta

## ADDED Requirements

### Requirement: Descoberta de modelos do provedor
Para cada provedor ativo, o sistema SHALL consultar a lista de modelos que o próprio provedor publica e usar o resultado na listagem de modelos do `/v1`. A descoberta é ligada por padrão e pode ser desligada para todos os provedores ou para um provedor específico. Com a descoberta desligada, entram só os modelos declarados.

#### Scenario: Provedor compatível com OpenAI
- **WHEN** o provedor `openrouter` está ativo, com base URL `https://openrouter.ai/api/v1`, e a descoberta está ligada
- **THEN** os modelos publicados pelo OpenRouter entram na listagem como `openrouter:<modelo>`

#### Scenario: Descoberta desligada num provedor
- **WHEN** a descoberta está desligada só para o provedor `openai`, que declara `gpt-5.4-mini`
- **THEN** a listagem tem `openai:gpt-5.4-mini` e nenhum outro modelo `openai:`, e a lista de modelos da OpenAI não é consultada

### Requirement: Somente modelos de chat descobertos
A descoberta SHALL descartar os modelos que o provedor classifica como não sendo de chat (embedding, geração de imagem, áudio, moderação e pontuação).

#### Scenario: Modelo de embedding
- **WHEN** o provedor publica um modelo de chat e um modelo de embedding
- **THEN** só o modelo de chat entra na listagem

### Requirement: Cache da descoberta
O sistema SHALL guardar a lista descoberta de cada provedor por um tempo configurável e não consultar o provedor de novo antes disso. A primeira listagem depois de expirar consulta o provedor outra vez.

#### Scenario: Duas listagens seguidas
- **WHEN** o cliente pede a listagem duas vezes dentro do tempo do cache
- **THEN** cada provedor ativo é consultado no máximo uma vez

#### Scenario: Cache expirado
- **WHEN** o tempo do cache passou desde a última consulta
- **THEN** a listagem seguinte consulta o provedor de novo

### Requirement: Fallback e falha isolada na descoberta
Quando a consulta a um provedor falhar ou passar do tempo limite, o sistema SHALL listar, desse provedor, só os modelos declarados, sem afetar os outros provedores e sem responder erro na listagem. A falha também fica em cache, por um tempo menor, e a chave de API não aparece em log nem na resposta.

#### Scenario: Provedor fora do ar
- **WHEN** a consulta ao `openrouter` responde 500, o `openrouter` declara `google/gemini-3-flash-preview`, e a consulta ao `openai` funciona
- **THEN** a listagem responde 200 com `openrouter:google/gemini-3-flash-preview`, sem outros modelos `openrouter:`, e com os modelos descobertos da `openai`

#### Scenario: Provedor lento
- **WHEN** a consulta a um provedor demora mais que o tempo limite da descoberta
- **THEN** a listagem responde sem esperar por ele, com os modelos declarados desse provedor
