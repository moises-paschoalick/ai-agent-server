# 32. Chaves de cliente e de administrador

- **Mudança:** a definir (sugestão: `admin-keys`)
- **Origem:** [item 08](08-revision-adjusts-version-01.md), 2.1, e [`docs/security.md`](../security.pt-BR.md#p4-chaves-de-cliente-e-de-admin), R7 e P4
- **Depende de:** [`clearer-env`](09-clearer-env.md), que muda como o servidor lê as chaves

## Problema

Qualquer chave de `AGENT_API_KEYS` faz tudo. A que você entrega a uma automação para conversar também lê a auditoria e os custos, lista as conversas de todos, troca o prompt global, apaga canais e cria fluxos e conexões que chamam APIs e bancos a partir do servidor.

Com o MCP ([item 29](29-mcp-client.md)), isso pesa mais: uma chave de conversa poderia ligar um assistant ao Notion ou ao Grafana da empresa e ler o que está lá.

## História

Como quem mantém o Agent Server, quero entregar a um sistema uma chave que só conversa, para que um vazamento ou um erro dele não alcance a configuração, os custos nem as conversas dos outros.

## Andamento

- [x] Ideia registrada
- [ ] Proposta, specs, design e tasks (`/opsx:propose admin-keys`)
- [ ] Implementação
- [ ] Conferência dos itens abaixo
- [ ] Arquivamento

## Itens do PRD

### 1. Dois níveis de chave

- [ ] `AGENT_ADMIN_KEYS`, com o mesmo formato e tamanho mínimo de `AGENT_API_KEYS`
- [ ] Uma chave de administrador também faz tudo o que uma de cliente faz
- [ ] A chave do playground é de administrador
- [ ] A mesma chave nas duas listas impede a subida, com uma mensagem que não mostra a chave

### 2. O que cada uma alcança

| Rotas | Cliente | Administrador |
| --- | --- | --- |
| `/v1/threads/**`, `/v1/models`, leitura de `/v1/assistants` | sim | sim |
| Escrita em `/v1/assistants` | sim, com o limite do item 3 | sim |
| `/chat`, `/tools/result`, `/media/{id}` | sim | sim |
| `POST /threads` e as rotas de **uma** thread | sim | sim |
| `GET /threads` e `GET /threads/summaries`, que listam as conversas de todos | não | sim |
| `/tools` (catálogo) e `/assistants/generate` | não | sim |
| `/channels/**`, `/flows/**`, `/flow-connections/**` | não | sim |
| `/audit/**`, `/usage/**`, `/api-runs/**`, `/playground/messages` e `/playground/api-key` | não | sim |
| `/system-prompt`, `/model`, `/providers/**`, `/ai/joke` | não | sim |

- [ ] A regra é uma lista de rotas **de cliente**; o que não está nela exige administrador. Uma rota nova nasce protegida
- [ ] Uma chave de cliente numa rota de administrador recebe **403**, com uma mensagem que diz qual tipo de chave usar; uma chave errada continua com 401

### 3. Assistants criados por um cliente

Quem migra da Assistants API cria assistants pelo SDK, então a escrita em `/v1/assistants` continua liberada. Mas as tools de fluxo e de MCP usam as credenciais **do servidor**:

- [ ] Com uma chave de cliente, criar ou editar um assistant não pode **acrescentar** uma tool de fluxo, interna ou MCP: 403, com o nome da tool
- [ ] As que um administrador já colocou continuam funcionando, e o cliente pode editar o resto do assistant sem perdê-las
- [ ] O mesmo limite vale para o campo `tools` de uma run

### 4. Transição

- [ ] Sem `AGENT_ADMIN_KEYS`, tudo continua como hoje, com um aviso no log e na tela de configurações
- [ ] Com `AGENT_ADMIN_KEYS`, as chaves de `AGENT_API_KEYS` passam a ser só de cliente
- [ ] O aviso sai nas notas da versão e no guia de configuração, com o passo a passo da troca

### 5. Auditoria

- [ ] Cada evento diz se a chave era de cliente ou de administrador
- [ ] Uma recusa por nível gera um evento, com a rota e o hash da chave

## Já existe

- `SecurityConfig`, em que toda rota pede chave, e `ApiKeyAuthFilter`, que autentica sem nenhum nível.
- `ApiKeys`, com a comparação em tempo constante e o hash de cada chave na auditoria.
- A chave do playground, que o servidor já distingue das outras.

## Limite conhecido

As chaves de cliente ainda dividem os mesmos assistants e threads: quem conhece o id de uma thread a lê. Para clientes que não podem ver os dados uns dos outros, continua valendo uma instalação separada, até o multi-tenant (item 6 do [roadmap](../features/roadmap.md)).

## Fora do escopo

- Usuários, login por SSO e papéis (item 7 do roadmap).
- Criar e revogar chaves pela tela.
- Escopos por chave, como "só este assistant".

## Decisões em aberto

- [ ] Apagar um assistant fica liberado para o cliente? O SDK da OpenAI permite. Sugestão: só os que não têm tools de servidor
- [ ] `GET /threads` quebra algum cliente atual da API síncrona? Conferir os exemplos de n8n e Node-RED antes de restringir
- [ ] A separação passa a ser obrigatória numa versão futura? Sugestão: decidir na 1.0

## Como conferir

- [ ] Com uma chave de cliente, `GET /audit/events`, `PUT /system-prompt`, `GET /threads` e `POST /flow-connections` respondem 403
- [ ] Com a mesma chave, os exemplos de Python, n8n e Node-RED funcionam sem mudança
- [ ] Um cliente não consegue acrescentar um fluxo a um assistant, mas troca as instruções de um que já tem fluxos
- [ ] Um teste percorre todas as rotas do servidor e falha se uma rota nova não estiver classificada
- [ ] Sem `AGENT_ADMIN_KEYS`, uma instalação atual sobe e funciona igual, com o aviso
- [ ] O playground funciona nos dois casos, inclusive com front e back separados
