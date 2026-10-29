# Spec Delta

## ADDED Requirements

### Requirement: Mensagem com assistant
`POST /chat` SHALL aceitar `assistant_id` opcional: aquela mensagem usa modelo, instructions, tools, `temperature` e `top_p` do assistant (mais as system tools), lidos a cada chamada, como uma run do `/v1`, sem o prompt, o modelo e o catálogo globais. A thread não pertence a nenhum assistant, e o modelo recebe o histórico inteiro. Sem `assistant_id`, vale a configuração global. As respostas gravadas levam o `assistant_id` de quem respondeu.

#### Scenario: Prompt do assistant
- **WHEN** o cliente envia `POST /chat` com o `assistant_id` de um assistant com instructions "Você testa o sistema", e o prompt global é outro
- **THEN** o modelo recebe "Você testa o sistema" como mensagem de sistema, com o modelo do assistant

#### Scenario: Tools do assistant
- **WHEN** a mensagem usa um assistant com a tool `get_weather` e o modelo pede essa tool
- **THEN** a resposta é `tool_call` de `get_weather`, e tools do catálogo global que o assistant não tem não são oferecidas ao modelo

#### Scenario: Dois assistants na mesma thread
- **WHEN** a primeira mensagem de uma thread usa o assistant A e a segunda usa o B
- **THEN** a segunda chamada recebe as instructions de B e o histórico inteiro, e `GET /v1/threads/{id}/messages` mostra cada resposta com o `assistant_id` de quem respondeu

#### Scenario: Assistant editado
- **WHEN** as instructions do assistant mudam entre duas mensagens que o usam
- **THEN** a segunda chamada usa as instructions novas

#### Scenario: Assistant desconhecido
- **WHEN** o cliente envia `POST /chat` com `assistant_id` `asst_naoexiste`
- **THEN** a resposta é 404 com mensagem que cita o id, o modelo não é chamado e o histórico não muda

### Requirement: Resultado de tool pelo assistant do turno
`POST /tools/result` SHALL continuar com o assistant do turno que pediu a tool (ou com a configuração global, se o turno não tinha assistant), como uma run mantém o seu assistant até receber os resultados. Se esse assistant foi apagado nesse meio tempo, a resposta é 404 com mensagem que cita o id, sem chamar o modelo.

#### Scenario: Ciclo de tool do assistant
- **WHEN** uma mensagem com assistant termina em `tool_call` e o cliente envia o resultado
- **THEN** a chamada seguinte ao modelo usa as instructions e as tools desse assistant

#### Scenario: Assistant apagado no meio do ciclo
- **WHEN** o assistant do turno é apagado antes do `POST /tools/result`
- **THEN** a resposta é 404 e o modelo não é chamado

### Requirement: Resumo das threads
O sistema SHALL expor `GET /threads/summaries` → 200 com `[{conversation_id, created_at, assistant_id, title, message_count, last_activity_at}]`, da atividade mais recente para a mais antiga. Datas em segundos; `last_activity_at` é a última mensagem ou `created_at`. `assistant_id` é o do assistant que respondeu por último (por `/chat` ou por uma run do `/v1`), senão null. `title` é a primeira mensagem do usuário (até 80 caracteres) ou null; `message_count` conta as mensagens visíveis.

#### Scenario: Thread do front
- **WHEN** o cliente cria uma thread e envia "qual o tempo em Campinas?" com um `assistant_id`
- **THEN** o resumo dessa thread tem esse `assistant_id`, `title` "qual o tempo em Campinas?" e `message_count` 2

#### Scenario: Thread do Node-RED
- **WHEN** uma thread criada por `POST /v1/threads` teve uma run do assistant `asst_X`
- **THEN** o resumo dela tem `assistant_id` `asst_X`

#### Scenario: Thread vazia
- **WHEN** a thread não tem mensagens
- **THEN** `title` é null, `message_count` é 0 e `last_activity_at` é igual a `created_at`

## MODIFIED Requirements

### Requirement: Prompt de sistema global
O sistema SHALL expor `GET /system-prompt` → `{"system_prompt":"<texto>"}` e aceitar `PUT /system-prompt` com `{"system_prompt":"<texto>"}`, que passa a valer para as próximas chamadas do `/chat` sem `assistant_id` até o próximo reinício. O valor inicial vem de `agent.chat.system-prompt`; texto vazio significa sem prompt de sistema; ausente, nulo ou acima de 20.000 caracteres responde 400.

#### Scenario: Trocar o prompt
- **WHEN** o cliente envia `PUT /system-prompt` com "Responda como um pirata." e depois `POST /chat` sem `assistant_id`
- **THEN** o modelo recebe "Responda como um pirata." como mensagem de sistema

#### Scenario: Mensagem com assistant
- **WHEN** o cliente envia `PUT /system-prompt` com "Responda como um pirata." e depois `POST /chat` com `assistant_id`
- **THEN** o modelo recebe as instructions do assistant, não o prompt global

### Requirement: Modelo global
O sistema SHALL expor `GET /model` → `{"model":"<valor>"}` e aceitar `PUT /model` com `{"model":"<valor>"}` nos formatos de modelo dos provedores, que passa a valer para as próximas chamadas do `/chat` sem `assistant_id` até o próximo reinício. O valor inicial é `agent.llm.default`; vazio volta ao padrão; provedor declarado sem chave responde 400 com a mensagem `Provider '<id>' is not configured.`

#### Scenario: Trocar o modelo
- **WHEN** o cliente envia `PUT /model` com `stub:outro` e depois `POST /chat` sem `assistant_id`
- **THEN** a chamada vai para o modelo `outro` do provedor `stub`

#### Scenario: Provedor inativo
- **WHEN** o cliente envia `PUT /model` com `anthropic:claude-sonnet-4-5` e o provedor `anthropic` está sem chave
- **THEN** a resposta é 400 e `GET /model` continua com o valor anterior
