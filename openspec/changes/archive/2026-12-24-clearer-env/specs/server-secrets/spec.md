## MODIFIED Requirements

### Requirement: Chave do playground gerada
Com a geração ligada, o servidor SHALL gerar a chave do playground ao iniciar, gravá-la em um arquivo e reutilizá-la nos próximos inícios. A chave tem ao menos 192 bits aleatórios. Nenhuma variável de ambiente acrescenta uma chave aceita: além do arquivo gerado, o servidor só aceita as chaves de `AGENT_API_KEYS`.

#### Scenario: Primeiro início
- **WHEN** o servidor inicia com a geração ligada e sem o arquivo
- **THEN** o arquivo é criado antes de o servidor atender, e a chave dele é aceita pela API

#### Scenario: Reinício
- **WHEN** o servidor reinicia com o mesmo arquivo
- **THEN** a chave continua a mesma

#### Scenario: Variável definida
- **WHEN** `AGENT_PLAYGROUND_KEY` está definida no ambiente do servidor, não está em `AGENT_API_KEYS` e existe um arquivo com outra chave
- **THEN** o servidor aceita a chave do arquivo e as `AGENT_API_KEYS`, recusa o valor da variável e avisa no log, sem o valor

## ADDED Requirements

### Requirement: Geração da chave do playground configurável
O servidor SHALL ter `AGENT_PLAYGROUND_KEY_GENERATE` para ligar (`true`) ou desligar (`false`) a geração da chave do playground. O padrão é `true` ao rodar fora de container e no compose, e `false` na imagem do backend e na imagem única. Com a geração desligada, o servidor não cria o arquivo e não aceita a chave de um arquivo que já exista, e registra no log que o ignorou.

#### Scenario: Backend sozinho em produção
- **WHEN** a imagem do backend sobe só com `AGENT_API_KEYS=chave-a`
- **THEN** nenhum arquivo de chave é criado e só `chave-a` é aceita

#### Scenario: Arquivo antigo com a geração desligada
- **WHEN** a geração está desligada e existe um arquivo de chave de um início anterior
- **THEN** a chave do arquivo é recusada com 401 e o log avisa que o arquivo foi ignorado

#### Scenario: Desenvolvimento local
- **WHEN** o servidor roda fora de container sem `AGENT_PLAYGROUND_KEY_GENERATE`
- **THEN** a chave do playground é gerada e aceita

### Requirement: Chave do playground marcada na lista
Quando `AGENT_PLAYGROUND_KEY` está definida no servidor e é uma das `AGENT_API_KEYS`, o servidor SHALL tratá-la como a chave do playground: as runs do `/chat` feitas com ela têm origem `playground`, e `GET /playground/api-key` a devolve. A variável não acrescenta nenhuma chave aceita.

#### Scenario: Front em outro serviço
- **WHEN** `AGENT_API_KEYS` contém `chave-a,chave-p`, `AGENT_PLAYGROUND_KEY` é `chave-p` e a geração está desligada
- **THEN** uma mensagem do `/chat` com `chave-p` cria uma run de origem `playground`, e uma com `chave-a`, de origem `api`

#### Scenario: Imagem única
- **WHEN** a imagem única sobe sem chaves definidas
- **THEN** a chave que ela gera é aceita, as runs do playground têm origem `playground` e `/data` não ganha `playground.key`

### Requirement: Nome antigo da chave do playground
O servidor e a imagem do front SHALL ignorar a variável `AGENT_API_KEY` e, quando ela estiver definida, registrar um aviso no log dizendo que ela deixou de valer, sem mostrar o valor. O aviso do front diz que o nome novo é `AGENT_PLAYGROUND_KEY`; o do servidor diz que a chave do playground deve estar em `AGENT_API_KEYS`.

#### Scenario: .env antigo no servidor
- **WHEN** o servidor inicia com `AGENT_API_KEY` definida
- **THEN** o log avisa que a variável é ignorada, o valor não aparece, e essa chave só é aceita se estiver em `AGENT_API_KEYS`

#### Scenario: Front com o nome antigo
- **WHEN** a imagem do front inicia com `AGENT_API_KEY` definida
- **THEN** o log do container avisa da troca de nome, e o proxy usa `AGENT_PLAYGROUND_KEY` ou o arquivo da chave
