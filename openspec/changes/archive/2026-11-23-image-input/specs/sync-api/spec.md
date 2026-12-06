# Spec Delta

## MODIFIED Requirements

### Requirement: Chat responde com o modelo
O sistema SHALL responder a `POST /chat` com `{"conversation_id","prompt","images"?}` gravando a mensagem do usuário e executando o motor do agente com o modelo e o prompt de sistema globais e o catálogo de tools. `conversation_id` é obrigatório, e a mensagem precisa de `prompt` ou de pelo menos uma imagem em `images` (senão 400). Uma resposta em texto devolve 200 `{"type":"message","content":"<texto>","metadata":{"latency_ms","total_tokens","model"}}`.

#### Scenario: Resposta do modelo
- **WHEN** o cliente envia `POST /chat` numa conversa existente e o modelo responde "Olá!"
- **THEN** a resposta é 200 com `type` `message` e `content` "Olá!"
- **AND** `metadata` traz `latency_ms` maior ou igual a zero, `total_tokens` e o `model` que respondeu

#### Scenario: System tool usada
- **WHEN** o modelo pede `get_current_datetime` e depois responde em texto
- **THEN** a resposta é 200 com `type` `message` e o texto final do modelo

#### Scenario: Campo antigo
- **WHEN** o cliente envia `{"conversationId":"thread_x","prompt":"oi"}`
- **THEN** a resposta é 400 com `code` `invalid_request`

#### Scenario: Só imagem
- **WHEN** o cliente envia `{"conversation_id":"thread_x","images":["data:image/png;base64,..."]}`, sem `prompt`
- **THEN** a mensagem do usuário é gravada com a imagem e sem texto, e o modelo responde normalmente

#### Scenario: Sem prompt e sem imagem
- **WHEN** o cliente envia `{"conversation_id":"thread_x","images":[]}`
- **THEN** a resposta é 400 com `code` `invalid_request`

### Requirement: Histórico de conversa existente
O sistema SHALL devolver em `GET /threads/{id}/history` 200 com as mensagens visíveis da conversa (do usuário e respostas de texto do assistente), em ordem de criação, cada uma com `role`, `content` e `images` (lista de data URLs, vazia quando a mensagem não tem imagem); tool calls e resultados de tool não aparecem.

#### Scenario: Thread nova sem mensagens
- **WHEN** o cliente consulta o histórico de uma thread recém-criada
- **THEN** a resposta é 200 com lista vazia

#### Scenario: Conversa com system tool
- **WHEN** o usuário envia uma mensagem, o modelo usa `get_current_datetime` e depois responde em texto
- **THEN** o histórico tem exatamente duas mensagens: a do usuário e a resposta em texto

#### Scenario: Mensagem com imagem
- **WHEN** o usuário enviou "o que tem aqui?" com uma imagem PNG e o modelo respondeu
- **THEN** a mensagem do usuário no histórico tem `content` "o que tem aqui?" e `images` com um data URL `data:image/png;base64,...` igual ao enviado
- **AND** a resposta do modelo tem `images` vazia

### Requirement: Resumo das threads
O sistema SHALL expor `GET /threads/summaries` → 200 com `[{conversation_id, created_at, assistant_id, title, message_count, last_activity_at}]`, da atividade mais recente para a mais antiga. Datas em segundos; `last_activity_at` é a última mensagem ou `created_at`. `assistant_id` é o do assistant que respondeu por último (por `/chat` ou por uma run do `/v1`), senão null. `title` é o texto da primeira mensagem do usuário (até 80 caracteres), `[image]` quando ela só tem imagem, ou null; `message_count` conta as mensagens visíveis.

#### Scenario: Thread do front
- **WHEN** o cliente cria uma thread e envia "qual o tempo em Campinas?" com um `assistant_id`
- **THEN** o resumo dessa thread tem esse `assistant_id`, `title` "qual o tempo em Campinas?" e `message_count` 2

#### Scenario: Thread do Node-RED
- **WHEN** uma thread criada por `POST /v1/threads` teve uma run do assistant `asst_X`
- **THEN** o resumo dela tem `assistant_id` `asst_X`

#### Scenario: Thread vazia
- **WHEN** a thread não tem mensagens
- **THEN** `title` é null, `message_count` é 0 e `last_activity_at` é igual a `created_at`

#### Scenario: Primeira mensagem só com imagem
- **WHEN** a primeira mensagem do usuário tem uma imagem e nenhum texto
- **THEN** o `title` do resumo é `[image]`

## ADDED Requirements

### Requirement: Validação de imagens da mensagem
Cada imagem de uma mensagem SHALL ser um data URL base64 de `image/png`, `image/jpeg`, `image/webp` ou `image/gif`, com até 5 MB depois de decodificada, e cada mensagem tem no máximo 4 imagens. Fora disso, a resposta é 400 `invalid_request` com o motivo, e nada é gravado. Vale para `POST /chat`, com ou sem streaming, e para as mensagens do `/v1`.

#### Scenario: Tipo não suportado
- **WHEN** o cliente envia uma imagem `data:image/bmp;base64,...`
- **THEN** a resposta é 400 com `code` `invalid_request`, a mensagem cita os tipos aceitos e o histórico não muda

#### Scenario: Imagem grande demais
- **WHEN** o cliente envia uma imagem PNG de 6 MB
- **THEN** a resposta é 400 com `code` `invalid_request` e a mensagem cita o limite de 5 MB

#### Scenario: Imagens demais
- **WHEN** o cliente envia 5 imagens na mesma mensagem
- **THEN** a resposta é 400 com `code` `invalid_request` e a mensagem cita o limite de 4

#### Scenario: Base64 inválido
- **WHEN** o cliente envia `data:image/png;base64,` seguido de texto que não é base64
- **THEN** a resposta é 400 com `code` `invalid_request`

#### Scenario: URL externa
- **WHEN** o cliente envia `https://exemplo.com/foto.png` como imagem
- **THEN** a resposta é 400 com `code` `invalid_request` e a mensagem diz que só data URLs são aceitos
