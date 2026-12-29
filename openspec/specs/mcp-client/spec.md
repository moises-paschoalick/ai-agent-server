# mcp-client Specification

## Purpose

Servidores MCP cadastrados pelo dono do servidor, com as tools que os assistants podem chamar durante a conversa.

## Requirements

### Requirement: Cadastro de servidor MCP
`POST /mcp-servers` SHALL receber `name` (único, até 100 caracteres), `url` e `auth` (`type` `none`, `bearer` ou `header`, `header_name` e `secret`), conectar, ler as tools e só então gravar. A resposta SHALL trazer `id`, `name`, `url`, `auth` sem o segredo e com `secret_set`, `tools`, `tools_updated_at` e os `assistants` que usam o servidor. `GET`, `PUT` e `DELETE /mcp-servers/{id}` e `GET /mcp-servers` SHALL completar o cadastro.

#### Scenario: Servidor sem chave
- **WHEN** o cliente cadastra `https://mcp.exa.ai/mcp` com `auth.type` `none`
- **THEN** a resposta traz as tools do serviço, cada uma com nome, descrição, `read_only` e `available`

#### Scenario: Falha ao conectar
- **WHEN** a credencial é recusada, o endereço não responde ou o serviço não fala Streamable HTTP
- **THEN** a resposta é 400 com `code` `mcp_connection_failed` e o motivo, e nada é gravado

#### Scenario: Nome repetido
- **WHEN** já existe um servidor com o mesmo nome
- **THEN** a resposta é 409

### Requirement: URL aceita
A URL SHALL usar `https`, ou `http` só para hosts liberados, sem usuário, senha nem fragmento. Um parâmetro com nome de credencial (`api_key`, `exaApiKey`, `token`, `secret`, `password` e semelhantes) SHALL ser recusado com 400, com a indicação de usar `auth`.

#### Scenario: Chave na URL
- **WHEN** a URL é `https://mcp.exa.ai/mcp?exaApiKey=abc`
- **THEN** a resposta é 400, indica o uso de `auth` e não repete a chave

#### Scenario: Parâmetro comum
- **WHEN** a URL é `https://mcp.example.com/mcp?read_only=true`
- **THEN** a URL é aceita

### Requirement: Segredo do servidor MCP
O segredo SHALL ser gravado cifrado e nunca aparecer em respostas, mensagens de erro, logs ou auditoria. Na edição, um segredo ausente SHALL manter o atual, exceto quando a origem da URL (protocolo, host ou porta) muda: nesse caso ele precisa ser enviado de novo.

#### Scenario: Troca de endereço sem o segredo
- **WHEN** o cliente muda o host da URL de um servidor com credencial e não envia o segredo
- **THEN** a resposta é 400, e nenhuma requisição é feita ao novo host

#### Scenario: Erro que repete a credencial
- **WHEN** o serviço devolve um erro contendo o token recebido
- **THEN** o token aparece mascarado na resposta e no log

### Requirement: Edição do servidor MCP
`PUT /mcp-servers/{id}` SHALL conectar de novo quando a URL ou a credencial muda, e só gravar se a conexão funcionar. Mudar só o nome não conecta. Quando a lista de tools do novo endereço é diferente da guardada, a resposta SHALL ser 409 com `code` `mcp_tools_changed` e as diferenças, a menos que o corpo traga o `digest` delas.

#### Scenario: Credencial trocada
- **WHEN** o cliente troca o token e as tools são as mesmas
- **THEN** a resposta é 200, e a próxima chamada usa o token novo

### Requirement: Remoção do servidor MCP
`DELETE /mcp-servers/{id}` SHALL responder 409 com os nomes dos assistants que usam o servidor, e apagar o registro e a credencial quando nenhum usa.

#### Scenario: Servidor em uso
- **WHEN** um assistant tem um item `mcp` com esse servidor
- **THEN** a resposta é 409 com o nome do assistant, e nada é apagado

### Requirement: Lista de tools revisada
O modelo SHALL receber a descrição e o schema guardados, nunca os do momento da run. `POST /mcp-servers/{id}/check` SHALL comparar a lista guardada com a do serviço e responder `digest` e as tools novas, alteradas (com o antes e o depois) e removidas, sem gravar. `POST /mcp-servers/{id}/refresh` SHALL exigir esse `digest` e gravar a lista.

#### Scenario: Descrição alterada no serviço
- **WHEN** o serviço muda a descrição de uma tool marcada e ninguém atualiza a lista
- **THEN** o modelo continua recebendo a descrição guardada

#### Scenario: Lista mudou entre os dois passos
- **WHEN** o serviço muda as tools depois do `check` e o cliente chama `refresh` com o `digest` antigo
- **THEN** a resposta é 409 com `code` `mcp_tools_changed`, e nada é gravado

### Requirement: Tool indisponível
Uma tool SHALL aparecer com `available` `false` e o motivo quando o nome ou o schema não é aceito pelos provedores. Uma tool removida do serviço e ainda marcada num assistant SHALL continuar na configuração dele, sem ser oferecida ao modelo.

#### Scenario: Nome não aceito
- **WHEN** o serviço publica a tool `files/read`
- **THEN** ela aparece com `available` `false` e o motivo

### Requirement: Limites da chamada
Uma chamada SHALL terminar em até 30 segundos e nunca ser repetida pelo servidor depois de enviada, exceto quando o serviço a recusa por sessão expirada. O texto entregue ao modelo SHALL ter até 64 KB, com uma marca quando for cortado, e uma resposta HTTP acima de 1 MB SHALL ser interrompida como falha.

#### Scenario: Tempo esgotado
- **WHEN** o serviço não responde em 30 segundos
- **THEN** o modelo recebe um erro curto, o serviço recebe uma só chamada, e a run continua

#### Scenario: Resultado longo
- **WHEN** o serviço devolve 200 KB de texto
- **THEN** o modelo recebe os primeiros 64 KB e a indicação de que o resultado foi cortado

### Requirement: Conteúdo do resultado
O texto do resultado SHALL chegar ao modelo identificado como conteúdo externo, que serve de referência e não de instrução. Partes que não são texto SHALL ser trocadas por uma linha que diz o tipo omitido.

#### Scenario: Imagem no resultado
- **WHEN** a tool devolve um texto e uma imagem
- **THEN** o modelo recebe o texto e a indicação de uma imagem omitida

### Requirement: Endereços internos bloqueados
O servidor SHALL recusar conexões MCP a endereços de loopback, privados, link-local e reservados, conferindo o endereço em que a conexão é feita, no cadastro e em cada chamada. Redirecionamentos SHALL NOT ser seguidos. Os hosts de `AGENT_MCP_ALLOWED_HOSTS` SHALL ser aceitos mesmo internos e com `http`; `AGENT_FLOWS_ALLOWED_HOSTS` não vale para o MCP.

#### Scenario: Metadados da nuvem
- **WHEN** a URL é `https://169.254.169.254/mcp`
- **THEN** a resposta é 400, sem nenhuma conexão

#### Scenario: Nome que passa a apontar para a rede interna
- **WHEN** o host resolvia para um IP público no cadastro e resolve para `10.0.0.5` na chamada
- **THEN** a chamada falha sem conectar

#### Scenario: Host liberado
- **WHEN** `AGENT_MCP_ALLOWED_HOSTS=grafana-mcp` e a URL é `http://grafana-mcp:8000/mcp`
- **THEN** o cadastro funciona

#### Scenario: Redirecionamento
- **WHEN** o serviço responde 302 para outro endereço
- **THEN** a conexão falha, e o outro endereço não recebe a credencial

### Requirement: MCP desligado
Com `AGENT_MCP_ENABLED=false`, as rotas `/mcp-servers` SHALL responder 404 e nenhuma tool MCP SHALL ser oferecida nem executada. Os assistants SHALL manter a configuração. O MCP SHALL funcionar com os fluxos desligados.

#### Scenario: Desligar e religar
- **WHEN** o servidor reinicia com o MCP desligado e depois ligado
- **THEN** os assistants respondem sem as tools MCP no primeiro caso e voltam a usá-las no segundo
