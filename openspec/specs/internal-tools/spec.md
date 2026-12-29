# internal-tools Specification

## Purpose

Ferramentas que o próprio servidor executa chamando um provedor externo, com custo e demora, e que devolvem ao modelo um texto curto e à conversa arquivos de mídia. A primeira é `generate_image`.

## Requirements

### Requirement: Resultado de ferramenta interna
Uma ferramenta interna SHALL devolver ao modelo só um texto curto, que cita cada arquivo produzido pelo id `med_...`, e gravar os arquivos como mídia da thread. Os bytes nunca vão para o modelo nem para o texto do resultado.

#### Scenario: Imagem gerada
- **WHEN** o modelo chama `generate_image` com `{"prompt":"um gato laranja"}` e o provedor devolve uma imagem PNG
- **THEN** a imagem fica gravada como mídia da thread
- **AND** o resultado da tool no histórico é um texto que cita o id `med_...` da imagem e não contém base64

### Requirement: Falha de ferramenta interna
Quando a ferramenta interna falhar (o provedor recusa, dá erro, passa do tempo `AGENT_IMAGE_TIMEOUT` ou atinge um limite), o sistema SHALL devolver ao modelo um texto que diz que a ferramenta falhou, sem chave nem resposta bruta do provedor, e a execução SHALL continuar como depois de qualquer resultado de tool.

#### Scenario: Provedor recusa o prompt
- **WHEN** o provedor de imagem recusa o pedido por política de conteúdo
- **THEN** o resultado da tool diz que a imagem não pôde ser gerada, nenhuma mídia é gravada e o modelo responde em texto

#### Scenario: Tempo esgotado
- **WHEN** o provedor não responde dentro de `AGENT_IMAGE_TIMEOUT`
- **THEN** o resultado da tool diz que a geração passou do tempo e a resposta da execução não é um erro

### Requirement: Ferramentas internas ativadas por configuração
`generate_image` SHALL existir só quando `AGENT_IMAGE_MODEL` estiver preenchido. Sem ele, nenhuma execução a recebe e ela não aparece no catálogo. Com `AGENT_IMAGE_MODEL` preenchido e o provedor dele sem chave, a aplicação SHALL não subir, com mensagem que cita `AGENT_IMAGE_MODEL`.

#### Scenario: Sem configuração
- **WHEN** a aplicação sobe sem `AGENT_IMAGE_MODEL` e o cliente envia `POST /chat`
- **THEN** o modelo não recebe `generate_image`

#### Scenario: Provedor sem chave
- **WHEN** a aplicação sobe com `AGENT_IMAGE_MODEL=openai:gpt-image-2` e o provedor `openai` sem chave
- **THEN** a subida falha com mensagem que cita `AGENT_IMAGE_MODEL`

### Requirement: Ferramentas internas oferecidas por execução
Com a ferramenta ativa, uma execução sem assistant (`POST /chat` sem `assistant_id`) SHALL recebê-la. Uma execução com assistant (run do `/v1` ou `POST /chat` com `assistant_id`) SHALL recebê-la só quando o assistant (ou a run, quando ela traz `tools`) declara uma function com o nome dela, qualquer que seja `AGENT_SYSTEM_TOOLS_MODE`. A declaração não vira tool do cliente.

#### Scenario: Sync sem assistant
- **WHEN** `AGENT_IMAGE_MODEL` está preenchido e o cliente envia `POST /chat` sem `assistant_id`
- **THEN** o modelo recebe `generate_image`

#### Scenario: Assistant sem declaração no modo all
- **WHEN** o modo de system tools é `all` e o assistant não declara `generate_image`
- **THEN** o modelo recebe as system tools e não recebe `generate_image`

#### Scenario: Assistant que declara
- **WHEN** o assistant tem uma tool `function` chamada `generate_image`
- **THEN** o modelo recebe `generate_image` como ferramenta interna, e uma chamada a ela é executada pelo servidor, sem `requires_action` nem `tool_call` para o cliente

#### Scenario: Declaração sem configuração
- **WHEN** o assistant declara `generate_image` e `AGENT_IMAGE_MODEL` está vazio
- **THEN** o assistant é aceito, e o modelo não recebe `generate_image` nem uma tool do cliente com esse nome

### Requirement: Ferramenta generate_image
`generate_image` SHALL aceitar `prompt` (texto obrigatório, até 4.000 caracteres) e `size` opcional (`1024x1024`, `1536x1024` ou `1024x1536`; padrão `AGENT_IMAGE_SIZE`, `1024x1024` quando vazio) e gerar exatamente uma imagem com o modelo de `AGENT_IMAGE_MODEL`. Argumento ausente ou inválido volta ao modelo como falha da ferramenta, sem chamar o provedor.

#### Scenario: Tamanho escolhido
- **WHEN** o modelo chama `generate_image` com `{"prompt":"paisagem","size":"1536x1024"}`
- **THEN** o provedor é chamado uma vez, com esse tamanho e o modelo configurado

#### Scenario: Sem prompt
- **WHEN** o modelo chama `generate_image` com `{}`
- **THEN** o resultado da tool diz que `prompt` é obrigatório e o provedor não é chamado

#### Scenario: Tamanho inválido
- **WHEN** o modelo chama `generate_image` com `size` `800x600`
- **THEN** o resultado da tool cita os tamanhos aceitos e o provedor não é chamado

### Requirement: Limite de imagens por mensagem
O sistema SHALL gerar no máximo `AGENT_IMAGE_MAX_PER_MESSAGE` imagens (padrão 2) desde a última mensagem do usuário. Uma chamada além do limite volta ao modelo como falha da ferramenta que cita o limite, sem chamar o provedor.

#### Scenario: Terceira imagem
- **WHEN** o limite é 2 e o modelo pede `generate_image` pela terceira vez na resposta à mesma mensagem do usuário
- **THEN** o provedor não é chamado e o resultado da tool cita o limite de 2

#### Scenario: Nova mensagem do usuário
- **WHEN** já foram geradas 2 imagens e o usuário envia outra mensagem pedindo uma imagem
- **THEN** a nova chamada a `generate_image` é atendida

### Requirement: Ferramenta oferecida pelas bases do assistant
`search_knowledge` SHALL ser oferecida pelas bases ligadas ao assistant, e não por uma function com o nome dela nem pela ausência de assistant. O nome SHALL ser reservado: o catálogo e os fluxos não podem usá-lo, e uma function com ele não vira tool do cliente.

#### Scenario: Function com o nome reservado
- **WHEN** um assistant sem bases declara uma function `search_knowledge`
- **THEN** o assistant é aceito, e o modelo não recebe `search_knowledge` nem uma tool do cliente com esse nome

#### Scenario: Catálogo
- **WHEN** o cliente cria no catálogo uma tool chamada `search_knowledge`
- **THEN** a resposta é 409 com `code` `conflict`, como nas outras ferramentas internas
