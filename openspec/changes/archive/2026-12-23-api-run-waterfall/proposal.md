# Proposal

## Why

A seção **Calls** de uma run da API mostra o que o programa fez, mas cada chamada é uma linha de texto. Quando uma integração está lenta, não dá para ver de onde veio a demora: o modelo levou para começar a responder, a tool demorou, o programa levou para enviar o resultado da tool ou consulta a run devagar. Os tempos já estão na auditoria (`api_call`, `llm_call` com `ttft_ms`, `tool_call`), mas em lugares separados e sem um eixo comum.

## What Changes

- **Nova rota:** `GET /api-runs/{run_id}/timeline`, com a chave. Devolve, num eixo de tempo em milissegundos:
  - as chamadas do programa (as mesmas de `/calls`);
  - o que o servidor fez na run: cada chamada ao modelo, com início, tempo até o primeiro token, duração, tokens e resultado; cada tool, com tipo, início e duração.
  - Numa tool do cliente, a duração é o tempo que o programa levou para enviar o resultado; enquanto ele não envia, a tool vem como aguardando.
- **Na tela:** a seção **Calls** da run aberta em Channels › **API** vira uma cascata:
  - o programa e o servidor numa sequência só, por hora de início, cada linha marcada com o lado, e uma barra por item no mesmo eixo;
  - um grupo de consultas como uma faixa do primeiro ao último `GET`;
  - a chamada ao modelo dividida em "até o primeiro token" e "resposta";
  - a tool do cliente marcada como espera do programa;
  - colunas fixas de hora, método, rota, status e duração, e os números ao passar o mouse.
- `GET /api-runs/{run_id}/calls` continua igual.
- **TTFT em toda chamada:** a auditoria passa a medir o tempo até o primeiro pedaço também quando ninguém recebe o streaming (as runs do `/v1`, o `/chat` sem `stream`). Antes, nesses casos, `ttft_ms` saía igual à latência, e a cascata não teria o que dividir. A resposta do `/chat` (`metadata.ttft_ms`) não muda.

**Fora do escopo:**
- As chamadas sem run de uma thread inteira (a visão por thread, junto do **Thread History**), que fica no backlog.
- O resto do visual de Channels (copiar a resposta, markdown da resposta, barra de ações, textos do log), que vai numa change própria.
- Runs do playground e dos canais, que não têm chamadas de programa.

## Capabilities

### New Capabilities

### Modified Capabilities

- `api-run-calls`: a rota da linha do tempo de uma run, com o lado do servidor.
- `web-frontend`: a seção **Calls** como cascata.
- `audit-log`: o `ttft_ms` medido também sem ouvinte do streaming.

## Impact

- **Backend:** `ApiRunsController` ganha a rota. Ela lê da auditoria os `api_call` da run (com a janela de `/calls`) e os `llm_call` e `tool_call` dela, e calcula os inícios e a espera das tools do cliente. Nenhum dado novo é gravado e nenhuma tabela muda; o `AgentRunner` marca o primeiro pedaço em toda chamada, e não só com um ouvinte.
- **Frontend:** `apiService.getApiRunTimeline`, os tipos, uma função pura que põe os itens no eixo, e a seção **Calls** desenhada como cascata. A atualização continua a mesma.
- **Docs:** coleção da API (`generate.py`), guias de canais (en e pt-BR) e CHANGELOG.
