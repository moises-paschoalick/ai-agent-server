# Spec Delta

## MODIFIED Requirements

### Requirement: Proteção do token do bot
O sistema SHALL gravar o token do bot cifrado com a chave dos segredos do servidor, sem exigir configuração. O token nunca aparece inteiro em respostas da API, nem em mensagens de erro ou logs; a API mostra só o começo (parte do id público do bot) e os 4 últimos caracteres, para reconhecê-lo.

#### Scenario: Leitura do canal
- **WHEN** o cliente lê um canal
- **THEN** a resposta não contém o token inteiro, só a indicação de que ele está configurado e as suas pontas, como `123456…WXYZ`

#### Scenario: Chave ausente
- **WHEN** `AGENT_SECRETS_KEY` não está definida e o cliente cria um canal com um token válido
- **THEN** o canal é criado, e continua funcionando depois de reiniciar o servidor com os mesmos dados

#### Scenario: Chave não pôde ser gravada
- **WHEN** `AGENT_SECRETS_KEY` não está definida, o servidor não consegue gravar a chave e o cliente tenta criar um canal
- **THEN** a resposta é 400 com uma mensagem que cita `AGENT_SECRETS_KEY`, e nada é gravado

#### Scenario: Chave trocada
- **WHEN** o servidor sobe com uma chave diferente da que cifrou o token de um canal ativo
- **THEN** o servidor sobe e esse canal fica em `error`, pedindo o token de novo

#### Scenario: Chave perdida
- **WHEN** há um canal ativo e o servidor sobe sem `AGENT_SECRETS_KEY` e sem a chave gerada antes
- **THEN** o servidor sobe, e esse canal fica em `error`, com uma mensagem que pede para restaurar a chave ou digitar o token de novo

#### Scenario: Token digitado de novo
- **WHEN** o canal está em `error` pela chave perdida, é desativado, recebe o token de novo e é ativado
- **THEN** o canal volta a funcionar com uma chave nova
