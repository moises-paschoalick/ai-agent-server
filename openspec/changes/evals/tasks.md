# Tasks

## 1. Conjuntos

- [ ] 1.1 `EvalStore` em memória e PostgreSQL com a migração `V9` (design D5). Verificar com o mesmo contrato de testes nos dois e com a migração sobre um banco já em uso
- [ ] 1.2 Rotas de conjuntos e perguntas, com os limites. Verificar com testes de API dos cenários de "Conjunto de perguntas"

## 2. Execução

- [ ] 2.1 Origem `eval` e número de trechos por run no `RunService` (D1 e D2). Verificar que a run não aparece em Channels nem no histórico do chat e que as runs do `/v1` não mudam
- [ ] 2.2 Início da avaliação: cópia da configuração, limites, modelos inválidos e `allow_flows`. Verificar com os cenários de "Início de uma avaliação", "Configuração congelada" e "Fluxos só com autorização"
- [ ] 2.3 Fila com 3 casos por vez, configurações intercaladas, cancelamento, `client_tool` e `interrupted` ao iniciar (D6 e D7). Verificar com modelo falso, incluindo falha de um caso, limite do provedor e reinício
- [ ] 2.4 Remoção da avaliação com as threads. Verificar com os cenários de "Remoção"

## 3. Notas

- [ ] 3.1 Trechos entregues ao modelo em estrutura própria e nota da busca, com recall e MRR (D3). Verificar posição, várias buscas, sem busca, passagem com quebras de linha diferentes e pergunta sem passagem
- [ ] 3.2 Avaliador com saída em JSON, nova tentativa e `not_graded` (D4), e `AGENT_EVAL_JUDGE_MODEL`. Verificar com modelo falso os cenários de "Nota da resposta" e "Modelo avaliador"; documentar a variável em `docs/guide/configuration.md` (EN e PT)
- [ ] 3.3 Medir o avaliador com 30 respostas de nota conhecida (certas, parciais, erradas e inventadas) e um provedor real. Registrar no design a concordância; abaixo de 90%, parar e rever o texto do avaliador ou o modelo
- [ ] 3.4 Nota corrigida e nova avaliação dos `not_graded`. Verificar que o resumo muda e que a nota do avaliador continua guardada
- [ ] 3.5 Custo e tempo por caso, com o avaliador separado e auditado. Verificar com o contrato da auditoria e com `GET /usage/costs`

## 4. Resultado e comparação

- [ ] 4.1 Resumo por configuração e lista de casos com filtros. Verificar com testes de API, incluindo avaliação cancelada e custo incompleto
- [ ] 4.2 Comparação de duas configurações. Verificar com os cenários de "Comparação de avaliações" e com bases que mudaram entre as duas
- [ ] 4.3 Rotas em `docs/collection/generate.py` e coleção regenerada. Verificar que os `$ref` do `openapi.yaml` resolvem

## 5. Painel

- [ ] 5.1 Tela Evals com conjuntos, perguntas e JSON colado. Verificar com Vitest e no navegador
- [ ] 5.2 Início com número de casos, aviso de custo e confirmação dos fluxos. Verificar no navegador os cenários de "Início da avaliação no painel"
- [ ] 5.3 Andamento, resultado por configuração, casos, log da run e correção da nota. Verificar no navegador os cenários de "Resultado da avaliação no painel"
- [ ] 5.4 Comparação de duas configurações. Verificar no navegador

## 6. Documentação e verificação integrada

- [ ] 6.1 Guia `docs/guide/evals.md` (EN e PT), feature e README. Verificar os comandos e os links internos
- [ ] 6.2 Rodar `openspec validate evals --strict`, `./gradlew test` em `backend` e `npm test`, `npm run typecheck` e `npm run build` em `frontend`; tudo deve passar
- [ ] 6.3 Teste real: um conjunto sobre a documentação do projeto, dois modelos e 3 repetições, com as notas conferidas por uma pessoa

## Workflow follow-up

- Arquivar a change depois da revisão e do teste real.
