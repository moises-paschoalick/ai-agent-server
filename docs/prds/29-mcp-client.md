# 29. Servidores MCP no assistant

- **Mudança:** [`mcp-client`](../../openspec/changes/archive/2026-12-29-mcp-client/proposal.md) (etapa 1). Onde este texto e a spec diferem, vale a spec
- **Origem:** conversa de 23/12/2026 sobre ligar o assistant a Exa, Notion, Gmail, Drive, Grafana e Kubernetes; o MCP já aparecia como ideia no [item 08](08-revision-adjusts-version-01.md)
- **Depende de:** nenhuma para começar. Antes de ligar o MCP a um canal aberto, os itens 1 e 2 do [33](33-usage-limits.md); antes de entregar uma chave da API a terceiros, o [32](32-admin-keys.md); antes de usar dados de cliente num canal, o [30](30-contact-identity.md)

## História

Como quem configura um assistant, quero ligar servidores MCP a ele e escolher quais tools de cada um o modelo pode chamar, para ele buscar na web, ler a base de conhecimento ou consultar o monitoramento sem que eu escreva uma integração para cada serviço.

## Problema

- Cada serviço novo pede hoje um fluxo com nós HTTP ou uma tool do cliente, executada por fora. Muitos serviços já publicam as próprias tools por MCP.
- O assistant só aceita tools `type: "function"`, e o servidor não tem cliente MCP.

## Como fica

O Agent Server é o **cliente** MCP. As tools dos servidores ativos no assistant entram na mesma lista que o modelo já recebe, ao lado das tools do cliente, de sistema, internas e de fluxo. O servidor executa a chamada, e a run não passa por `requires_action`.

```
assistant ── servidores MCP ativos e tools marcadas
    │
    ▼
run: tools do cliente + sistema + internas + fluxos + MCP ──► modelo
    ▲                                                          │ pede exa__web_search_exa
    └── resultado ◄── servidor MCP ◄── Agent Server ◄──────────┘
```

## Andamento

- [x] Ideia registrada
- [x] Proposta, specs, design e tasks da etapa 1 (2026-12-28)
- [x] Implementação da etapa 1 (2026-12-28), com o teste real no Exa
- [ ] Conferência dos itens abaixo
- [x] Arquivamento da etapa 1 (2026-12-29)

## Itens do PRD

### 1. Conexão MCP

- [ ] Um tipo de conexão `mcp`, ao lado de `http` e `postgres`: nome, URL e autenticação
- [ ] Transporte **Streamable HTTP**. O HTTP+SSE antigo, com dois endpoints, está obsoleto na especificação do MCP e fica de fora
- [ ] Autenticação **None**, **Bearer token** e **Header with a key**, que as conexões HTTP já têm; o segredo é cifrado e nunca volta para a tela
- [ ] Atalhos que preenchem a URL e a autenticação: **Exa**, **Notion** e **Custom**
- [ ] Uma chave na URL (`?exaApiKey=…`, `?api_key=…`) é recusada, com a indicação de usar o header: a URL aparece em logs
- [ ] **Test connection** conecta, lista as tools e mostra quantas achou, ou um erro claro: endereço, credencial recusada, tempo esgotado ou servidor que não fala Streamable HTTP
- [ ] Remover uma conexão em uso é recusado e mostra os assistants e os fluxos que a usam

### 2. MCP no assistant

- [ ] Seção **MCP servers** no editor do assistant: escolher a conexão e marcar as tools
- [ ] Todas as tools começam **desmarcadas**, e uma tool que o servidor publica depois também
- [ ] A tool que não se declara só de leitura recebe a etiqueta **Writes data**. A declaração vem do próprio servidor MCP, então serve de aviso, e não de proteção
- [ ] Contador das tools MCP oferecidas ao modelo, com aviso acima de 20: a lista gasta tokens em toda chamada e confunde a escolha
- [ ] Uma tool marcada que sumiu do servidor aparece como indisponível, e não some da configuração
- [ ] Aviso ao marcar uma tool **Writes data** num assistant ligado a um canal

### 3. Formato no `/v1/assistants`

- [ ] Um tipo `mcp` na lista `tools`, com nomes parecidos com os da Responses API da OpenAI:

  ```json
  {
    "type": "mcp",
    "server_label": "exa",
    "connection_id": "conn_123",
    "allowed_tools": ["web_search_exa"]
  }
  ```

- [ ] `server_label` único no assistant; `connection_id` precisa existir e ser do tipo `mcp`; `allowed_tools` vazio não oferece nada
- [ ] URL e credencial nunca entram nem saem por essa rota
- [ ] O campo `tools` de uma run só pode **reduzir** o que o assistant já declara: uma chave de cliente não liga um MCP que o assistant não tem

### 4. Execução na run

- [ ] O modelo vê a tool como `server_label__tool`, o que evita o conflito com as outras. O nome precisa caber nos 64 caracteres já aceitos, e o editor recusa o que passar disso
- [ ] Uma tool só roda se estiver em `allowed_tools`, conferido **também na hora da chamada**, e não só ao montar a lista
- [ ] Servidor MCP fora do ar: a run segue sem aquelas tools, com o aviso no log
- [ ] Falha durante a chamada: o modelo recebe um erro curto e pode responder sem a tool; o detalhe vai só para o log, sem segredos
- [ ] A chamada **não é repetida** sozinha: depois de um tempo esgotado, não dá para saber se o efeito aconteceu
- [ ] Tempo limite por chamada, e resultado cortado acima de um tamanho, com a marca de cortado
- [ ] **Stop** interrompe a espera pelo MCP
- [ ] A lista de tools de cada servidor fica em cache; não é consultada a cada mensagem
- [ ] Vale igual no playground, no `/chat`, no `/v1` e nos canais

### 5. Log e auditoria

- [ ] No log da run, a tool aparece com o tipo `mcp`, o servidor, os argumentos, o resultado, a duração e o erro
- [ ] Na auditoria, o servidor, a tool, a duração e o status, sem argumentos nem resultado, como nas outras tools

### 6. Rede

- [ ] Endereços internos bloqueados por padrão, com as regras do nó HTTP (`AddressGuard`), conferidas **depois** da resolução do DNS e a cada redirecionamento
- [ ] `AGENT_MCP_ALLOWED_HOSTS` libera hosts da rede interna, como um Grafana ou um MCP próprio na mesma rede, e só para eles aceita `http://`
- [ ] `AGENT_MCP_ENABLED=false` desliga tudo: nenhuma tool MCP é oferecida

### 7. Documentação

- [ ] `docs/guide/mcp.md` e `docs/guide/mcp.pt-BR.md`: criar a conexão, marcar as tools, os cuidados de segurança e exemplos com Exa e Notion
- [ ] As diferenças para a OpenAI em `docs/guide/assistants-api*.md`, o OpenAPI, a coleção e o guia de configuração

## Etapas

| Etapa | Entrega |
| --- | --- |
| **1** | Conexão, execução na run, log e editor, conferidos com o **Exa**, que só lê e funciona sem chave |
| **2** | **Notion** com token de MCP; Grafana e Kubernetes na rede interna, em modo só de leitura |
| **3** | **OAuth**, para Gmail e Drive: login pela tela, callback, renovação do token e **Reconnect** quando o acesso expira. Merece uma mudança própria |

O nó MCP do editor de fluxos está no [item 31](31-mcp-flow-node.md).

## Já existe

- `FlowConnection`, com `NONE`, `BEARER`, `BASIC` e `HEADER`, o segredo cifrado e as rotas `/flow-connections`.
- `AgentRunner`, que junta as tools de cada origem e executa as do servidor, uma depois da outra.
- `AssistantToolPolicy`, que decide o que cada execução pode usar, e `FlowToolSelection`, que é o modelo para uma `McpToolSelection`.
- `AddressGuard` e `GuardedDnsResolver`, contra chamadas a endereços internos.
- `AssistantService.parseTools`, que hoje recusa qualquer tipo que não seja `function`.

## Notas para o design

- **Biblioteca:** o módulo `langchain4j-mcp`. O `listTools()` devolve `ToolSpecification`, o tipo que o `AgentRunner` já usa. O SDK oficial de Java exigiria um adaptador. Confirmar no primeiro build que o BOM 1.25.0 traz o módulo.
- **Isolar a biblioteca** numa classe só (`McpToolExecutor`), para poder trocá-la sem mexer no motor.
- **Proteção de rede:** o transporte da biblioteca usa o próprio cliente HTTP, que não passa pelo `GuardedDnsResolver`. É preciso entregar a ele um cliente com a mesma proteção; conferir só a URL antes não basta, porque o DNS pode mudar entre a conferência e a conexão.
- **Conexões e fluxos:** `/flow-connections` responde 404 com `AGENT_FLOWS_ENABLED=false`. O MCP não pode depender dos fluxos ligados.
- **Modelos sem tools:** o GPT-5.6 e o GPT-6 ficam sem MCP até o [item 18](18-openai-responses-api.md).

## Testado: os SDKs da OpenAI leem o tipo `mcp`

Em 23/12/2026, contra um servidor falso, com um assistant que tinha uma `function` e uma tool `mcp`:

| SDK | Versões | Ler, listar e ler a run | Regravar as tools lidas |
| --- | --- | --- | --- |
| Python | 1.40.0, 1.99.9 e 3.74.1 | sem erro | os campos voltam iguais |
| Node | 7.82.1 | sem erro | os campos voltam iguais |

Uma ressalva no Python: o objeto vem com a classe `CodeInterpreterTool`, porque o SDK não conhece o tipo, embora `tool.type` seja `mcp`. Um programa deve olhar o `type`, e não a classe. Vale citar isso no guia. Outros clientes, como os nós do n8n e do Node-RED, não foram testados.

## Cuidados

- **O resultado de uma tool é texto de terceiros.** Uma página da web ou um documento pode trazer instruções para o modelo. Não ligar, no mesmo assistant, uma tool que lê conteúdo aberto e outra que envia ou apaga.
- **A conta é a de quem conectou.** Todos que falam com o assistant usam o acesso dela. Num canal público, um MCP de e-mail ou de CRM exporia os dados a qualquer visitante.
- **A descrição da tool também vem do servidor** e entra no contexto do modelo. Conectar só servidores de origem conhecida.
- Credenciais com o menor acesso possível, de preferência só de leitura.

## Fora do escopo

- Ser **servidor** MCP, publicando os assistants ou os fluxos como tools.
- STDIO: exigiria executar processos dentro do servidor.
- `resources`, `prompts` e outras partes do protocolo além das tools.
- Aprovação humana antes de cada chamada.

## Decisões em aberto

- [ ] O MCP fica aberto ou entra no plano premium? O item 08 cita como premium. Sugestão: o cliente MCP aberto, e o premium fica para login, papéis de acesso e auditoria
- [ ] Generalizar `/flow-connections` para `/connections`, ou criar uma rota só para MCP? Sugestão: generalizar e manter a rota atual como sinônimo
- [ ] O que fazer quando a descrição ou o schema de uma tool marcada muda no servidor: seguir, avisar ou suspender até a revisão? Sugestão: avisar nas de leitura e suspender nas que alteram dados
- [ ] Tempo e tamanho padrão. Sugestão: 30 segundos e 64 KB por chamada

## Como conferir

- [ ] Com o Exa sem chave e `web_search_exa` marcada, "quais as notícias de hoje sobre o Pix?" chama a tool e responde com as fontes, no playground e no Telegram
- [ ] Com `web_fetch_exa` desmarcada, o modelo não a recebe, e uma chamada forçada a ela é recusada
- [ ] Dois servidores com uma tool de mesmo nome funcionam no mesmo assistant
- [ ] Com o servidor MCP desligado, o assistant ainda responde, e o log mostra o aviso
- [ ] **Stop** durante uma chamada lenta termina a run em até 2 segundos
- [ ] Uma URL para `127.0.0.1`, `169.254.169.254` ou um nome que resolve para um IP privado é recusada; com o host em `AGENT_MCP_ALLOWED_HOSTS`, funciona
- [ ] O token não aparece na API, no log do servidor, no log da run nem na auditoria
- [ ] Uma run do `/v1` que pede um MCP fora do assistant é recusada
- [ ] Um assistant sem MCP continua igual, inclusive na resposta do `/v1/assistants`
