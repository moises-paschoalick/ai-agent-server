# Design

## Context

- **Onde a chave do playground é lida hoje,** via `AGENT_API_KEY`:
  - no backend (`agent.api-key`, no `ApiKeys`), que usa a variável ou gera o `playground.key`;
  - no Vite (`playgroundKey.ts`);
  - no front em container (`10-playground-key.envsh`, que exporta para o template do nginx);
  - na imagem única (`entrypoint.sh`, que gera a chave, a acrescenta a `AGENT_API_KEYS` e a passa ao backend);
  - no compose, que a repassa aos dois serviços.
- **Volumes na Railway:** um volume só pode ser montado em um serviço. Por isso, front e backend em serviços separados nunca compartilham o arquivo da chave: o front precisa receber a chave por variável.
- **Backend em produção:** pode subir sozinho, sem nenhum playground.

## Goals / Non-Goals

**Goals:**
- O backend aceita só as chaves que alguém definiu ou que um playground do mesmo ambiente realmente usa.
- Zero configuração local e no compose, como na `zero-config-secrets`.
- Nomes que digam o que cada variável é.
- `.env.example` curto, com o resto no guia.

**Non-Goals:**
- Aceitar o nome antigo.
- Descobrir automaticamente se existe um front: o padrão vem da forma de rodar.

## Decisions

- **O backend não aceita chave por variável de playground.** As chaves aceitas são `AGENT_API_KEYS` e, com a geração ligada, a do arquivo. Num deploy separado, a chave do front é uma entrada comum da lista.
  - Alternativa descartada: o front ler `AGENT_API_KEYS` e escolher uma. O container do front passaria a ter as chaves de todos os programas.
- **`AGENT_PLAYGROUND_KEY` no backend só como rótulo** (decidido na implementação). Desde que a change foi escrita, o backend usa a chave do playground para saber que a chamada veio da tela: a origem das runs do `/chat` (**Channels** › **Playground** ou **API**) e o `GET /playground/api-key` do Settings. Sem saber qual entrada da lista é a do front, a imagem única e o deploy separado perderiam as duas coisas.
  - Com a variável definida e presente em `AGENT_API_KEYS`, ela marca a chave do playground. Fora da lista, é ignorada com aviso, sem o valor. A variável nunca acrescenta uma chave aceita.
  - Num deploy separado, o mesmo valor vai em `AGENT_PLAYGROUND_KEY` nos dois serviços e na lista do backend.
  - Alternativa descartada: seguir sem o rótulo. As runs da tela apareceriam como da API e o Settings responderia 404.
- **`AGENT_PLAYGROUND_KEY_GENERATE` com padrão pela forma de rodar.**
  - `application.properties`: `agent.playground-key.generate=${AGENT_PLAYGROUND_KEY_GENERATE:true}`.
  - `backend/Dockerfile` e o `Dockerfile` da raiz: `ENV AGENT_PLAYGROUND_KEY_GENERATE=false`.
  - O compose define `true` no backend.
  - Assim, só o padrão de dentro do container muda: é onde o backend costuma rodar em produção.
  - Alternativa descartada: ligada em todo lugar, com a documentação mandando desligar em produção. Depende de alguém lembrar, e o esquecimento deixa uma chave a mais aceita.
  - Alternativa descartada: sem variável. Deixa a chave a mais aceita em todo backend de produção.
- **Arquivo antigo com a geração desligada:** é ignorado, não apagado. O log avisa uma vez, na subida, sem o valor. Apagar arquivos do usuário não é papel do servidor.
- **Imagem única:**
  - o `entrypoint.sh` continua gerando a chave na memória e acrescentando-a a `AGENT_API_KEYS`;
  - exporta a mesma chave como `AGENT_PLAYGROUND_KEY`, o rótulo, no lugar de `AGENT_API_KEY`;
  - o nginx recebe a chave pelo template, com o nome novo.
  - Com `GENERATE=false`, o backend não cria `/data/playground.key`.
- **Compose:**
  - o front recebe `AGENT_PLAYGROUND_KEY: ""` explicitamente, para usar sempre o arquivo do volume. Uma chave no `.env` ou no shell não chega ao front, porque o backend a recusaria se não estivesse na lista.
  - o backend recebe `AGENT_PLAYGROUND_KEY_GENERATE: "true"`.
- **Avisos do nome antigo:**
  - o backend lê `AGENT_API_KEY` só para avisar;
  - o `10-playground-key.envsh` faz o mesmo;
  - nenhum dos dois imprime o valor.
- **`API_KEY` nos exemplos de cliente.** É o nome do `smoke-providers.sh`, é curto e não se parece com nenhuma variável do servidor.
- **`.env.example` com 7 variáveis além dos provedores.** É o conjunto que muda entre local e produção. O cabeçalho aponta para `docs/guide/configuration.md`, que ganha a seção "Keys".

## Risks / Trade-offs

- **Deploy separado sem a migração:** o front envia uma chave que o backend não aceita, e `/api` responde 401 até a chave entrar em `AGENT_API_KEYS`. Os avisos nos dois logs indicam a causa. Os programas clientes não são afetados.
- **Imagem do backend com um front próprio que lê o arquivo,** montando um volume como o compose: precisa de `AGENT_PLAYGROUND_KEY_GENERATE=true`. O guia cita o caso.
- **Reaproveitar a chave de um programa no front** mistura os dois na auditoria e faz a revogação de um derrubar o outro. O guia manda criar uma chave só para o playground.
