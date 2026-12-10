# server-secrets Specification

## Purpose

Chaves que o próprio servidor usa, a do playground e a que cifra os segredos guardados: como são geradas, onde ficam, o que prevalece e o que acontece quando se perdem.

## Requirements

### Requirement: Chave do playground gerada
Sem `AGENT_API_KEY`, o servidor SHALL gerar a chave do playground ao iniciar, gravá-la em um arquivo e reutilizá-la nos próximos inícios. A chave tem ao menos 192 bits aleatórios. Com `AGENT_API_KEY`, o servidor usa esse valor e não lê nem grava o arquivo.

#### Scenario: Primeiro início
- **WHEN** o servidor inicia sem `AGENT_API_KEY` e sem o arquivo
- **THEN** o arquivo é criado antes de o servidor atender, e a chave dele é aceita pela API

#### Scenario: Reinício
- **WHEN** o servidor reinicia com o mesmo arquivo
- **THEN** a chave continua a mesma

#### Scenario: Variável definida
- **WHEN** `AGENT_API_KEY` está definida e existe um arquivo com outra chave
- **THEN** só o valor da variável é aceito como chave do playground

### Requirement: Chave dos segredos gerada
Sem `AGENT_SECRETS_KEY`, o servidor SHALL gerar a chave dos segredos quando precisar cifrar o primeiro segredo, gravá-la no diretório de dados e reutilizá-la depois. O servidor SHALL NOT gerar essa chave ao iniciar. Com `AGENT_SECRETS_KEY`, o servidor usa esse valor e ignora o arquivo.

#### Scenario: Servidor sem segredos
- **WHEN** o servidor inicia e nenhum segredo é guardado
- **THEN** nenhuma chave dos segredos é gravada

#### Scenario: Primeiro segredo
- **WHEN** o primeiro token de bot é guardado sem `AGENT_SECRETS_KEY`
- **THEN** a chave é gravada no diretório de dados, e o token continua legível depois de reiniciar

#### Scenario: Passar a chave gerada para a variável
- **WHEN** `AGENT_SECRETS_KEY` recebe o conteúdo do arquivo e o servidor reinicia sem o arquivo
- **THEN** os segredos guardados continuam legíveis

#### Scenario: Armazenamento em PostgreSQL
- **WHEN** a chave é gerada com `AGENT_STORE=postgres`
- **THEN** o log avisa que o arquivo precisa ser mantido entre deploys ou a chave definida em `AGENT_SECRETS_KEY`, sem mostrar o valor

### Requirement: Arquivo de chave inválido
Um arquivo de chave vazio ou com conteúdo inválido SHALL impedir o início do servidor, com uma mensagem que diz qual é o arquivo e não mostra o conteúdo. O servidor não substitui o arquivo.

#### Scenario: Chave dos segredos truncada
- **WHEN** o arquivo da chave dos segredos tem menos de 32 bytes em base64 e `AGENT_SECRETS_KEY` não está definida
- **THEN** o servidor não inicia, a mensagem cita o arquivo, e ele fica como estava

### Requirement: Chaves geradas protegidas
As chaves geradas SHALL NOT aparecer em logs, respostas da API, navegador, imagens ou no repositório. Em sistemas com permissões POSIX, só o usuário do servidor pode ler os arquivos. O container do front recebe apenas a chave do playground.

#### Scenario: Permissão dos arquivos
- **WHEN** o servidor gera uma chave no Linux
- **THEN** o arquivo tem permissão `600`

#### Scenario: Container do front
- **WHEN** o compose sobe e um canal já foi criado
- **THEN** a chave dos segredos e os dados do backend não existem no container do front

#### Scenario: Repositório
- **WHEN** o backend roda a partir de `backend/` e gera as duas chaves
- **THEN** `git status` não mostra os arquivos
