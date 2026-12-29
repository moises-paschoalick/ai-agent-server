# Design

## Context

Motivação em `proposal.md`. O que já existe:

- `AgentRunner` junta as tools de cada origem num `RunConfig` e executa as do servidor uma por vez, na ordem pedida.
- `AssistantToolPolicy` decide o que cada execução pode usar. `FileSearch` mostra como guardar no assistant um tipo de tool que não é `function`.
- `AddressGuard` e `GuardedDnsResolver` bloqueiam endereços internos no nó HTTP, sobre o Apache HttpClient 5.
- `SecretCipher` cifra um segredo preso ao id do registro.

Conferido em 2026-12-28:

| Ponto | Resultado |
| --- | --- |
| `langchain4j-mcp` no BOM 1.25.0 | existe, como `1.25.0-beta35` |
| Cliente HTTP próprio no transporte | aceito (`httpClientBuilder`), e há um módulo para o Apache |
| Interrupção de uma chamada | cancelar o futuro avisa o servidor MCP |
| Exa (`https://mcp.exa.ai/mcp`) sem chave | responde e lista `web_search_exa` e `web_fetch_exa`, ambas declaradas só de leitura |

## Goals / Non-Goals

**Goals:**
- um assistant usa tools de terceiros sem código, com o dono decidindo exatamente quais;
- nada que o serviço mude depois chega ao modelo sem revisão;
- um assistant sem MCP continua igual, em comportamento e em resposta.

**Non-Goals:**
- defender o assistant de um servidor MCP malicioso que já foi aceito. A credencial de menor acesso e a escolha das tools são do dono.

## Decisions

### D1. Recurso próprio, `/mcp-servers`, e não um tipo em `/flow-connections`
O PRD sugeria generalizar as conexões de fluxo. Elas respondem 404 com os fluxos desligados, aparecem nos seletores dos nós e na importação de fluxos, e "em uso" significa outra coisa (fluxos, e não assistants). Um servidor MCP ainda guarda uma lista de tools. Compartilhar a rota traria exceções em cada um desses pontos.

São reaproveitados a cifra, os tipos de autenticação e a proteção de rede. O nó MCP dos fluxos (PRD 31) poderá apontar para o mesmo `mcps_…`.

### D2. Lista de tools guardada, e não consultada na run
Ao conectar, o servidor grava nome, descrição, schema e as marcas de cada tool. O modelo recebe sempre essa cópia. A atualização é um ato da pessoa, em dois passos: `check` compara com o serviço e mostra as diferenças, e `refresh` grava exatamente o que foi mostrado, conferido por um `digest`.

| | Lista guardada | Consulta com cache |
| --- | --- | --- |
| Descrição trocada pelo serviço | não chega ao modelo sem revisão | chega sozinha |
| Serviço fora do ar | a run começa normalmente | a run espera ou perde as tools |
| Tool nova no serviço | aparece depois de **Check for changes** | aparece sozinha, desmarcada |

Isso responde à decisão em aberto do PRD sobre mudanças de descrição sem precisar avisar ou suspender. O custo: um schema alterado faz a chamada falhar até alguém atualizar, com o erro no log da run.

### D3. Formato no assistant
```json
{"type": "mcp", "server_label": "exa", "server_id": "mcps_123", "allowed_tools": ["web_search_exa"]}
```
Os nomes seguem a Responses API, com `server_id` no lugar de `server_url`, porque a URL e a credencial não passam por essa rota. Os SDKs da OpenAI leem e regravam um item `mcp` (teste no PRD). Fica num campo próprio do `Assistant`, como o `FileSearch`, e volta depois das `function`.

### D4. Nome da tool para o modelo
`server_label__tool`. O rótulo aceita `[a-z0-9-]` até 24 caracteres, sem `_`, e o nome completo segue a regra dos provedores (`[a-zA-Z0-9_-]`, até 64). A execução procura o nome num mapa montado para a run, sem separar o texto. Uma tool cujo nome ou schema não é aceito aparece como indisponível, com o motivo.

### D5. Modelo sem tools
A run falha com `tools_not_supported`, como nas bases de conhecimento. Responder sem as tools faria o modelo inventar o que deveria consultar.

### D6. Cliente MCP
- `McpClients` é a única classe que conhece a biblioteca. Cada chamada usa um cliente só para ela, tirado de uma reserva por servidor, URL e cabeçalhos: até 4 parados, fechados depois de 10 minutos. Editar o servidor muda a chave da reserva, então o cliente antigo não é mais usado.
- Um cliente que falhou é descartado, porque a biblioteca reconecta sozinha depois de uma falha. Ele fecha 2 s depois, para o aviso de cancelamento sair.
- Verificação periódica, canal extra de eventos, avisos de mudança de lista e pedidos de entrada do servidor MCP ficam desligados.
- Todos os clientes usam o mesmo cliente HTTP protegido (D7).
- Limites fixos no código: 15 s para conectar e listar, 30 s por chamada, 64 KB de texto entregues ao modelo e 1 MB por resposta HTTP. *Alternativa descartada:* variáveis de ambiente, até alguém precisar.
- A run espera o resultado e confere o cancelamento a cada 200 ms.
- **Sem nova tentativa.** Depois de um tempo esgotado não dá para saber se o efeito aconteceu. A biblioteca refaz a sessão quando o servidor responde 404 por sessão expirada, e isso é aceito: a chamada foi recusada antes de executar.

### D7. Rede
O transporte recebe um cliente Apache próprio:
- `GuardedDnsResolver` no gerenciador de conexões, para conferir o endereço em que a conexão será feita;
- um IP escrito na URL não passa pelo resolvedor, então é conferido antes de cada conexão;
- redirecionamentos não são seguidos, porque levariam a credencial a outro endereço;
- sem proxy do sistema, cookies nem repetição automática.

`https` é obrigatório, exceto para os hosts de `AGENT_MCP_ALLOWED_HOSTS`, que também podem ser internos. A lista é separada da dos fluxos: liberar um host para um não libera para o outro.

A conferência usa o cliente assíncrono do Apache, diferente do usado nos fluxos. A primeira tarefa provou isso, e o plano alternativo não foi preciso.

Com o cliente Apache no classpath, a biblioteca passaria a usá-lo também nos modelos. `ModelHttpClientFactory` mantém neles o cliente do JDK, como antes.

### D8. Credencial
Cifrada com `SecretCipher`, presa ao id, e fora de toda resposta. Entra no mascaramento de segredos das mensagens de erro. Mudar a origem da URL (protocolo, host ou porta) exige digitar a credencial de novo; sem isso, quem tem uma chave da API poderia apontar o servidor para um endereço próprio e receber o segredo.

Parâmetros de URL são aceitos, porque alguns serviços os usam para restringir o acesso, mas um parâmetro com nome de credencial é recusado.

### D9. Resultado
O texto vai ao modelo marcado como conteúdo externo, com a mesma ideia dos trechos das bases. Imagem, áudio e recursos viram uma linha dizendo que foram omitidos. O corte acontece antes de gravar na conversa.

### D10. `tools` da run
Um item `mcp` na run só pode reduzir o do assistant. Sem essa regra, qualquer chave da API ligaria um serviço que o dono não ligou àquele assistant.

### D11. Aberto, e não premium
O cliente MCP fica na versão aberta, como o PRD sugere.

## Risks / Trade-offs

- [O texto que volta pode trazer instruções para o modelo] → marcação como conteúdo externo, tools desmarcadas por padrão e aviso no guia para não juntar leitura de conteúdo aberto com tools que alteram dados. Reduz o risco, sem eliminá-lo.
- [Todos que falam com o assistant usam a conta de quem conectou] → aviso no editor quando o assistant está num canal e a tool altera dados.
- [Sem limite de uso por contato, um canal aberto pode gastar a cota do serviço] → documentado; o limite é o PRD 33, recomendado antes de ligar MCP a um canal público.
- [A marca "só de leitura" vem do próprio serviço] → usada só como aviso.
- [O módulo MCP da biblioteca é beta] → isolado numa classe, com testes contra um servidor falso.
- [Muitas tools gastam tokens em toda chamada] → contador com aviso acima de 20.

## Migration Plan

A `V9` só cria uma tabela. Ao voltar à versão anterior, o campo novo do assistant precisa ser ignorado na leitura; uma tarefa confere isso.
