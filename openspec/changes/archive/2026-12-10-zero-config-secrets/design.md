# Design

## Context

A motivação está em `proposal.md`. O que define a solução:

- **Duas chaves com usos diferentes.** A do playground é enviada pelo proxy do front ao backend. A dos segredos só o backend usa, para cifrar os tokens dos bots (`SecretCipher`, AES-256-GCM).
- **Três formas de rodar.** No Compose, front e backend são containers separados. Sem Docker, são dois processos na mesma pasta. Na imagem única, o `entrypoint.sh` já gera a chave do playground a cada início e a passa aos dois.
- **`ApiKeys` e `SecretCipher`** leem só propriedades. `AGENT_API_KEY` hoje é ignorada pelo backend, por isso o valor repetido.
- **Usuários diferentes nos containers.** O backend roda com uid 10001. O início do nginx roda como root.
- **`.gitignore`** só ignora `*.json` em `data/` e `backend/data/`, então um arquivo de chave apareceria no `git status`.

Testei o compartilhamento em containers temporários: um processo com uid 10001 gravou um arquivo `600` em um volume nomeado, e um script do início do nginx leu o valor e o entregou ao template. Com `AGENT_API_KEY` definida, a variável prevaleceu.

## Goals / Non-Goals

**Goals:**
- Nenhum comando a mais para quem roda localmente, com ou sem Docker, inclusive no Windows.
- Nenhuma mudança para quem já define as três variáveis.

**Non-Goals:**
- Dar uma chave pronta a clientes externos. Eles continuam usando `AGENT_API_KEYS`.
- Proteger a chave dos segredos de quem lê o diretório de dados inteiro. Quem precisa dessa separação define `AGENT_SECRETS_KEY`.

## Decisions

### 1. O backend gera, e o front lê

O backend grava a chave do playground em um arquivo ao criar `ApiKeys`, antes de atender. O front só lê. Um único lado que grava evita disputa, e o `depends_on: service_healthy` do Compose já garante que o arquivo existe quando o front inicia.

A chave é mantida entre inícios. Se mudasse a cada um, recriar só o backend deixaria o front com a chave antiga e 401 em tudo.

Alternativas:
- **Script que escreve no `.env`:** exigiria uma versão para Windows e mais um passo.
- **Container só para gerar as chaves:** mais um serviço no Compose, e não resolve o uso sem Docker.
- **Chave fixa no Compose:** qualquer pessoa na rede local poderia usar a API publicada.

### 2. Um volume só para a chave do playground

`AGENT_PLAYGROUND_KEY_FILE` diz onde fica o arquivo. O padrão é `playground.key` no diretório de dados. O Compose aponta para um volume próprio, montado no backend e, só para leitura, no front. Montar o volume de dados no front exporia a chave dos segredos e os tokens cifrados juntos.

O `backend/Dockerfile` cria a pasta já com o dono certo, porque um volume novo copia o dono da pasta da imagem.

A variável existe para os Compose e os Dockerfiles. Ela não entra no `.env.example`.

### 3. Como o front obtém a chave

- **Imagem:** um script `.envsh` em `/docker-entrypoint.d`, antes do que gera a configuração. Os `.sh` rodam em outro processo e não conseguem exportar variáveis. Ele recebe o mesmo tratamento de CRLF e permissão do `15-basic-auth.sh`, e `*.envsh` entra no `.gitattributes`.
- **Servidor de desenvolvimento:** o proxy lê o arquivo a cada requisição, pelo `configure` do `server.proxy`. Assim o `npm run dev` pode iniciar antes do backend. Só usa o arquivo quando `BACKEND_URL` é local, para não enviar a chave a outra máquina. O caminho padrão é `backend/data/playground.key`, seguindo `AGENT_DATA_DIR` relativo a `backend/`.

### 4. `AGENT_API_KEY` vale nos dois lados

O backend passa a aceitar `AGENT_API_KEY` além de `AGENT_API_KEYS`. Com isso, quem roda front e backend em serviços separados define a mesma variável nos dois, sem repetir o valor em outra.

No Compose, o backend recebe `AGENT_API_KEY` pela mesma substituição que o front já usa. Hoje o front considera as variáveis do shell e o backend só o `.env`, e uma variável exportada no shell causaria 401.

### 5. A chave dos segredos nasce no primeiro uso

Sem `AGENT_SECRETS_KEY`, `SecretCipher` lê `secrets.key` do diretório de dados, se existir. Se não existir, gera a chave na primeira vez que precisa cifrar, e não ao iniciar. Isso trata a chave perdida sem código para procurar segredos antigos:

| Situação ao iniciar | Resultado |
|---|---|
| Sem chave e sem canais | nada é gravado |
| Sem chave e com canais | canais em `error`, com a orientação; nada é gravado |
| A pessoa digita um token de novo | chave nova, por uma ação dela |

Na criação de um canal, a chave é garantida antes da chamada ao Telegram, no lugar do `requireKey` atual. Se não puder ser gravada, a resposta é 400, sem chamar ninguém.

O conteúdo do arquivo tem o mesmo formato de `AGENT_SECRETS_KEY` (32 bytes em base64), então passar de um para o outro é copiar o valor.

Alternativas:
- **Gerar ao iniciar:** com a chave perdida, criaria outra em silêncio.
- **Guardar no PostgreSQL:** quem lê o banco leria os tokens, e cifrar perderia o sentido.
- **Usar as duas chaves para ler:** quem define uma variável nova com canais antigos não perderia nada, mas ficaria dependendo de um arquivo que acha que não usa.

### 6. Gravação dos arquivos

Uma classe só cuida dos dois arquivos: cria a pasta, escreve em um temporário já com permissão `600` e o move para o nome final sem substituir um existente. Se outro processo criou o arquivo antes, usa o que está lá. Em sistemas sem permissões POSIX, o arquivo herda as da pasta.

Um arquivo vazio ou inválido impede o início, como já acontece com uma `AGENT_SECRETS_KEY` malformada. Substituí-lo poderia perder a chave que cifrou os tokens.

### 7. `.env.example` em duas partes

No topo, só a chave do provedor. Depois, o que é opcional, com `AGENT_API_KEYS` explicada como a chave dos clientes externos. A documentação deixa de depender de `openssl`: qualquer texto longo e aleatório serve, e o comando fica como sugestão.

## Risks / Trade-offs

- **PostgreSQL com disco que não persiste perde a chave a cada deploy** → aviso no log ao gerar, canal em `error` com a orientação, e `AGENT_SECRETS_KEY` recomendada nas páginas de deploy.
- **Backup do diretório de dados leva a chave e os tokens cifrados** → dito na documentação, com a opção de usar a variável.
- **Definir uma `AGENT_SECRETS_KEY` nova depois de já ter canais deixa os tokens ilegíveis** → a documentação manda copiar o valor de `secrets.key`.
- **IDE que roda o backend a partir da raiz grava em `data/`, e o servidor de desenvolvimento procura em `backend/data/`** → documentar `AGENT_PLAYGROUND_KEY_FILE` ou `AGENT_API_KEY` para esse caso.
- **O playground funciona sem nenhuma configuração, inclusive se for exposto** → já era assim com a chave definida. O aviso sobre `FRONTEND_USER` e `FRONTEND_PASSWORD` continua no início rápido e no deploy.

## Migration Plan

Atualizar e rodar `docker compose up --build`. Quem tem as variáveis no `.env` não muda nada. O volume novo é criado sozinho. Para voltar à versão anterior, definir `AGENT_API_KEYS` e `AGENT_API_KEY` com o mesmo valor e, se houver canais, `AGENT_SECRETS_KEY` com o conteúdo de `secrets.key`.
