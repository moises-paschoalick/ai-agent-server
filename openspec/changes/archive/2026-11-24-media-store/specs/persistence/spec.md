# Spec Delta

## MODIFIED Requirements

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
