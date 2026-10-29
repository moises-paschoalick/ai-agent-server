# web-frontend Specification

## Purpose

Playground web do AgentCore: uma interface para conversar com o agente pelo contrato síncrono, simular o ciclo de tools do cliente e gerenciar threads, tools, prompt de sistema e modelo. É servido de forma que a API key do backend nunca chegue ao navegador.

## Requirements

### Requirement: Acesso ao backend pela mesma origem
O front SHALL chamar o backend só por caminhos relativos sob `/api` (por exemplo `/api/chat`), e um proxy na mesma origem SHALL repassar `/api/<caminho>` para `<BACKEND_URL>/<caminho>`, acrescentando `Authorization: Bearer <AGENT_API_KEY>`. Isso vale para o servidor de desenvolvimento e para a imagem publicada.

#### Scenario: Chamada pelo proxy
- **WHEN** o front envia `POST /api/chat`
- **THEN** o backend recebe `POST /chat` com `Authorization: Bearer <AGENT_API_KEY>`

#### Scenario: Backend fora do ar
- **WHEN** o backend não responde
- **THEN** o front mostra uma mensagem de erro, sem travar a tela

### Requirement: Chave fora do navegador
A API key SHALL existir só no proxy, nunca no JavaScript, no HTML ou nas variáveis expostas ao navegador (`VITE_*`). O build do front não recebe a chave.

#### Scenario: Bundle publicado
- **WHEN** o front é construído e o servidor de proxy recebe a chave por variável de ambiente
- **THEN** procurar a chave nos arquivos servidos ao navegador não encontra nada

### Requirement: Acesso protegido opcional
Quando `FRONTEND_USER` e `FRONTEND_PASSWORD` estiverem definidos, a imagem do front SHALL exigir HTTP basic auth em todas as páginas e em `/api`. Sem essas variáveis, o acesso é livre, para uso local.

#### Scenario: Deploy com senha
- **WHEN** a imagem roda com `FRONTEND_USER` e `FRONTEND_PASSWORD` e o navegador acessa sem credenciais
- **THEN** a resposta é 401 e nenhuma chamada chega ao backend

#### Scenario: Uso local
- **WHEN** a imagem roda sem essas variáveis
- **THEN** a página abre sem pedir senha

### Requirement: Conversa com ciclo de tool do cliente
O front SHALL:
- criar threads (`POST /threads`) e enviar mensagens (`POST /chat`);
- mostrar respostas `message` como mensagens do assistente;
- mostrar respostas `tool_call` com o nome da tool, os argumentos e um campo para o resultado;
- enviar o resultado com `POST /tools/result`, incluindo `tool_name`, `tool_output` e o `tool_call_id` recebido.

#### Scenario: Ciclo completo
- **WHEN** o usuário pergunta o status de um pedido, o backend devolve `tool_call` para `get_order_status`, o usuário informa "shipped" e o backend responde com texto
- **THEN** a tela mostra a pergunta, a tool call com os argumentos, o resultado enviado e a resposta final

### Requirement: Lista de threads
O front SHALL listar as threads a partir de `GET /threads`, que devolve uma lista de ids, e permitir abrir o histórico (`GET /threads/{id}/history`) e apagar uma thread (`DELETE /threads/{id}`).

#### Scenario: Threads existentes
- **WHEN** o backend tem duas threads e o front carrega
- **THEN** a sidebar lista as duas, identificadas pelo id, e abrir uma mostra o seu histórico

### Requirement: Tools no front
O front SHALL listar as tools de `GET /tools`, tratar como somente leitura as de `kind` `system` e permitir criar, editar e apagar as de `kind` `dynamic`, enviando `name`, `description` e `parameters` (JSON Schema).

#### Scenario: Tool de sistema
- **WHEN** o front lista `get_current_datetime`, de `kind` `system`
- **THEN** ela aparece sem as ações de editar e apagar

### Requirement: Modelo e prompt de sistema
O front SHALL:
- preencher o seletor de modelo com `GET /models`, mostrando também o valor de `GET /model` quando ele não estiver na lista;
- trocar o modelo com `PUT /model`;
- ler e salvar o prompt de sistema com `GET` e `PUT /system-prompt`.

Se `GET /models` falhar, o resto da tela (tools, threads, prompt) carrega mesmo assim.

#### Scenario: Troca de modelo
- **WHEN** o usuário escolhe outro modelo no seletor
- **THEN** o front envia `PUT /model` e a próxima mensagem usa esse modelo

### Requirement: Erros do backend visíveis
Quando o backend responder com erro, o front SHALL mostrar a mensagem de `error.message` (por exemplo `No thread found with id '...'`) em vez de uma mensagem genérica, quando ela existir.

#### Scenario: Conversa apagada
- **WHEN** o usuário envia uma mensagem numa thread que não existe mais
- **THEN** o front mostra a mensagem 404 devolvida pelo backend

### Requirement: Imagem do front
O repositório SHALL ter uma imagem do front que constrói o app e o serve com o proxy de `/api`. A configuração vem por variáveis de ambiente (`BACKEND_URL`, `AGENT_API_KEY`, `FRONTEND_USER`, `FRONTEND_PASSWORD`). A imagem roda sem acesso à internet: estilos e fontes saem do próprio build.

#### Scenario: Container do front
- **WHEN** a imagem roda com `BACKEND_URL` e `AGENT_API_KEY` apontando para um backend no ar
- **THEN** a página abre e o ciclo de conversa funciona
