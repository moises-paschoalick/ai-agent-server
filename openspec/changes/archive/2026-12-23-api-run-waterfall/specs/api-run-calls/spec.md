## ADDED Requirements

### Requirement: Linha do tempo de uma run
`GET /api-runs/{run_id}/timeline`, com a chave, SHALL devolver num eixo comum, em milissegundos, as chamadas do programa da run (as mesmas de `/calls`) e o que o servidor fez nela: cada chamada ao modelo, com início, tempo até o primeiro token, duração, modelo, tokens e resultado, e cada tool, com nome, tipo, início e duração. Os itens vêm mais antigo primeiro. Uma run que não é da API, ou inexistente, responde 404; sem a chave, 401.

#### Scenario: Run com uma tool do servidor
- **WHEN** uma run da API chamou o modelo, executou uma tool `system` e chamou o modelo de novo
- **THEN** a linha do tempo traz as duas chamadas ao modelo e a tool, com o início de cada uma antes do seu fim, e a tool começa depois do fim da primeira chamada ao modelo

#### Scenario: Tempo até o primeiro token
- **WHEN** uma chamada ao modelo durou 2,5 s e o primeiro pedaço da resposta chegou em 0,8 s
- **THEN** o item da chamada traz duração 2 500 ms e tempo até o primeiro token 800 ms

#### Scenario: Run do playground
- **WHEN** a linha do tempo é pedida para uma run do playground
- **THEN** a resposta é 404

### Requirement: Espera da tool do cliente
Na linha do tempo, uma tool do cliente SHALL ter como duração o tempo entre o pedido da tool pelo modelo e o envio do resultado pelo programa (`submit_tool_outputs` ou `/tools/result`). Enquanto o programa não envia, a tool SHALL vir marcada como aguardando, sem duração.

#### Scenario: Programa que demorou para enviar
- **WHEN** o modelo pediu uma tool do cliente e o programa enviou o resultado 3 s depois
- **THEN** o item da tool traz o tipo `client` e duração de cerca de 3 000 ms

#### Scenario: Programa que ainda não enviou
- **WHEN** a run está em `requires_action` e o programa não enviou o resultado
- **THEN** o item da tool vem como aguardando, sem duração
