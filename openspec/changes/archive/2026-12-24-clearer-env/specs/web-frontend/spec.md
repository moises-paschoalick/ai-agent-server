## MODIFIED Requirements

### Requirement: Acesso ao backend pela mesma origem
O front SHALL chamar o backend só por caminhos relativos sob `/api` (por exemplo `/api/chat`), e um proxy na mesma origem SHALL repassar `/api/<caminho>` para `<BACKEND_URL>/<caminho>`, acrescentando `Authorization: Bearer <chave do playground>`. A chave é a de `AGENT_PLAYGROUND_KEY` ou, sem ela, a que o backend gerou. Isso vale para o servidor de desenvolvimento e para a imagem publicada.

#### Scenario: Chamada pelo proxy
- **WHEN** o front envia `POST /api/chat`
- **THEN** o backend recebe `POST /chat` com `Authorization: Bearer <chave do playground>`

#### Scenario: Backend fora do ar
- **WHEN** o backend não responde
- **THEN** o front mostra uma mensagem de erro, sem travar a tela

#### Scenario: Desenvolvimento sem chaves
- **WHEN** o desenvolvedor roda `npm run dev` e depois inicia o backend em `backend/`, sem `AGENT_PLAYGROUND_KEY` nem `AGENT_API_KEYS`
- **THEN** o playground funciona sem reiniciar o servidor de desenvolvimento

#### Scenario: Backend em outra máquina
- **WHEN** `BACKEND_URL` do servidor de desenvolvimento aponta para outra máquina e `AGENT_PLAYGROUND_KEY` não está definida
- **THEN** a chave gerada pelo backend local não é enviada

### Requirement: Imagem do front
O repositório SHALL ter uma imagem do front que constrói o app e o serve com o proxy de `/api`. A configuração vem por variáveis de ambiente (`BACKEND_URL`, `AGENT_PLAYGROUND_KEY`, `FRONTEND_USER`, `FRONTEND_PASSWORD`). `AGENT_PLAYGROUND_KEY` precisa ser uma das `AGENT_API_KEYS` do backend. Sem ela, a imagem usa a chave gerada pelo backend, quando o arquivo dela está montado no container. A imagem roda sem acesso à internet: estilos e fontes saem do próprio build.

#### Scenario: Container do front
- **WHEN** a imagem roda com `BACKEND_URL` apontando para um backend no ar e `AGENT_PLAYGROUND_KEY` igual a uma das `AGENT_API_KEYS` dele
- **THEN** a página abre e o ciclo de conversa funciona

#### Scenario: Sem chave disponível
- **WHEN** a imagem roda sem `AGENT_PLAYGROUND_KEY` e sem o arquivo da chave
- **THEN** a página abre, o log do container avisa que falta a chave, e `/api` recebe o 401 do backend
