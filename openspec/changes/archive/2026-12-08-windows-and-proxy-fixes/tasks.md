# Tasks

## 1. Finais de linha

- [x] 1.1 Fixar LF em `*.sh` e `*.template` no `.gitattributes`, mantendo as regras atuais. Conferir com `git check-attr eol` nos dois scripts e nos dois templates de inicialização e com um clone temporário usando `core.autocrlf=true` que inclua a mudança: `git ls-files --eol` mostra `w/lf` neles
- [x] 1.2 No `frontend/Dockerfile`, remover o CRLF do template e do `15-basic-auth.sh` e torná-lo executável. Conferir em uma cópia temporária do projeto com os dois arquivos em CRLF e o script sem permissão de execução: a imagem inicia, a página abre e, com `FRONTEND_USER` e `FRONTEND_PASSWORD`, o acesso sem credenciais recebe 401 e com elas 200
- [x] 1.3 No `Dockerfile` da raiz, remover o CRLF do `entrypoint.sh` e do template antes de `USER app`. Conferir em uma cópia temporária com os dois arquivos em CRLF: `GET /health` responde 200, a página abre e o processo não roda como root

## 2. Proxy do front

- [x] 2.1 Definir `NGINX_ENTRYPOINT_LOCAL_RESOLVERS` no `frontend/Dockerfile` e, no `nginx.conf.template`, usar o `resolver` do container com `valid=5s`, o endereço do backend em variável e o `rewrite` que tira `/api`. Conferir que `nginx -t` aceita a configuração gerada
- [x] 2.2 Conferir com um backend simulado que ele recebe o mesmo de antes: caminhos com espaço, acento e `//`, query string, `Authorization` do proxy, corpo de 28 MB e streaming com o primeiro pedaço antes do fim
- [x] 2.3 Conferir a troca de endereço com o backend recriado em outro IP: `/api` responde 502 durante a parada e volta em até 10 segundos, sem reiniciar o front. Repetir com o front iniciado antes de o nome do backend existir
- [x] 2.4 Conferir o DNS em IPv6: iniciar a imagem com um `/etc/resolv.conf` só com um servidor IPv6. A configuração gerada tem o endereço entre colchetes, e o container continua no ar
- [x] 2.5 Documentar que `BACKEND_URL` é esquema, host e porta, sem caminho nem barra no fim, em `frontend/README.md`, `docs/guide/running.md` e `docs/guide/running.pt-BR.md`. No exemplo com `host.docker.internal` do `frontend/README.md`, indicar o IP do host para quem usa Linux e testar esse comando. Conferir que todos os exemplos de `BACKEND_URL` do repositório seguem a regra

## 3. Conferência geral

- [x] 3.1 Subir o `docker compose up --build` em um projeto Compose separado (`-p`) com portas livres, para não tocar nos dados atuais. O playground lista os modelos e as threads, e continua respondendo depois de `docker compose up -d --force-recreate backend`
- [x] 3.2 Atualizar `docs/prds/01-windows-and-proxy-fixes.md` com o que foi conferido. Rodar `openspec validate windows-and-proxy-fixes --strict` sem erros

## Workflow follow-up

- No próximo deploy na Railway com front e backend separados, conferir que o playground responde e continua respondendo depois de um novo deploy só do backend. Depende de acesso à conta.
- Conferir o build em uma máquina Windows, se houver uma disponível.
- Arquivar a mudança com `/opsx:archive`.
