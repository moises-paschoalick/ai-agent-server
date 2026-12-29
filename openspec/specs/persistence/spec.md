# persistence Specification

## Purpose

Define onde o servidor guarda assistants, tools, threads, mensagens e runs (memória e arquivos, ou PostgreSQL), como os dados existentes são importados e como o servidor se comporta depois de um restart ou com o banco indisponível.

## Requirements

### Requirement: Escolha do armazenamento
O sistema SHALL guardar os dados conforme `AGENT_STORE`:
- `memory` (padrão): threads, mensagens, mídia e runs em memória, e assistants e tools nos arquivos de `data/`, como antes;
- `postgres`: tudo no PostgreSQL de `DATABASE_URL`, que aceita `postgresql://user:senha@host:porta/db` e `jdbc:postgresql://...`.

Qualquer outro valor, ou `postgres` sem `DATABASE_URL`, impede a subida com mensagem que cita a variável.

#### Scenario: Padrão em memória
- **WHEN** a aplicação sobe sem `AGENT_STORE`
- **THEN** threads, mensagens, mídia e runs ficam em memória, e assistants e tools continuam nos arquivos de `data/`

#### Scenario: Valor inválido
- **WHEN** a aplicação sobe com `AGENT_STORE=mongo`
- **THEN** a subida falha com mensagem que cita `AGENT_STORE`

#### Scenario: URL da Railway
- **WHEN** a aplicação sobe com `AGENT_STORE=postgres` e `DATABASE_URL=postgresql://app:segredo@db:5432/agent`
- **THEN** a aplicação conecta nesse banco e cria as tabelas que faltam

### Requirement: Dados sobrevivem ao restart
Com `postgres`, o sistema SHALL devolver iguais, depois de reiniciar o backend e sem volume no container:
- assistants e tools, com as mesmas regras de criação, edição e remoção;
- threads, com `created_at` e `metadata`;
- mensagens, inclusive tool calls, resultados e `assistant_id`, na ordem;
- a mídia das threads, com os mesmos bytes e tipo MIME;
- o resumo de threads e o histórico;
- as runs.

Isso vale para o contrato síncrono e para o `/v1`.

#### Scenario: Conversa depois do restart
- **WHEN** uma conversa com um ciclo de tool do cliente é feita pelo `/chat` e o backend reinicia
- **THEN** `GET /threads/{id}/history` devolve as mesmas mensagens e a próxima mensagem do `/chat` recebe o histórico inteiro

#### Scenario: Assistant depois do redeploy
- **WHEN** um assistant é criado por `POST /v1/assistants` e o container do backend é recriado sem volume
- **THEN** `GET /v1/assistants/{id}` devolve o mesmo objeto

#### Scenario: Run concluída depois do restart
- **WHEN** uma run termina `completed` e o backend reinicia
- **THEN** `GET /v1/threads/{t}/runs/{r}` devolve o mesmo objeto, com o mesmo `usage` e as mesmas datas

#### Scenario: Imagem depois do restart
- **WHEN** o usuário envia uma mensagem com imagem e o backend reinicia
- **THEN** `GET /media/{id}` devolve a mesma imagem e a próxima mensagem do `/chat` envia a imagem ao modelo de novo

### Requirement: Importação dos arquivos
Na subida com `postgres`, o sistema SHALL importar os arquivos de `data/` para as tabelas que estiverem vazias:
- `assistants.json` entra com os mesmos ids;
- `tools.json` entra com os mesmos nomes;
- sem `tools.json`, entram as tools do seed.

Uma tabela que já tem dados não recebe importação.

#### Scenario: Primeira subida
- **WHEN** o banco está vazio e `data/assistants.json` tem o assistant `asst_abc`
- **THEN** depois da subida, `GET /v1/assistants/asst_abc` devolve esse assistant

#### Scenario: Banco já populado
- **WHEN** o banco já tem assistants e o arquivo tem outros
- **THEN** a subida não importa nada e os assistants do banco continuam os mesmos

### Requirement: Runs interrompidas pelo restart
Na subida com `postgres`, as runs em `queued` ou `in_progress` SHALL passar a `failed`, com:
- `last_error` `{"code":"server_error","message":"The server restarted while the run was in progress."}`;
- `failed_at` preenchido.

Runs em `cancelling` passam a `cancelled`, e as tool calls pendentes dessas runs recebem um resultado de interrupção. Runs em `requires_action` continuam como estão: `submit_tool_outputs` retoma a execução, e a regra de `expires_at` segue valendo.

#### Scenario: Run em andamento
- **WHEN** o backend reinicia com uma run `in_progress`
- **THEN** a run aparece `failed` com `server_error`, e uma nova mensagem ou run pode ser criada na thread

#### Scenario: Run esperando tool
- **WHEN** o backend reinicia com uma run em `requires_action` e o cliente envia `submit_tool_outputs`
- **THEN** a run continua e termina `completed`

### Requirement: Banco indisponível
Com `postgres`:
- a aplicação SHALL falhar na subida se o banco não responder, com mensagem que cita `DATABASE_URL` sem mostrar a senha;
- durante a execução, uma falha do banco responde 503 com `code` `service_unavailable` e uma mensagem genérica, sem detalhes da conexão;
- `GET /health` continua respondendo.

#### Scenario: Banco fora na subida
- **WHEN** a aplicação sobe com `AGENT_STORE=postgres` e `DATABASE_URL=postgresql://app:segredo@localhost:1/agent`
- **THEN** a subida falha, a mensagem cita `DATABASE_URL` e não contém `segredo`

#### Scenario: Banco cai durante o uso
- **WHEN** o banco para de responder e o cliente envia `GET /threads`
- **THEN** a resposta é 503 `service_unavailable`, e `GET /health` continua 200

### Requirement: Armazenamento dos canais
O sistema SHALL guardar canais, contatos e mensagens de canal conforme `AGENT_STORE`. Com `postgres`, tudo fica no banco. Com `memory`, os canais ficam em um arquivo de `data/`, com o token cifrado, e os contatos e as mensagens ficam em memória, como as threads.

#### Scenario: Restart com postgres
- **WHEN** o backend reinicia com `postgres` e um canal ativo
- **THEN** o canal volta a receber mensagens e cada contato continua na mesma thread

#### Scenario: Restart com memory
- **WHEN** o backend reinicia com `memory` e um canal ativo
- **THEN** o canal volta a receber mensagens, e cada contato começa uma thread nova

### Requirement: Mensagens de canal depois do restart
Na subida com `postgres`, o sistema SHALL retomar as mensagens de canal que não terminaram, sem executar o assistant duas vezes para a mesma mensagem. Um envio interrompido não é repetido sozinho, para não duplicar a resposta.

#### Scenario: Mensagem em fila
- **WHEN** o backend reinicia com uma mensagem `queued`
- **THEN** ela é processada e respondida depois da subida

#### Scenario: Run interrompida
- **WHEN** o backend reinicia durante a run de uma mensagem
- **THEN** a run aparece `failed`, o contato recebe o texto de falha e a mensagem pode ser repetida

#### Scenario: Envio interrompido
- **WHEN** o backend reinicia durante o envio da resposta
- **THEN** a etapa 3 fica `failed`, com a indicação de que o envio foi interrompido, e a mensagem pode ser repetida

### Requirement: Armazenamento dos fluxos
O sistema SHALL guardar fluxos (rascunho e versões publicadas), conexões e execuções conforme `AGENT_STORE`. Com `postgres`, tudo fica no banco. Com `memory`, fluxos e conexões ficam em arquivos de `data/`, com os segredos das conexões cifrados, e as execuções ficam em memória, limitadas às mais recentes.

#### Scenario: Restart com postgres
- **WHEN** o backend reinicia com `postgres` e um fluxo publicado
- **THEN** o fluxo continua publicado na mesma versão, com o mesmo rascunho, e suas execuções continuam listadas

#### Scenario: Restart com memory
- **WHEN** o backend reinicia com `memory` e um fluxo publicado
- **THEN** o fluxo e suas conexões continuam iguais, e a lista de execuções começa vazia

#### Scenario: Arquivo sem segredo aberto
- **WHEN** uma conexão com token Bearer é salva com `memory`
- **THEN** o arquivo de conexões em `data/` não contém o token em texto aberto

### Requirement: Importação dos fluxos
Na subida com `postgres`, o sistema SHALL importar os arquivos de fluxos e de conexões de `data/` quando as tabelas correspondentes estiverem vazias, mantendo ids, versões e segredos cifrados.

#### Scenario: Troca de memory para postgres
- **WHEN** o backend sobe com `postgres` pela primeira vez, havendo fluxos e conexões em `data/`
- **THEN** os mesmos fluxos e conexões aparecem nas rotas, e as conexões continuam funcionando com a mesma `AGENT_SECRETS_KEY`

### Requirement: Armazenamento das bases de conhecimento
Bases, arquivos originais, documentos e trechos indexados SHALL ficar no PostgreSQL e sobreviver ao restart.

#### Scenario: Restart
- **WHEN** o backend reinicia com uma base de documentos `completed`
- **THEN** a base e os documentos continuam iguais, e a busca funciona sem nova indexação

### Requirement: Banco sem pgvector
Com `AGENT_STORE=postgres` e a extensão `vector` ausente, ou sem permissão para criá-la, o servidor SHALL subir normalmente, com as bases indisponíveis e o motivo no log e em `GET /knowledge-bases/status`. Quando a extensão passar a existir, as bases SHALL ficar disponíveis no próximo início, sem outro passo.

#### Scenario: PostgreSQL comum
- **WHEN** o servidor sobe com um PostgreSQL que não tem pgvector
- **THEN** conversas, assistants e canais funcionam, e o motivo cita a extensão `vector`

#### Scenario: Sem permissão
- **WHEN** a extensão está instalada no banco e o usuário não pode criá-la
- **THEN** o servidor sobe e o motivo traz o comando que um administrador deve executar

#### Scenario: Extensão criada depois
- **WHEN** um administrador cria a extensão e o servidor reinicia
- **THEN** as bases ficam disponíveis

### Requirement: Armazenamento dos servidores MCP
Com `AGENT_STORE=postgres`, os servidores MCP, com a lista de tools e a credencial cifrada, SHALL ficar no banco e continuar depois de um reinício. Com `AGENT_STORE=memory`, eles SHALL ficar em `mcp-servers.json`, no diretório de dados, e ser importados na primeira subida com PostgreSQL. Os itens `mcp` do assistant SHALL ser guardados com ele.

#### Scenario: Reinício
- **WHEN** o servidor com PostgreSQL reinicia
- **THEN** o servidor MCP e as tools marcadas no assistant continuam, sem conectar ao serviço na subida

#### Scenario: Reinício sem PostgreSQL
- **WHEN** o servidor com `AGENT_STORE=memory` reinicia
- **THEN** os servidores MCP são lidos de `mcp-servers.json`, com a credencial cifrada

### Requirement: Canais Web no armazenamento
O sistema SHALL guardar canais Web nos dois armazenamentos, com `bot_id` nulo no Postgres, sem conflito entre vários canais Web. Canais gravados antes do campo `type` são lidos como `telegram`.

#### Scenario: Dois canais web
- **WHEN** o cliente cria dois canais Web com `AGENT_STORE=postgres`
- **THEN** os dois são gravados e lidos de volta com `type: "web"`

#### Scenario: Canal antigo
- **WHEN** o servidor lê um canal gravado antes da migração
- **THEN** o canal tem `type: "telegram"` e continua funcionando
