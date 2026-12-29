# audit-log Specification

## Purpose

Define a trilha de auditoria do servidor: quais eventos são registrados, o que cada evento guarda e nunca guarda, como consultá-los e por quanto tempo ficam.

## Requirements

### Requirement: Eventos de execução
O sistema SHALL registrar um evento de auditoria para cada:
- chamada ao modelo (`llm_call`): modelo, latência, tokens e resultado;
- tool pedida pelo modelo (`tool_call`): nome e tipo (`system`, `internal`, `flow` ou `client`); nas tools executadas no servidor, também a duração;
- mudança de status de run (`run_status`).

Cada evento guarda data, tipo, thread, run, assistant e um hash da chave de API.

#### Scenario: Chamada ao modelo
- **WHEN** uma mensagem pelo `/chat` recebe resposta em texto do modelo
- **THEN** existe um evento `llm_call` com a thread, o modelo, `latency_ms` e os tokens dessa chamada

#### Scenario: System tool no meio
- **WHEN** o modelo pede `calculate` e depois responde em texto
- **THEN** existem dois eventos `llm_call` e um `tool_call` com `tool_name` `calculate` e tipo `system`

#### Scenario: Tool de fluxo
- **WHEN** o modelo pede `consultar_pedido`, atendida por um fluxo
- **THEN** existe um `tool_call` com `tool_name` `consultar_pedido`, tipo `flow` e a duração do fluxo, sem os argumentos nem o resultado

### Requirement: Eventos de alteração
O sistema SHALL registrar um evento, com a data, o id afetado e o hash da chave, para:
- criação, edição e remoção de assistant (`assistant_created`, `assistant_updated`, `assistant_deleted`);
- criação, edição e remoção de tool (`tool_created`, `tool_updated`, `tool_deleted`);
- remoção de thread (`thread_deleted`).

#### Scenario: Assistant editado
- **WHEN** o cliente altera um assistant por `POST /v1/assistants/{id}`
- **THEN** existe um evento `assistant_updated` com o id do assistant

### Requirement: Dados que a auditoria não guarda
Os eventos de auditoria SHALL NOT conter:
- o texto das mensagens, os argumentos e os resultados das tools, as instructions dos assistants;
- a chave de API (só um hash de 12 caracteres hexadecimais, que não permite recuperá-la);
- as chaves dos provedores.

#### Scenario: Conteúdo fora da auditoria
- **WHEN** o usuário envia "meu CPF é 123" e o modelo responde
- **THEN** nenhum evento de auditoria contém "123" nem a chave Bearer usada

### Requirement: Consulta da auditoria
O sistema SHALL responder a `GET /audit/events`, com a mesma autenticação do contrato síncrono, com os eventos do mais novo para o mais antigo.
- **Filtros opcionais:** `thread_id`, `run_id`, `assistant_id`, `type` e `since` (ISO-8601).
- **`limit`:** padrão 50, máximo 500; fora disso, 400.

Com `AGENT_STORE=memory`, os últimos 1.000 eventos ficam disponíveis em memória.

#### Scenario: Eventos de uma thread
- **WHEN** o cliente envia `GET /audit/events?thread_id=thread_abc&type=llm_call`
- **THEN** a resposta é 200 com os eventos `llm_call` dessa thread, mais novo primeiro

#### Scenario: Limite inválido
- **WHEN** o cliente envia `GET /audit/events?limit=1000`
- **THEN** a resposta é 400 com `code` `invalid_request`

### Requirement: Retenção e remoções
Os eventos SHALL sobreviver à remoção da thread, do assistant ou da tool a que se referem, e SHALL ser apagados quando ficarem mais velhos que `AGENT_AUDIT_RETENTION` (padrão 90 dias), numa limpeza diária. Uma falha ao gravar um evento SHALL NOT fazer a chamada do cliente falhar.

#### Scenario: Thread removida
- **WHEN** uma thread com conversa é removida por `DELETE /threads/{id}`
- **THEN** `GET /audit/events?thread_id={id}` continua devolvendo os eventos dela, mais o `thread_deleted`

#### Scenario: Evento antigo
- **WHEN** a retenção é de 1 dia e a limpeza roda com um evento de 2 dias
- **THEN** o evento não aparece mais na consulta

### Requirement: Tempo até o primeiro pedaço na auditoria
Os eventos `llm_call` SHALL trazer `ttft_ms`:
- numa chamada que devolve texto, é o tempo até o primeiro pedaço dele, haja ou não alguém recebendo o streaming (uma run do `/v1`, um `/chat` sem `stream`);
- numa chamada que só devolve tool calls, é igual à latência.

#### Scenario: Chamada em streaming
- **WHEN** uma mensagem do `/chat` com `stream: true` recebe resposta em texto
- **THEN** o evento `llm_call` dessa chamada tem `ttft_ms` menor ou igual a `latency_ms`

#### Scenario: Run do /v1
- **WHEN** uma run do `/v1` recebe do modelo uma resposta em texto que chega aos pedaços
- **THEN** o evento `llm_call` dessa chamada tem `ttft_ms` menor que `latency_ms`

### Requirement: Eventos de mídia dos canais
Cada transcrição, leitura de imagem e geração de voz feita por um canal SHALL gerar um evento `media_call` com a operação, o modelo, a duração da chamada, o resultado e, se já existir, a thread. Quando o provedor informa o uso de tokens, o evento o traz. O evento não guarda a transcrição, o texto lido, a resposta nem o arquivo.

#### Scenario: Transcrição concluída
- **WHEN** um canal transcreve um áudio
- **THEN** a auditoria tem um evento `media_call` com a operação `transcription`, o modelo e a duração da chamada, sem o texto

#### Scenario: Geração de voz com erro
- **WHEN** o provedor recusa a geração de voz
- **THEN** a auditoria tem um evento `media_call` com a operação `speech` e o código do erro

### Requirement: Eventos de leitura de arquivos no chat
Cada chamada a um modelo para ler um arquivo do chat SHALL gerar um evento `media_call` com a operação, o modelo, a duração, o resultado e a thread, como nos canais. Cada página escaneada é uma chamada. O evento não guarda o nome do arquivo, o texto nem o conteúdo.

#### Scenario: PDF com duas páginas escaneadas
- **WHEN** o chat lê um PDF com 2 páginas escaneadas
- **THEN** a auditoria tem dois eventos `media_call` com a operação `image_reading`

#### Scenario: PDF só com texto
- **WHEN** o chat lê um PDF com texto em todas as páginas
- **THEN** nenhum evento `media_call` é criado

### Requirement: Custo na chamada ao modelo
Cada evento `llm_call` SHALL guardar `cost_usd`, o custo da chamada calculado no momento em que ela foi feita, ou `null` quando o custo é desconhecido. `GET /audit/events` SHALL devolver o campo em todos os eventos (`null` fora de `llm_call`). Eventos gravados antes da mudança ficam com `cost_usd` `null`.

#### Scenario: Chamada com preço
- **WHEN** uma mensagem pelo `/chat` recebe resposta de um modelo com preço conhecido
- **THEN** o evento `llm_call` dessa chamada tem `cost_usd` maior que zero, junto dos tokens

#### Scenario: Chamada sem preço
- **WHEN** o modelo que respondeu não tem preço conhecido
- **THEN** o evento `llm_call` tem os tokens e `cost_usd` `null`

### Requirement: Eventos de alteração de fluxos
O sistema SHALL registrar, com a data, o id afetado e o hash da chave, a criação, edição, publicação, despublicação e remoção de fluxo (`flow_created`, `flow_updated`, `flow_published` com a versão, `flow_unpublished`, `flow_deleted`) e de conexão de fluxo (`flow_connection_created`, `flow_connection_updated`, `flow_connection_deleted`), sem os segredos.

#### Scenario: Fluxo publicado
- **WHEN** o cliente publica a versão 3 de um fluxo
- **THEN** existe um evento `flow_published` com o id do fluxo e a versão 3

#### Scenario: Conexão editada
- **WHEN** o cliente troca o token de uma conexão
- **THEN** existe um evento `flow_connection_updated` com o id da conexão, e nenhum evento contém o token

### Requirement: Eventos de chamadas da API
A auditoria SHALL ter o tipo `api_call`, com as chamadas de programas às rotas de conversa (capability `api-run-calls`), consultável por `GET /audit/events?type=api_call` com os mesmos filtros, a mesma retenção e o hash da chave. O `detail` traz `method`, `route`, `status` e, nas consultas agrupadas, `count`, `last_at` e `run_status`.

#### Scenario: Chamadas de uma thread
- **WHEN** o cliente envia `GET /audit/events?thread_id=thread_abc&type=api_call`
- **THEN** a resposta tem as chamadas do programa nessa thread, mais nova primeiro, sem o corpo dos pedidos

### Requirement: Eventos de leitura no visualizador de tabelas
Cada leitura de dados pelo visualizador de tabelas (linhas, contagem e editor SQL) SHALL gerar um evento `db_query` com a data, o hash da chave, a duração em `latency_ms`, o resultado (`success` ou `error`) e, no `detail`, a conexão, o tipo da leitura (`rows`, `count` ou `query`), o schema e a tabela (quando houver) e o número de linhas devolvidas. A navegação pelo catálogo não gera evento.

#### Scenario: Linhas lidas
- **WHEN** o cliente pede uma página de 50 linhas de `public.pedidos`
- **THEN** existe um evento `db_query` com a conexão, o tipo `rows`, o schema `public`, a tabela `pedidos` e 50 linhas

#### Scenario: Consulta com erro
- **WHEN** um SELECT do editor falha por tempo esgotado
- **THEN** existe um evento `db_query` do tipo `query` com o resultado `error`

### Requirement: Dados que o evento db_query não guarda
O evento `db_query` SHALL NOT conter o conteúdo das linhas, os valores dos filtros nem o texto do SQL, que podem trazer dados pessoais.

#### Scenario: Filtro por CPF
- **WHEN** o cliente filtra `cpf` `eq` `123.456.789-00` ou envia um SELECT com esse CPF no WHERE
- **THEN** nenhum evento de auditoria contém `123.456.789-00`

### Requirement: Eventos das bases de conhecimento
Cada chamada de embedding SHALL gerar um evento `embedding_call` com modelo, duração, tokens, custo, resultado e a operação (`index`, `search` ou `check`). Criar, alterar e apagar bases e documentos SHALL gerar eventos de alteração. Nenhum deles SHALL conter a pergunta, trechos ou nomes de arquivos.

#### Scenario: Busca auditada
- **WHEN** o modelo busca "salário da Ana"
- **THEN** existem um `tool_call` de `search_knowledge` do tipo `internal` e um `embedding_call` com a operação `search`, e nenhum evento contém "Ana"

### Requirement: Eventos de MCP
Cada chamada SHALL gerar um `tool_call` do tipo `mcp` com o nome da tool, o id do servidor, a duração e, na falha, o `error_code`. Cadastrar, alterar, atualizar a lista e apagar um servidor MCP SHALL gerar eventos de alteração com o id dele. Nenhum SHALL conter argumentos, resultado, URL ou credencial.

#### Scenario: Chamada auditada
- **WHEN** o modelo pesquisa "salário da Ana" por uma tool MCP
- **THEN** existe um `tool_call` do tipo `mcp`, e nenhum evento contém "Ana"
