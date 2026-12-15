# 023 — Flows de tools

**Depende de:** 022 · **Change OpenSpec:** [`tool-flows`](../../openspec/changes/archive/2026-12-15-tool-flows/proposal.md) · **Status:** fases 1 a 4 implementadas em 2026-12-15 (Function e contexto do fluxo ficam para uma próxima change) · **Guia:** [Fluxos de tools](../guide/tool-flows.pt-BR.md)

## Objetivo

Permitir que uma tool de um assistant seja atendida por um fluxo montado na tela, no estilo do Node-RED, sem código no cliente. Quando a run pede a tool, o Agent Server executa o fluxo e devolve o resultado para a run. O fluxo pode chamar APIs HTTP, consultar o Postgres, rodar um trecho de JavaScript e desviar o caminho conforme o resultado.

## O que a change `tool-flows` entregou

- **Motor e ligação com o assistant:** um fluxo publicado roda no servidor quando o modelo chama a tool dele, no `/v1`, no `/chat` com assistant e nos canais, sem `requires_action`. Num turno misto, só as tools do cliente esperam. A mesma tool call nunca roda duas vezes, e o cancelamento para antes do próximo nó.
- **Nós:** Tool (gatilho), HTTP request, Postgres (somente leitura por padrão), Switch (14 operadores), Set e Tool output, com porta de erro.
- **Conexões HTTP e Postgres** com segredo cifrado, teste, bloqueio de SSRF no HTTP e o banco do próprio servidor protegido.
- **Publicação com versões**, catálogo (`kind: "flow"` em `GET /tools`) com o nome reservado, execuções com passos mascarados, retenção e auditoria.
- **Editor visual** no nó **2. Run** do canal: paleta, painel por nó, Test com o formulário dos argumentos, caminho percorrido, abas **Debug** e **Executions**, Publish que declara a tool no assistant e Remove from assistant.
- **Exportar e importar em JSON**, com as conexões ligadas pelo nome.
- **Ficou para depois:** nó Function (GraalJS) e contexto do fluxo (fase 3 e parte da 5), JSONata, YAML no export e o restante do [Backlog](#backlog).

## Situação antes da change

- **Tools do cliente (`function`):** a run para em `requires_action`, e quem chamou a API executa a tool e envia o resultado com `submit_tool_outputs`. No `/chat`, o resultado vai por `/tools/result`.
- **Tools que o servidor já executa:** as system tools (data, cálculo) e as internas (`generate_image`) rodam dentro do motor (`AgentRunner`), sem parar a run. Elas são escritas em Java; ninguém cria uma pela tela.
- **Na prática:** as consultas a APIs e bancos acontecem fora, em flows do Node-RED ou do n8n.
- **No canal Telegram (019):** a run espera em `requires_action`, e a tela **Channels** pede o resultado a uma pessoa, até `AGENT_RUN_EXPIRES` (10 minutos). O contato fica sem resposta enquanto isso.
- **Na tela:** o fluxo do canal tem três nós fixos, só de configuração. Não existe editor de fluxos nem registro de execução por nó.

## Como funciona

A ideia vem do Node-RED: um objeto `msg` passa de nó em nó, e cada nó pode ter várias saídas. O motor segue os fios.

```
 [ Tool: consultar_pedido ]
            |  msg.payload = argumentos da tool
            v
 [ HTTP GET /pedidos/{{msg.payload.id}} ]
            |  msg.statusCode, msg.payload, msg.headers
            v
 [ Switch: msg.statusCode ]
     | 200..299               | senão
     v                        v
 [ Function: resume ]     [ Set: payload = { erro: "pedido não encontrado" } ]
     |                        |
     +-----------+------------+
                 v
        [ Tool output ]  -->  resultado da tool, e a run continua
```

- **`msg`:** objeto JSON com `payload` e os campos que os nós acrescentam (`statusCode`, `headers`, `rows`...). Cada fio recebe uma cópia.
- **Porta de saída:** cada nó tem uma ou mais saídas, numeradas a partir de 0. O switch tem uma por regra.
- **Porta de erro:** qualquer nó pode ligar "em caso de erro" a uma saída extra, como no n8n. Se ela não estiver ligada, o erro encerra o fluxo e vira o resultado da tool.
- **Um fluxo, uma tool:** o gatilho define o nome, a descrição e o JSON Schema dos argumentos da tool.

### Modelo salvo (JSON)

```json
{
  "id": "consulta-pedido",
  "version": 3,
  "trigger": {
    "type": "tool",
    "name": "consultar_pedido",
    "description": "Consulta o status de um pedido pelo número",
    "parameters": { "type": "object", "properties": { "id": { "type": "string" } }, "required": ["id"] }
  },
  "nodes": [
    { "id": "n1", "type": "http-request", "config": { "connectionId": "api-loja", "method": "GET", "path": "/pedidos/{{msg.payload.id}}" } },
    { "id": "n2", "type": "switch", "config": { "property": "msg.statusCode", "rules": [ { "op": "between", "from": 200, "to": 299 }, { "op": "else" } ] } },
    { "id": "n3", "type": "function", "config": { "code": "msg.payload = { status: msg.payload.status }; return msg;" } },
    { "id": "n4", "type": "set", "config": { "assign": [ { "path": "msg.payload", "value": { "erro": "pedido não encontrado" } } ] } },
    { "id": "n5", "type": "tool-output", "config": {} }
  ],
  "edges": [
    { "source": "trigger", "sourcePort": 0, "target": "n1" },
    { "source": "n1", "sourcePort": 0, "target": "n2" },
    { "source": "n2", "sourcePort": 0, "target": "n3" },
    { "source": "n2", "sourcePort": 1, "target": "n4" },
    { "source": "n3", "sourcePort": 0, "target": "n5" },
    { "source": "n4", "sourcePort": 0, "target": "n5" }
  ]
}
```

## Nós

| Nó | O que se configura | Saídas | O que muda no `msg` |
| --- | --- | --- | --- |
| **Tool** (gatilho) | Nome, descrição e JSON Schema dos argumentos | 1 | `payload` = argumentos já validados pelo schema |
| **HTTP request** | Conexão (opcional), método `GET`, `POST`, `PUT` ou `DELETE`, URL ou caminho, headers, body e timeout | 1 + erro | `statusCode`, `headers`, `payload` (JSON quando o content-type for JSON) |
| **Function** | Código JavaScript | 1 a 5 (configurável) + erro | O que o script devolver |
| **Postgres** | Conexão, SQL com parâmetros nomeados, mapeamento dos parâmetros, modo somente leitura | 1 + erro | `payload` = linhas, `rowCount` |
| **Switch** | Propriedade, regras e o modo "primeira que casar" ou "todas" | uma por regra | nada |
| **Set** | Lista de atribuições (`caminho = valor ou expressão`) e remoções | 1 | os caminhos atribuídos |
| **Tool output** | Campo devolvido (padrão `msg.payload`) | 0 | encerra o fluxo e devolve o resultado da tool |

### Regras por nó

**HTTP request**
- Um status 4xx ou 5xx **não** é erro. Ele vai para `msg.statusCode`, e o switch decide. A porta de erro só recebe falhas de rede, timeout ou resposta grande demais.
- Com conexão, a URL é `baseUrl` + `path`, e a autenticação (`Bearer`, `Basic` ou um header fixo) vem da conexão, cifrada. O segredo nunca aparece no `msg`, no log nem no detalhe da execução.
- Proteção contra SSRF: o host é resolvido antes da chamada, a conexão usa o mesmo IP que foi conferido, e IPs privados, de loopback, link-local (incluindo `169.254.169.254`) e o próprio Agent Server são bloqueados. Uma lista de hosts liberados pode abrir exceções.
- Redirecionamentos passam pela mesma checagem.

**Function**
- Executa em GraalJS, no processo do Agent Server, sem acesso a classes Java, arquivos, rede, threads ou `require`.
- O script recebe `msg` e devolve:
  - um objeto, que sai pela saída 0;
  - um array, que manda uma posição para cada saída, igual ao Node-RED;
  - `null`, que encerra aquele caminho.
- `node.log(texto)` grava uma linha no detalhe da execução.
- O `msg` entra e sai como JSON, então datas e funções não atravessam o nó.

**Postgres**
- Os parâmetros usam a forma `:nome`, e os valores vêm de expressões (`id ← {{msg.payload.id}}`). O SQL nunca é montado com template de texto. A tela recusa salvar um SQL que contenha `{{`.
- O modo somente leitura vem ligado por padrão e executa dentro de `SET TRANSACTION READ ONLY`.
- Cada conexão tem um pool próprio e pequeno, mantido em cache e fechado quando a conexão é apagada.

**Switch**
- Operadores: `eq`, `neq`, `lt`, `lte`, `gt`, `gte`, `between`, `in`, `contains`, `regex`, `isEmpty`, `isNotEmpty`, `isType` e `else`.
- `else` só pode ser a última regra.

## Expressões

- `{{caminho}}` lê um valor do `msg`: `{{msg.payload.id}}`, `{{msg.payload.itens[0].sku}}`, `{{msg.headers.content-type}}`.
- Caminhos aceitam campos, índices e as variáveis fixas `{{env.NOME}}` (variáveis liberadas no servidor) e `{{flow.nome}}` (contexto do fluxo).
- Quando a expressão ocupa o campo inteiro, o tipo é mantido (número continua número). Dentro de um texto maior, o valor vira texto.
- Não há código em expressões. Para lógica, use o nó Function. JSONata fica para depois.

## Contexto do fluxo

- Um armazenamento chave-valor por fluxo, como o contexto `flow` do Node-RED. Com `AGENT_STORE=postgres`, fica no banco; com `memory`, é perdido no restart.
- Na Function, `flow.get(chave)` e `flow.set(chave, valor)`. Nas expressões, `{{flow.chave}}`.
- Os valores são JSON, com limite de 100 chaves e 64 KB por fluxo. Em execuções simultâneas vence a última gravação, e isso fica documentado.

## Conexões

As conexões ficam separadas dos nós, como as *credentials* do n8n e os *config nodes* do Node-RED, e seguem o modelo do token do bot no 019.

| Tipo | Campos | Teste de conexão |
| --- | --- | --- |
| HTTP | `baseUrl`, autenticação (nenhuma, Bearer, Basic ou header), headers fixos | `GET` em um caminho escolhido |
| Postgres | host, porta, banco, usuário, senha, SSL | `select 1` |

Os segredos são cifrados com `AGENT_SECRETS_KEY`, a mesma chave dos tokens do Telegram (`SecretCipher`), e nunca voltam pela API. Apagar uma conexão em uso é bloqueado, e a tela lista os fluxos que a usam.

## Ligação com o assistant

- Publicar um fluxo cria uma tool com o nome, a descrição e o schema do gatilho. O nome não pode repetir o de uma tool do catálogo, de sistema ou interna.
- No assistant, a tela lista os fluxos publicados para marcar. Um fluxo pode atender vários assistants. Em um assistant sem essa marca, uma `function` com o mesmo nome continua sendo tool do cliente.
- O fluxo é mais um tipo de tool executada pelo motor, ao lado das de sistema e das internas. Por isso vale nas runs do `/v1`, no `/chat` com `assistant_id` e no canal Telegram, sem código próprio em cada um.
- Quando o modelo pede tools:
  1. As chamadas que pertencem a um fluxo ligado ao assistant são executadas pelo servidor, uma de cada vez, como as outras tools do motor.
  2. Se **todas** foram atendidas pelo servidor, a run segue em `in_progress` e o modelo é chamado de novo, sem passar por `requires_action`.
  3. Se sobrar alguma chamada do cliente, a run para em `requires_action` só com essas chamadas, e o cliente envia o resto como hoje.
- Cada volta conta em `AGENT_MAX_TOOL_ROUNDS`, como já acontece com as outras tools do servidor.
- Um erro no fluxo vira o resultado `{"error": "<mensagem>"}`, para que o modelo possa responder ao usuário em vez de a run travar.
- No Telegram, o contato recebe a resposta sem ninguém preencher resultados na tela, desde que todas as tools pedidas sejam de fluxos.

## Execução e limites

| Limite | Padrão |
| --- | --- |
| Tempo total do fluxo | 30 s |
| Passos por execução (proteção contra ciclos) | 200 |
| Tamanho do `msg` | 1 MB |
| Resposta HTTP | 1 MB, timeout de 10 s |
| Function | 2 s de relógio e limite de instruções |
| Postgres | `statement_timeout` de 5 s, no máximo 1000 linhas |
| Execuções simultâneas por servidor | 20, o excedente espera na fila |

- **Registro:** cada execução grava os passos em tabelas novas (`flow_executions` e `node_executions`), com entrada, saída, duração, erro e a versão do fluxo. Com `memory`, só as últimas execuções ficam, até o restart.
- **Dados pessoais:** a entrada e a saída dos nós podem ter dados de clientes. As execuções têm retenção, como as mensagens dos canais (30 dias por padrão), e somem com a thread.
- **Auditoria:** cada chamada gera um `tool_call` em `/audit/events`, com o tipo `flow` e a duração, sem argumentos nem resultado.
- **Cancelamento:** cancelar a run interrompe o fluxo antes do próximo nó.
- **Restart:** hoje, uma run em andamento termina como `failed` quando o servidor reinicia, e isso vale também no meio de um fluxo. O fluxo não é retomado nem repetido sozinho.
- **Armazenamento:** fluxos e conexões ficam no banco com `postgres` e em arquivos de `AGENT_DATA_DIR` com `memory`, como os canais.

## Tela

```
Flows > consulta-pedido       v3 publicada · rascunho alterado     [Testar] [Publicar]
+------------+-------------------------------------------------+---------------------+
| Paleta     |                                                 | HTTP request        |
|  Tool      |  [Tool] --> [HTTP GET] --> [Switch] --> [Fn] --+| Conexão: api-loja   |
|  HTTP      |                              \                 || Método:  GET        |
|  Function  |                               --> [Set] -------+| Caminho: /pedidos/  |
|  Postgres  |                                       [Output] || {{msg.payload.id}}  |
|  Switch    |                                                 | Timeout: 10 s       |
|  Set       |                                                 | Em erro: [porta v]  |
|  Output    |                                                 |                     |
+------------+-------------------------------------------------+---------------------+
 [Editor]  [Execuções]  [Assistants ligados]  [Contexto]
```

- Arrastar da paleta cria o nó. Ligar uma saída a uma entrada cria o fio. `Delete` apaga.
- O botão **Testar** pede os argumentos da tool num formulário gerado pelo schema, executa o rascunho e pinta cada nó com o resultado. A última entrada de teste fica salva, como os dados fixados do n8n.
- A aba **Execuções** lista as execuções, com o filtro "Só falhas". Escolher uma mostra o caminho no fluxo, como a tela **Channels** faz com as mensagens, e a entrada e a saída de cada nó.
- Os fluxos podem ser exportados e importados em JSON, sem segredos.
- A tela não deixa publicar um fluxo sem nó Tool output alcançável, com porta obrigatória solta ou com nome de tool repetido.

## Bibliotecas

| Parte | Escolha | Motivo |
| --- | --- | --- |
| Canvas | `@xyflow/react` 13 | Já está no projeto desde o 019. Agora com edição ligada e `useUpdateNodeInternals` quando o switch muda o número de saídas |
| Editor de código | Monaco (`@monaco-editor/react` 4.7, aceita React 19) | Destaque e autocomplete de JS. Carregado só quando abrir um nó Function. Por padrão ele baixa o Monaco de uma CDN; aqui vai no build, com `loader.config({ monaco })` |
| JavaScript no backend | GraalJS (`org.graalvm.polyglot`), dependência nova | Roda no processo do servidor, com sandbox e limites. Na edição Community, a política de sandbox com limite de CPU e memória exige GraalVM 25.1 ou mais novo e o artefato `js-isolate-community` |
| Postgres externo | HikariCP + `JdbcClient` | Já usados no projeto; o `JdbcClient` aceita parâmetros `:nome` |
| HTTP | `HttpClient` do Java | Já usado no cliente do Telegram. Os redirecionamentos ficam desligados e são seguidos à mão, para passar pela checagem de SSRF |

Versões conferidas em 2026-12-07. Falta testar o GraalJS com isolate no Java 21 e na imagem Docker do projeto, e medir o quanto a imagem cresce.

## Escopo

**Dentro:**
- nós Tool, HTTP request, Function, Postgres, Switch, Set e Tool output;
- porta de erro em todos os nós;
- conexões HTTP e Postgres cifradas, com teste;
- expressões de caminho e contexto do fluxo;
- execução automática de tools ligadas a fluxos, nas runs do `/v1`, no `/chat` com assistant e no canal Telegram;
- editor visual, teste com entrada salva, rascunho e publicação com versões;
- detalhe de cada execução;
- exportar e importar fluxos em JSON.

**Fora:**
- outros gatilhos (HTTP de entrada, agenda, Telegram como gatilho de fluxo);
- subfluxos e chamada de um fluxo por outro;
- execução de fluxos em paralelo na mesma resposta do modelo;
- arquivos e imagens como entrada ou saída de um fluxo;
- papéis de usuário;
- laços, `split` e `join`;
- módulos npm e Python no nó de código;
- outros bancos (MySQL, Mongo) e filas (Kafka);
- JSONata;
- importar flows do Node-RED ou do n8n;
- mais de uma réplica executando fluxos.

## Requisitos

| ID | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-F01 | Cadastro de fluxo | Criar, editar, publicar, despublicar e apagar pela tela. Um fluxo ligado a um assistant não pode ser apagado sem desligar antes |
| RF-F02 | Tool a partir do fluxo | Publicar cria a tool com nome, descrição e schema. O modelo recebe a tool na run seguinte |
| RF-F03 | Execução automática | Uma run cujas chamadas são todas atendidas por fluxos chega a `completed` sem passar por `requires_action`. O mesmo vale no `/chat` com `assistant_id` e no Telegram |
| RF-F04 | Execução mista | Com uma chamada de fluxo e uma sem fluxo, a run fica em `requires_action` mostrando só a chamada sem fluxo |
| RF-F05 | HTTP | Os quatro métodos funcionam. Um `404` sai pela porta 0 com `statusCode = 404`. Uma chamada a `127.0.0.1` ou `169.254.169.254` é bloqueada e vai para a porta de erro |
| RF-F06 | Function | O retorno em array distribui pelas saídas. Um laço infinito é interrompido em até 2 s. `java.lang.System` não é acessível |
| RF-F07 | Postgres | Os parâmetros chegam como parâmetros e não como texto. Em modo somente leitura, um `delete` falha |
| RF-F08 | Switch | `between 200 299` e `else` mandam `200` para a saída 0 e `500` para a saída 1 |
| RF-F09 | Erros | Uma falha sem porta de erro ligada vira `{"error": ...}` na tool, e a run continua |
| RF-F10 | Limites | Os limites da tabela de execução são aplicados e aparecem no detalhe quando estouram |
| RF-F11 | Sem repetição | O mesmo `tool_call_id` não executa o fluxo duas vezes. Um restart no meio do fluxo encerra a run como `failed`, e o fluxo não roda de novo sozinho |
| RF-F12 | Teste | **Testar** executa o rascunho sem afetar runs reais e mostra o resultado de cada nó |
| RF-F13 | Versões | Cada execução mostra a versão usada. Voltar para uma versão anterior publica uma versão nova com o mesmo conteúdo |
| RF-F14 | Segredos | Nenhum segredo de conexão aparece na API, nos logs, no `msg` ou na exportação |
| RF-F15 | Exportar e importar | Exportar e importar o mesmo fluxo produz o mesmo grafo. As conexões são associadas pelo nome ou ficam pendentes |
| RF-F16 | Testes e documentação | Testes de backend para o motor e cada nó, Vitest para o editor. Página nova em `docs/guide/` com um exemplo completo e a migração de um flow do Node-RED |
| RF-F17 | Retenção | Execuções mais antigas que o prazo são apagadas, e as de uma thread apagada somem com ela |

## Riscos

- **Código no servidor, sem papéis de usuário:** a Function roda no processo do Agent Server. Hoje não há administrador: qualquer chave de `AGENT_API_KEYS`, ou quem abre o playground, pode mudar tudo, e poderia também criar fluxos com código e SQL. O sandbox e os limites reduzem o risco, mas a permissão precisa ser decidida antes da fase 3.
- **SSRF e acesso a bancos internos:** o fluxo vira uma porta para a rede do servidor. A checagem de IP e a lista de hosts liberados são obrigatórias, não opcionais.
- **O modelo decide os argumentos:** o que entra na tool vem do LLM e pode ser manipulado pelo usuário final via prompt. Por isso o schema é validado, o SQL é sempre parametrizado e o Postgres vem em somente leitura.
- **Latência da run:** cada fluxo soma tempo à resposta. O timeout total e o detalhe por nó mostram onde está a demora.
- **Escopo crescendo:** o pedido natural depois disso é "mais um nó". Novos tipos entram como changes próprias, cada uma com testes e limites.
- **Repetir efeitos:** o **Retry** de uma mensagem do Telegram cria outra run, que pode chamar o fluxo de novo. Um `POST` que já tinha funcionado seria repetido. A tela deve avisar, e o `tool_call_id` não resolve, porque muda a cada run.
- **Uma réplica só:** a mesma restrição do resto do servidor.

## Perguntas em aberto

- Quem pode editar fluxos, já que hoje não há papéis? Opções: uma chave separada só para isso, ou desligar a edição por variável de ambiente.
- A lista de hosts liberados é global ou por conexão?
- O canal Telegram vira um gatilho de fluxo numa change futura (o fluxo fixo do 019 passaria a ser um fluxo pré-montado)?
- Vale oferecer JSONata já nas expressões, para quem vem do Node-RED?

## Fases

1. ✅ Motor de fluxos, nós Tool, Set e Tool output, ligação com o `AgentRunner`, com fluxos criados por JSON na API.
2. ✅ HTTP request e Switch, com conexões HTTP e checagem de SSRF. Já cobrem o caso "se der 200 faça isso, senão aquilo".
3. Function (GraalJS) e ✅ Postgres, com os limites.
4. ✅ Editor no React Flow, teste, versões, execuções, exportar e importar.
5. Contexto do fluxo, ✅ documentação e guia de migração do Node-RED.

Os detalhes técnicos e as etapas de implementação estão na change [`tool-flows`](../../openspec/changes/archive/2026-12-15-tool-flows/).

## Backlog

- [ ] Ao clicar em **Save** no editor do fluxo, mostrar que salvou: um efeito no próprio botão (por exemplo, ícone de check e o texto "Saved" por 1–2 s, ou uma cor de sucesso) e desabilitar o botão enquanto o salvamento está em andamento. Hoje a única pista é a mensagem na barra de aviso, fácil de não ver.
- [ ] Exportar e importar o fluxo em **YAML**, com a tool num **JSON separado**:
  ```
  flows/
    consultar_pedido_loja.tool.json   ← name, description, parameters (JSON Schema)
    consultar_pedido_loja.flow.yaml   ← format, version, tool: consultar_pedido_loja,
                                         connections (por nome), nodes, edges, layout
  ```
  - **Por que a tool fica em JSON:** é JSON Schema, o mesmo formato dos provedores e do `/v1`. Pode ser colada direto numa chamada, num teste ou numa tool de cliente, e os editores a validam. É o contrato com o modelo e muda pouco, então um diff nela aparece sozinho no PR.
  - **Por que o fluxo fica em YAML:** SQL, templates e corpos com várias linhas (`|`), comentários nos nós e diffs mais legíveis no git.
  - **Aspas:** gerar o YAML com uma biblioteca (por exemplo, o pacote `yaml`), nunca montar o texto à mão. Valores como `{{msg.payload}}`, `*`, `@`, `yes`/`no`/`on` e `1.10` precisam de aspas. Ler com o schema YAML 1.2 (core).
  - **Posições:** arredondar `x`/`y` e guardá-las num bloco `layout:` no fim, separado da lógica, para que mover um nó gere um diff só visual.
  - **Import e export:** o export baixa o par de arquivos (ou um `.zip`). O import aceita os dois juntos, com seleção múltipla. Também aceita só o `.flow.yaml` quando a tool de mesmo nome já existe no servidor. Recusa se os nomes não baterem ou se faltar a tool. Continua aceitando o `.flow.json` atual.
  - **Escopo:** YAML só para os arquivos exportados e versionados: fluxos e, depois, assistentes e conexões sem segredos. O banco (jsonb), a API REST e o export de assistente do `/v1` (compatível com a OpenAI) continuam em JSON.
  - **Depois:** sync com o repositório, em que o servidor lê a pasta `flows/` do git, sem passar pelo navegador.
