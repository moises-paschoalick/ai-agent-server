## MODIFIED Requirements

### Requirement: Compose sem chaves do servidor
O compose SHALL funcionar só com a chave de um provedor no `.env`. O backend gera a chave do playground num volume que o front monta só para leitura, sem acesso ao volume de dados do backend. No compose, o playground SHALL usar sempre a chave gerada, mesmo que `AGENT_PLAYGROUND_KEY` esteja no `.env` ou no shell.

#### Scenario: Backend recriado sem chaves no `.env`
- **WHEN** o `.env` só tem a chave de um provedor e o usuário roda `docker compose up -d --force-recreate backend`
- **THEN** o front continua autenticado, sem ser reiniciado

#### Scenario: `.env` antigo
- **WHEN** o `.env` tem `AGENT_API_KEYS`, `AGENT_API_KEY` e `AGENT_SECRETS_KEY`
- **THEN** o compose funciona, o playground usa a chave gerada, as `AGENT_API_KEYS` continuam aceitas e os canais já cadastrados continuam legíveis

#### Scenario: Chave definida no shell
- **WHEN** `AGENT_PLAYGROUND_KEY` está exportada no shell
- **THEN** o front ignora o valor, usa a chave gerada, e o playground funciona

## ADDED Requirements

### Requirement: Modelo de .env enxuto
O `.env.example` SHALL trazer primeiro as chaves dos provedores e, depois, só as variáveis usadas para colocar o servidor em produção: chaves dos programas clientes, senha do playground, armazenamento, chave dos segredos e modelo padrão. As demais variáveis ficam só no guia de configuração, para o qual o arquivo aponta.

#### Scenario: Início rápido
- **WHEN** alguém copia o `.env.example` para `.env` e preenche só a chave de um provedor
- **THEN** `docker compose up --build` sobe o playground funcionando

#### Scenario: Variável avançada
- **WHEN** alguém procura `AGENT_LLM_DISCOVERY_TTL`
- **THEN** a encontra no guia de configuração, e não no `.env.example`
