# Proposal

## Why

O playground usa a porta 3000 e o backend a 8080, as mais disputadas em máquinas de desenvolvimento. Quem já tem outro projeto rodando encontra um erro de porta em uso logo no primeiro início.

Há também um ganho pequeno de segurança: alguns robôs e malwares testam só uma lista curta de portas comuns, onde estão a 3000 e a 8080. Isso não protege contra uma varredura de todas as portas, que leva segundos. A proteção real do playground vem de publicar as portas só em `127.0.0.1` e da senha (P1 em `docs/security.md`); esta mudança é um complemento.

## What Changes

- **BREAKING: novas portas na máquina local:** playground em `http://localhost:3900` e API em `http://localhost:8900`, com ou sem Docker.
- **Dentro dos containers:** o backend continua em 8080. Endereços entre containers, como `http://backend:8080`, não mudam.
- **Plataformas:** `PORT` continua definindo a porta do servidor.
- **Escolha própria:** `AGENT_PORT` e `FRONTEND_PORT` continuam mudando as portas publicadas pelo compose.
- **Documentação, exemplos e coleção da API:** todos os endereços locais são atualizados.

**Fora do escopo:** procurar uma porta livre automaticamente; mudar as portas do Node-RED, do PostgreSQL ou dos testes e2e; mudar a porta da imagem única dentro do container.

## Capabilities

### New Capabilities

Nenhuma.

### Modified Capabilities
- `delivery`: porta do servidor sem `PORT` e portas publicadas pelo compose.

## Impact

- **Configuração:** `docker-compose.yml`, `application.properties`, `backend/Dockerfile` (que passa a fixar a porta interna), `vite.config.ts` e `.env.example`.
- **Testes:** `ServerPortDefaultTest` confere a porta padrão.
- **Documentação:** cerca de 30 arquivos citam 3000 ou 8080. Os endereços internos de containers ficam como estão, então a troca não pode ser cega. O OpenAPI e a coleção do Postman são gerados por `docs/collection/generate.py`.
- **Segurança:** a documentação não pode apresentar a troca como proteção. Ela não substitui o acesso só local nem a senha.
- **Quem já usa:** clientes locais que chamam `localhost:8080` precisam trocar o endereço ou definir `AGENT_PORT=8080` no compose.
- **Ordem:** convém fazer junto de `zero-config-secrets`, porque as duas reescrevem o início rápido.
