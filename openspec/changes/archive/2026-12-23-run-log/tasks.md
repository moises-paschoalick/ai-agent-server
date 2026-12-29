## 1. Backend

- [x] 1.1 `RunSteps`: monta os passos de uma run a partir das mensagens da thread, dos eventos `llm_call` e `tool_call` da auditoria e das execuções de fluxo, com o corte de 16 000 caracteres (design D2, D3). Verificar com testes de unidade: rodada com tools, resposta, tool do cliente aguardando, fluxo, resultado longo, auditoria vazia
- [x] 1.2 Rota `GET /v1/threads/{thread_id}/runs/{run_id}/steps` em `RunsController`, com `order` e 404 para run ou thread inexistente. Verificar com um teste de API que roda uma run com tool e lê os passos

## 2. Frontend

- [x] 2.1 Tipos e `apiService.listRunSteps`, com teste Vitest da URL e do `order`
- [x] 2.2 `RunLog` expandido na linha da mensagem: resumo (modelo, duração, tokens), chamadas ao modelo, tools com tipo, duração, estado, argumentos e resultado, passos dos nós de um fluxo com entrada e saída, atualização quando o status da run muda. Verificar com `npm run typecheck`, `npm test` e no navegador

## 3. Documentação e verificação

- [x] 3.1 Coleção da API (`generate.py`) e guia de canais com o log. Verificar que o OpenAPI resolve
- [x] 3.2 Testes do backend da change, `npm test`, `npm run typecheck`, `npm run build`, `openspec validate run-log --strict`
