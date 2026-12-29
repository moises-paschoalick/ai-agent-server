# llm-providers Specification

## Purpose

Permite que o servidor use vários provedores de modelo de linguagem ao mesmo tempo, declarados por configuração, e escolha o provedor e o modelo de cada chamada a partir de um único campo `model`.

## Requirements

### Requirement: Declaração de provedores
O sistema SHALL ler os provedores de `agent.llm.providers.<id>`, cada um com tipo `openai-compatible`, `anthropic` ou `gemini`, chave de API e, opcionalmente, base URL, timeout, número de retentativas e limite de tokens. Provedor com chave preenchida fica ativo; sem chave, fica declarado e inativo.

#### Scenario: Provedor compatível com OpenAI por configuração
- **WHEN** a configuração declara o provedor `openrouter` com tipo `openai-compatible`, base URL `https://openrouter.ai/api/v1` e chave preenchida
- **THEN** chamadas com `model` `openrouter:<modelo>` são enviadas para essa base URL, sem nenhuma mudança de código

#### Scenario: Provedor sem chave
- **WHEN** o provedor `anthropic` está declarado com chave vazia
- **THEN** o provedor existe, mas fica inativo

### Requirement: Tipo de provedor inválido
O sistema SHALL recusar a inicialização quando um provedor declarar um tipo diferente de `openai-compatible`, `anthropic` e `gemini`, informando o id do provedor.

#### Scenario: Tipo desconhecido
- **WHEN** a configuração declara `agent.llm.providers.x.type=foo`
- **THEN** a aplicação não sobe e o erro cita o provedor `x`

### Requirement: Resolução do campo model
O sistema SHALL resolver o campo `model` nesta ordem: vazio usa `agent.llm.default`; nome igual a um alias usa o alvo do alias; prefixo antes do primeiro `:` igual a um provedor declarado usa esse provedor e o restante como nome do modelo; qualquer outro valor usa o provedor padrão com a string inteira como nome do modelo.

#### Scenario: Valor vazio
- **WHEN** o `model` está vazio e `agent.llm.default` é `openai:gpt-5.4-mini`
- **THEN** a chamada vai para o provedor `openai` com o modelo `gpt-5.4-mini`

#### Scenario: Alias
- **WHEN** o alias `fast` aponta para `openrouter:meta-llama/llama-3.3-70b-instruct:free` e o `model` é `fast`
- **THEN** a chamada vai para o provedor `openrouter` com o modelo `meta-llama/llama-3.3-70b-instruct:free`

#### Scenario: Prefixo de provedor com dois-pontos no nome do modelo
- **WHEN** o `model` é `openrouter:meta-llama/llama-3.3-70b-instruct:free`
- **THEN** a chamada vai para o provedor `openrouter` com o modelo `meta-llama/llama-3.3-70b-instruct:free`

#### Scenario: Nome puro
- **WHEN** o `model` é `gpt-5.4-nano` e o provedor padrão é `openai`
- **THEN** a chamada vai para o provedor `openai` com o modelo `gpt-5.4-nano`

#### Scenario: Prefixo que não é provedor
- **WHEN** o `model` é `meta-llama/llama-3:free` e não existe provedor `meta-llama/llama-3`
- **THEN** a chamada vai para o provedor padrão com o modelo `meta-llama/llama-3:free`

### Requirement: Provedor inativo recusado
O sistema SHALL recusar com 400, `code` `invalid_request` e a mensagem `Provider '<id>' is not configured.` um `model` que resolve para um provedor declarado e inativo, sem chamar nenhum provedor.

#### Scenario: Provedor sem chave
- **WHEN** o `model` é `anthropic:claude-sonnet-4-5` e o provedor `anthropic` está sem chave
- **THEN** a resposta é 400 com a mensagem `Provider 'anthropic' is not configured.`

### Requirement: Validação na inicialização
O sistema SHALL recusar a inicialização quando `agent.llm.default` não estiver no formato `provider:modelo`, quando o provedor padrão estiver inativo, ou quando um alias apontar para um provedor não declarado.

#### Scenario: Provedor padrão sem chave
- **WHEN** `agent.llm.default` é `openai:gpt-5.4-mini` e o provedor `openai` está sem chave
- **THEN** a aplicação não sobe e o erro cita o provedor `openai`

#### Scenario: Alias para provedor inexistente
- **WHEN** o alias `fast` aponta para `naoexiste:modelo`
- **THEN** a aplicação não sobe e o erro cita o alias `fast`

### Requirement: Temperatura por chamada
O sistema SHALL aplicar a temperatura na ordem: valor da chamada, temperatura do alias, `agent.llm.temperature`.

#### Scenario: Temperatura do alias
- **WHEN** o alias `creative` define temperatura 0.9, `agent.llm.temperature` é 0.3 e a chamada usa `creative` sem temperatura própria
- **THEN** o provedor recebe temperatura 0.9

### Requirement: Uma tool por vez em cada tipo de provedor
O sistema SHALL pedir ao provedor uma tool por vez quando a chamada tem tools e a execução desliga as chamadas paralelas: parâmetro de chamadas paralelas desligado nos provedores `openai-compatible`, uso paralelo de tools desabilitado nos provedores `anthropic`; provedores `gemini` não têm esse controle e recebem a chamada sem ele. Com as chamadas paralelas ligadas, ou sem tools, a requisição vai sem esse parâmetro e vale o padrão do provedor.

#### Scenario: Provedor compatível com OpenAI
- **WHEN** uma chamada com uma tool por vez é enviada a um provedor `openai-compatible`
- **THEN** a requisição ao provedor leva chamadas paralelas de tools desligadas

#### Scenario: Provedor Anthropic
- **WHEN** uma chamada com uma tool por vez é enviada a um provedor `anthropic`
- **THEN** a requisição ao provedor leva o uso paralelo de tools desabilitado

#### Scenario: Chamadas paralelas ligadas
- **WHEN** uma chamada com tools e chamadas paralelas ligadas é enviada a um provedor `openai-compatible` ou `anthropic`
- **THEN** a requisição não leva o parâmetro de chamadas paralelas nem o de uso paralelo desabilitado

### Requirement: Resposta do modelo em streaming
Os tipos de provedor `openai-compatible`, `anthropic` e `gemini` SHALL responder em streaming quando o servidor pede, com:
- os mesmos parâmetros da chamada sem streaming (temperatura, `top_p`, tokens máximos, uma tool por vez);
- a mesma resolução de `model`;
- a mesma tradução de erros (timeout, rate limit, erro do provedor).

O texto chega em pedaços, e as tool calls, completas, no fim.

#### Scenario: Mesmo resultado
- **WHEN** a mesma conversa é enviada com e sem streaming a um provedor de cada tipo
- **THEN** as duas respostas usam o mesmo modelo e os mesmos parâmetros, e a versão em streaming entrega o texto em um ou mais pedaços

#### Scenario: Rate limit no streaming
- **WHEN** o provedor responde 429 numa chamada em streaming
- **THEN** o erro é traduzido como na chamada sem streaming (`rate_limit_exceeded`)

### Requirement: Descoberta de modelos do provedor
Para cada provedor ativo, o sistema SHALL consultar a lista de modelos que o próprio provedor publica e usar o resultado na listagem de modelos do `/v1`. A descoberta é ligada por padrão e pode ser desligada para todos os provedores ou para um provedor específico. Com a descoberta desligada, entram só os modelos declarados.

#### Scenario: Provedor compatível com OpenAI
- **WHEN** o provedor `openrouter` está ativo, com base URL `https://openrouter.ai/api/v1`, e a descoberta está ligada
- **THEN** os modelos publicados pelo OpenRouter entram na listagem como `openrouter:<modelo>`

#### Scenario: Descoberta desligada num provedor
- **WHEN** a descoberta está desligada só para o provedor `openai`, que declara `gpt-5.4-mini`
- **THEN** a listagem tem `openai:gpt-5.4-mini` e nenhum outro modelo `openai:`, e a lista de modelos da OpenAI não é consultada

### Requirement: Somente modelos de chat descobertos
A descoberta SHALL descartar os modelos que o provedor classifica como não sendo de chat (embedding, geração de imagem, áudio, moderação e pontuação) e os que não devolvem texto. Um modelo que devolve texto e imagem continua, com as modalidades de saída. Modelos declarados na configuração não são descartados.

#### Scenario: Modelo de embedding
- **WHEN** o provedor publica um modelo de chat e um modelo de embedding
- **THEN** só o modelo de chat entra na listagem

#### Scenario: Modelo que só gera imagem
- **WHEN** o `openrouter` publica um modelo com saída só `image`
- **THEN** o modelo não entra na listagem

#### Scenario: Modelo que gera imagem e texto
- **WHEN** o `openrouter` publica um modelo com saída `text` e `image`
- **THEN** o modelo entra na listagem, com as modalidades de saída `text` e `image`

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

### Requirement: Modalidades de saída pelo nome
Quando o provedor não informa as modalidades de saída, a descoberta SHALL reconhecê-las pelas famílias conhecidas: geração só de imagem (como `gpt-image`, `dall-e`, `imagen`) fica de fora, e os modelos de chat que também geram imagem (como `gemini-*-image`) ficam com saída `text` e `image`. Os demais ficam sem modalidades de saída.

#### Scenario: Modelos de imagem do Gemini
- **WHEN** o `gemini` publica `gemini-2.5-flash`, `gemini-2.5-flash-image` e `imagen-4`, e o catálogo não marca nenhum como geração de imagem
- **THEN** a listagem tem `gemini:gemini-2.5-flash` sem modalidades de saída e `gemini:gemini-2.5-flash-image` com saída `text` e `image`, e não tem `gemini:imagen-4`

### Requirement: Modelos que leem imagem e arquivo continuam
Um modelo que recebe imagem ou arquivo e responde em texto SHALL continuar na listagem, com as modalidades de entrada que o provedor informar, para ler imagens e PDFs.

#### Scenario: Modelo que lê imagem e PDF
- **WHEN** o `openrouter` publica um modelo com entrada `text`, `image` e `file` e saída só `text`
- **THEN** o modelo entra na listagem, com as modalidades de entrada `text`, `image` e `file`

### Requirement: Suporte a tools descoberto
Quando o provedor informa os parâmetros aceitos por um modelo, a descoberta SHALL guardar se ele aceita tools. Sem essa informação, o suporte fica desconhecido.

#### Scenario: Modelo sem tools no OpenRouter
- **WHEN** o `openrouter` publica um modelo cujo `supported_parameters` não tem `tools`
- **THEN** o modelo entra na listagem marcado como sem suporte a tools

#### Scenario: Provedor que não informa
- **WHEN** o provedor não informa os parâmetros aceitos
- **THEN** o suporte a tools do modelo fica desconhecido

### Requirement: Tools nos modelos da OpenAI que raciocinam
Nos modelos da OpenAI que só aceitam tools em Chat Completions sem raciocínio, uma chamada com tools SHALL ir com o raciocínio desligado; sem tools, a chamada não muda. Os modelos que só aceitam tools na Responses API SHALL aparecer na descoberta como sem suporte a tools. A regra vale só para a própria OpenAI e o Azure, e não para os servidores compatíveis.

#### Scenario: Modelo que aceita tools sem raciocínio
- **WHEN** um assistant com tools conversa com `openai:gpt-6-luna`
- **THEN** a requisição leva `reasoning_effort` `none` e a chamada é aceita

#### Scenario: Mesmo modelo sem tools
- **WHEN** uma conversa sem tools usa `openai:gpt-6-luna`
- **THEN** a requisição não leva `reasoning_effort`

#### Scenario: Modelo que exige a Responses API
- **WHEN** um assistant com tools próprias usa `openai:gpt-6.2-sol`
- **THEN** a run termina com `tools_not_supported`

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
