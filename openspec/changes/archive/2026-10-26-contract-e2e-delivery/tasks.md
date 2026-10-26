# Tasks

## 1. Contrato do /v1

- [x] 1.1 Criar o `ContractValidator` (test support) com os marcadores do design D1 (tipos, uniões, `const:`, `id:`, `call-id`, `json-string`, `map`, `any`, sub-objetos e arrays), juntando todos os erros com o caminho do campo; verificar com um teste unitário que cobre campo faltando, campo extra, tipo errado, `null` não permitido, id com prefixo ou tamanho errado e `arguments` como objeto
- [x] 1.2 Escrever as fixtures em `src/test/resources/contract/` a partir dos objetos oficiais da OpenAI (v2): `assistant`, `assistant-deleted`, `thread`, `thread-deleted`, `message`, `run-queued`, `run-requires_action`, `run-completed`, `run-failed`, `run-incomplete`, `run-cancelled`, `run-expired`, `list` e `error`; verificar com o validador que cada fixture é bem formada (só marcadores conhecidos)
- [x] 1.3 Adicionar os campos neutros às views (design D3: `tool_resources`, campos de status da mensagem, `max_*_tokens`, `truncation_strategy`, `response_format`) e ajustar os testes existentes do `/v1`; verificar com testes dos novos cenários das specs `v1-assistants`, `v1-threads-messages` e `v1-runs`
- [x] 1.4 Criar o `ContractTest` (design D2) produzindo cada objeto e cada status de run pelo fluxo real com o modelo stub e o relógio mutável, validando todas as respostas e listas contra as fixtures; verificar com `./gradlew test` offline e sem `.env`

## 2. Container e CI

- [x] 2.1 Adicionar `server.port=${PORT:8080}`; verificar com um teste de contexto com `PORT` definido (porta 5123 respondendo `/health`) e outro sem `PORT` (8080 como padrão)
- [x] 2.2 Criar o `Dockerfile` multi-stage e o `.dockerignore` (design D4); verificar com `docker build`, que a imagem roda como usuário não-root, que `/health` responde com só variáveis de ambiente, que o healthcheck fica `healthy` e que `.env`, `data/` e `build/` não estão na imagem
- [x] 2.3 Criar o `docker-compose.yml` (porta 8080, `.env` opcional, volume nomeado para `/app/data`); verificar subindo o compose, criando um assistant, reiniciando o container e encontrando o assistant na lista
- [ ] 2.4 Criar `.github/workflows/ci.yml` (design D8); verificar a sintaxe localmente (`actionlint` ou parse do YAML) e confirmar a execução verde no primeiro push da branch

## 3. E2E com Node-RED

- [x] 3.1 Criar o mock `e2e/mock-llm/server.mjs` (design D6); verificar com `curl` contra o container que a pergunta de pedido gera `get_order_status` com o id, a de tempo gera `get_weather`, o resultado de tool gera texto com o conteúdo e o formato segue chat completions
- [x] 3.2 Criar os assistants fictícios `e2e/assistants/{orders-support,weather}.json` e o `e2e/scripts/setup.mjs`; verificar que o setup cadastra os dois no backend do compose e grava `/shared/assistants.env` com dois ids `asst_`
- [x] 3.3 Criar os flows `e2e/node-red/{orders,weather,retry}-flow.json` com nós nativos (design D7); verificar abrindo o Node-RED do compose e disparando cada endpoint `/e2e/...` à mão, e confirmar que não há URL, chave nem `asst_` fixos nos JSONs
- [x] 3.4 Criar o `e2e/scripts/run.mjs` e o `docker-compose.e2e.yml` com os serviços e a ordem por healthchecks (design D5); verificar que `docker compose -f docker-compose.e2e.yml up --build --exit-code-from e2e-runner` termina com 0 e que, alterando a resposta esperada de um cenário, termina com código diferente de 0 nomeando o cenário
- [x] 3.5 Escrever o `e2e/README.md` (o que cada flow faz, como rodar, como apontar os flows para a OpenAI trocando só as variáveis); verificar seguindo os passos do README do zero

## 4. Documentação

- [x] 4.1 Atualizar o README:
  - guia de migração em 4 passos (CA-01);
  - diferenças conhecidas em relação à OpenAI (streaming, run steps, `tool_choice`, campos neutros, estado em memória);
  - provedores suportados;
  - instância única (RNF-14);
  - Docker, compose e Railway (volume, `PORT`, variáveis);
  - E2E e badge do CI.

  Verificar os comandos do README contra o container.
- [x] 4.2 Criar `e2e/smoke-providers.sh` (design D9) e o roteiro do smoke multi-provedor no README; verificar rodando com o provedor OpenAI e registrar, no checklist, os provedores que ficaram sem chave para o CA-12
- [x] 4.3 Registrar Q-4 e Q-5 no master spec, atualizar a feature 009 e o `check-list.md` (CA-01, CA-03, CA-09, CA-12, tabela de specs); verificar que os links do checklist resolvem

## 5. Verificação integrada

- [x] 5.1 Rodar `./gradlew clean test` offline e sem `.env`, `openspec validate contract-e2e-delivery --strict` e o E2E completo do zero (`docker compose ... down -v` antes); os três devem passar
- [x] 5.2 Smoke real: subir a imagem com a chave da OpenAI e rodar o ciclo C1–C8 do README contra o container na porta 8080, sem tocar no app do usuário se estiver rodando (usar outra porta do host se 8080 estiver ocupada)

## Workflow follow-up

- Arquivar com `/opsx:archive`, criando `openspec/specs/{api-contract,delivery,e2e-node-red}` e atualizando `v1-assistants`, `v1-threads-messages` e `v1-runs`.
- Fechar o CA-12 quando houver chaves da Anthropic e do Gemini.
