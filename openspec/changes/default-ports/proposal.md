# Proposal

## Why

O playground usa a porta 3000 e o backend a 8080. São as portas mais disputadas em máquinas de desenvolvimento, e quem já tem outro projeto rodando encontra um erro de porta em uso logo no primeiro início.

Além disso, o compose publica essas portas em todas as interfaces da máquina, com o login `admin/admin` como padrão. Numa rede compartilhada (escritório, Wi-Fi ou VPN), qualquer pessoa que descobre o IP abre o playground. Esse é o risco R1 de `docs/security.md`.

## What Changes

- **BREAKING: portas novas na máquina local**, com ou sem Docker:
  - playground em `http://localhost:3947`;
  - API em `http://localhost:8947`.

  As duas portas têm o mesmo final (47) para facilitar lembrar.
- **BREAKING: o compose publica só em `127.0.0.1` por padrão.** Para expor na rede de propósito, defina `AGENT_BIND=0.0.0.0` no `.env`. A documentação explica que, nesse caso, é preciso trocar a senha antes.
- **Dentro dos containers, nada muda:**
  - o backend continua em 8080, então endereços como `http://backend:8080` (front, Node-RED, compose de integração) continuam iguais;
  - a imagem única continua escutando na 8080 dentro do container.
- **Railway e outras plataformas:** `PORT` continua definindo a porta do servidor. Os serviços não precisam mudar.
- **Escolha própria:** `AGENT_PORT` e `FRONTEND_PORT` continuam mudando as portas publicadas pelo compose.
- **Documentação, exemplos, scripts e coleção da API:** todos os endereços locais são atualizados.
- **Segurança:** a documentação apresenta a troca de porta como conveniência e, no máximo, um complemento. A proteção vem do bind local e da senha.

**Fora do escopo:**
- procurar uma porta livre automaticamente;
- mudar as portas do Node-RED, do PostgreSQL ou dos testes e2e;
- mudar portas dentro de containers;
- avisar sobre a senha `admin` (fica para os ganhos rápidos de segurança).

## Capabilities

### New Capabilities

Nenhuma.

### Modified Capabilities
- `delivery`: porta do servidor sem `PORT`; endereço e interface em que o compose publica as portas.

## Impact

- **Configuração:**
  - `application.properties` (porta padrão 8947);
  - `backend/Dockerfile` (passa a fixar `PORT=8080` dentro do container);
  - `docker-compose.yml` (portas e `AGENT_BIND`);
  - `frontend/vite.config.ts` e `frontend/proxy/playgroundKey.ts` (porta do dev server e endereço local padrão do backend);
  - `.env.example`.
- **Testes:** `ServerPortDefaultTest` passa a conferir a 8947. Os testes do proxy usam o endereço novo.
- **Documentação:** cerca de 40 arquivos citam 3000 ou 8080. Os endereços internos dos containers ficam como estão, então a troca não pode ser cega.
  - O OpenAPI e a coleção do Postman são gerados por `docs/collection/generate.py`.
  - O servidor "Local" da página da API vem de `site/build.py`.
- **Quem já usa:**
  - clientes locais que chamam `localhost:8080` precisam trocar o endereço, ou definir `AGENT_PORT=8080` no `.env`;
  - quem acessa o compose de outra máquina precisa definir `AGENT_BIND=0.0.0.0`.

  As duas mudanças entram no CHANGELOG como breaking.
- **Site:** `site/index.html` e `site/docs/index.html` também são alterados pela PR #65, então pode haver conflito.
