# Design

## Context

A motivação está em `proposal.md`. O que define a solução:

- **Duas imagens com nginx.** A do front (`frontend/Dockerfile`, base `nginx:1.27-alpine`) encontra o backend por nome. A única (`Dockerfile` da raiz) usa `127.0.0.1`, então não tem o problema de DNS, só o de CRLF.
- **`.gitattributes`** só fixa LF em `backend/gradlew`. Os outros scripts e templates seguem a configuração do Git de cada máquina.
- **A mesma imagem do front** roda no Compose, com DNS em `127.0.0.11`, e na Railway, com DNS em IPv6.

Testes feitos com `nginx:1.27-alpine` e um backend simulado, em containers temporários:

| Situação | Configuração atual | Configuração proposta |
|---|---|---|
| Backend recriado com outro IP | 502 em todas as chamadas | 200 depois de 7 s |
| Backend parado | 502 | 502, sem espera |
| Caminhos com espaço, acento, `%2F`, `//` e query string | referência | idêntico |
| Corpo de 28 MB | aceito | aceito |
| Resposta em streaming | não medida | primeiro pedaço na hora, o resto 2 s depois |
| `BACKEND_URL` com `localhost` | não medida | funciona |
| `15-basic-auth.sh` em CRLF | não medida | o container sai com código 127 (`not found`); a correção vem da decisão 3 |

## Goals / Non-Goals

**Goals:**
- Uma só imagem do front, sem configuração de DNS por plataforma.
- Nenhuma mudança no que o backend recebe pelo proxy.

**Non-Goals:**
- Balancear entre várias instâncias do backend ou repetir chamadas que falharam.
- Mudar o proxy de desenvolvimento (Vite) ou o da imagem única.

## Decisions

### 1. Endereço do backend em variável, com `resolver`

Com o endereço em uma variável, o nginx consulta o DNS durante o uso, e `valid=5s` limita por quanto tempo reaproveita a resposta. Como o nginx deixa de trocar o prefixo da location nesse modo, um `rewrite ^/api/(.*)$ /$1 break` tira o `/api`. O `rewrite` mantém a query string.

Alternativas:
- **`upstream` com `server ... resolve`:** exigiria separar host, porta e esquema de `BACKEND_URL` antes de gerar a configuração.
- **Reiniciar o front junto com o backend:** só resolveria no Compose e derrubaria a página sem necessidade.

### 2. DNS lido do container

A imagem oficial do nginx já traz `15-local-resolvers.envsh`. Com `NGINX_ENTRYPOINT_LOCAL_RESOLVERS` definido, ele lê `/etc/resolv.conf`, põe os endereços IPv6 entre colchetes e exporta `NGINX_LOCAL_RESOLVERS` para o template. O `Dockerfile` do front define a variável, e quem usa a imagem não configura nada.

Alternativa: `resolver 127.0.0.11`, como no PRD. Esse endereço é o DNS interno do Docker e não existe na Railway.

### 3. LF garantido no Git e no build

- **`.gitattributes`:** `*.sh` e `*.template` com `text eol=lf`. Resolve os checkouts novos.
- **Dockerfiles:** depois de copiar, remover o `\r` do fim das linhas do script e do template. Resolve checkouts antigos e editores que gravam CRLF. Na imagem do front, também `chmod +x`, porque o nginx ignora scripts sem permissão de execução, e sem o `15-basic-auth.sh` falta o `auth.conf` que a configuração inclui. A imagem única já usa `COPY --chmod=755`, e a limpeza precisa vir antes de `USER app`.

`backend/gradlew` fica como está, porque já tem LF fixado no Git. Os `Dockerfile` não precisam de regra: o Docker aceita CRLF neles.

### 4. `BACKEND_URL` sem caminho

Com a variável, um caminho em `BACKEND_URL` substituiria o da requisição. Até uma barra no fim mandaria tudo para `/`. O backend não tem prefixo de caminho e nenhum exemplo usa um, então a regra vai para a documentação, em vez de mais código no início do container.

## Risks / Trade-offs

- **`BACKEND_URL` com barra no fim ou caminho deixa de funcionar** → regra escrita em `frontend/README.md` e nos guias de execução, em inglês e português.
- **O `resolver` não lê `/etc/hosts`**, então nomes criados com `extra_hosts` podem não ser encontrados → nenhum compose do projeto usa isso, mas o `frontend/README.md` tem um exemplo com `host.docker.internal`. No Docker Desktop, o nome deve vir do DNS (não testado aqui). No Linux, ele só existe com `--add-host`, então o exemplo passa a indicar o IP do host na rede do Docker.
- **O `resolver` não usa os domínios de busca do `resolv.conf`**, então nomes curtos no Kubernetes não funcionam → usar o nome completo. A documentação cobre Compose e Railway, onde os nomes já funcionam.
- **O DNS em IPv6 não foi testado na Railway** → conferir a configuração gerada com um `resolv.conf` só com IPv6 e, no próximo deploy, o ambiente real.

## Migration Plan

Reconstruir as imagens (`docker compose up --build`). Não há dados para migrar. Para voltar atrás, usar a imagem anterior. Em um clone antigo no Windows não é preciso fazer nada, porque o build corrige os arquivos.
