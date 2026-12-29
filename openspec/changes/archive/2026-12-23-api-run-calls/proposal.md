# Proposal

## Why

Na aba **API** de Channels dá para ver o que cada run fez (modelo, tools), mas não o que o programa fez em volta dela: quais mensagens adicionou, quando criou a run, quanto tempo ficou consultando o status, quando mandou o resultado das tools. É isso que falta para entender uma integração que não se comporta como esperado (uma run que fica em `requires_action` porque o programa nunca enviou o resultado, mensagens que entraram na run errada, um cliente que consulta sem parar).

## What Changes

- **Chamadas do programa gravadas:** cada pedido de um programa às rotas de conversa (`/v1/threads/...`, `POST /threads`, `POST /chat`, `POST /tools/result`, parar e apagar thread) vira um evento `api_call` da auditoria, com a hora, a rota (o modelo dela, sem os valores), o status HTTP, a duração, a thread, a run e o hash da chave. Nunca o corpo, o texto das mensagens ou os resultados das tools.
- **Consultas agrupadas:** leituras seguidas da mesma rota (por exemplo, o `GET` da run que o SDK repete enquanto espera) viram um evento só, com quantas foram, a primeira e a última hora e o último status da run lido. O grupo é gravado quando o programa faz outra chamada na thread ou fica 10 s sem consultar.
- **A tela não entra:** as chamadas que a própria tela do playground faz (o log da run, o **Stop**) não são gravadas: o proxy do frontend as marca, e o backend as reconhece.
- **Nova rota:** `GET /api-runs/{run_id}/calls`, com a chave, devolve as chamadas de uma run da API, mais antiga primeiro: as da run, as que vieram antes dela na mesma thread desde a run anterior (a criação da thread, as mensagens adicionadas) e as leituras logo depois dela (a leitura da resposta).
- **Na tela:** ao abrir uma run em Channels › **API**, uma seção **Calls** acima do log mostra essa sequência, uma linha por chamada ou grupo.

**Fora do escopo:** chamadas que não são de conversa (assistants, tools, fluxos, canais), que já têm os eventos de alteração da auditoria; chamadas antigas, feitas antes desta mudança; chamadas recusadas por chave inválida (não há quem identificar).

## Capabilities

### New Capabilities

- `api-run-calls`: o registro das chamadas de programas às rotas de conversa, o agrupamento das consultas e a rota que as lista por run.

### Modified Capabilities

- `audit-log`: o tipo de evento novo `api_call`.
- `web-frontend`: a seção **Calls** na run da aba **API**.

## Impact

- **Backend:** um interceptor das rotas de conversa (depois da resposta), um agregador em memória das consultas com uma limpeza periódica e um flush no desligamento, um ponto em que o serviço informa a thread e a run criadas no pedido, e um controller para `GET /api-runs/{run_id}/calls`. A auditoria ganha o tipo, sem mudança de tabela (o `detail` já é JSON).
- **Frontend:** o proxy do nginx manda `X-Agent-Client: playground`; `services/api.ts` (`listApiRunCalls`); a seção **Calls** em `RunMessages`.
- **Docs:** guia de canais (en e pt-BR), configuração (o tipo na auditoria) e a coleção da API.
- **Volume:** um programa típico gera de 4 a 8 eventos por run com o agrupamento; com `AGENT_STORE=memory` eles dividem os 1.000 eventos guardados em memória com os outros tipos.
