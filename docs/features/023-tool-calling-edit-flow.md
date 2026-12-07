# 020 — Flows de tools

**Depende de:** 019 · **Change OpenSpec:** [`tool-flows`](../../openspec/changes/tool-flows/) · **Status:** proposta

## Objetivo

Permitir que uma tool de um assistant seja atendida por um fluxo montado na tela, no estilo do Node-RED, sem código no cliente. Quando a run pede a tool, o Agent Server executa o fluxo e devolve o resultado para a run. O fluxo pode chamar APIs HTTP, consultar o Postgres, rodar um trecho de JavaScript e desviar o caminho conforme o resultado.

## Situação atual

- **Tools do tipo `function`:** a run para em `requires_action`, e quem chamou a API precisa executar a tool e enviar o resultado com `submit_tool_outputs`.
- **Na prática:** essa execução acontece fora, em flows do Node-RED ou do n8n que consultam o status, chamam APIs e bancos e devolvem o resultado.
- **No 019:** o canal Telegram cancela runs em `requires_action`, e o fluxo da tela tem três nós fixos.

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
        [ Tool output ]  -->  submit_tool_outputs
```

- **`msg`:** objeto JSON com `payload` e os campos que os nós acrescentam (`statusCode`, `headers`, `rows`...). Cada fio recebe uma cópia.
- **Porta de saída:** cada nó tem uma ou mais saídas, numeradas a partir de 0. O switch tem uma por regra.
- **Porta de erro:** qualquer nó pode ligar "em caso de erro" a uma saída extra, como no n8n. Se ela não estiver ligada, o erro encerra o fluxo e vira o resultado da tool.
- **Um fluxo, uma tool:** o gatilho define o nome, a descrição e o JSON Schema dos argumentos da tool.

### Modelo salvo (`jsonb`)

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
- Proteção contra SSRF: o host é resolvido antes da chamada, e IPs privados, de loopback, link-local (incluindo `169.254.169.254`) e o próprio Agent Server são bloqueados. Uma lista de hosts liberados pode abrir exceções.
- Redirecionamentos passam pela mesma checagem.

**Function**
- Executa em GraalJS, dentro da JVM, sem acesso a classes Java, arquivos, rede, threads ou `require`.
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

- Um armazenamento chave-valor por fluxo, como o contexto `flow` do Node-RED, gravado no Postgres.
- Na Function, `flow.get(chave)` e `flow.set(chave, valor)`. Nas expressões, `{{flow.chave}}`.
- Os valores são JSON, com limite de 100 chaves e 64 KB por fluxo. Em execuções simultâneas vence a última gravação, e isso fica documentado.

## Conexões

As conexões ficam separadas dos nós, como as *credentials* do n8n e os *config nodes* do Node-RED, e seguem o modelo do bot do 019.

| Tipo | Campos | Teste de conexão |
| --- | --- | --- |
| HTTP | `baseUrl`, autenticação (nenhuma, Bearer, Basic ou header), headers fixos | `GET` em um caminho escolhido |
| Postgres | host, porta, banco, usuário, senha, SSL | `select 1` |

Os segredos são cifrados e nunca voltam pela API. Apagar uma conexão em uso é bloqueado, e a tela lista os fluxos que a usam.

## Ligação com o assistant

- Publicar um fluxo cria uma tool do tipo `function` com o nome, a descrição e o schema do gatilho.
- No assistant, a tela lista os fluxos publicados para marcar. Um fluxo pode atender vários assistants.
- Quando a run entra em `requires_action`:
  1. As chamadas cujo nome pertence a um fluxo ligado àquele assistant são executadas pelo Agent Server, em paralelo.
  2. Se **todas** as chamadas foram atendidas por fluxos, o servidor envia os resultados e a run continua sozinha.
  3. Se sobrar alguma chamada sem fluxo, a run continua em `requires_action` com essas chamadas pendentes, e o cliente envia o resto como hoje.
- Um erro no fluxo vira o resultado `{"error": "<mensagem>"}`, para que o modelo possa responder ao usuário em vez de a run travar.
- Com isso, o canal Telegram do 019 deixa de cancelar runs cujas tools são todas atendidas por fluxos.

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

- Cada execução grava os passos em `flow_executions` e `node_executions`, com entrada, saída, duração e erro. É a mesma tela de detalhe do 019.
- Cada execução guarda a versão do fluxo que rodou.
- Uma tool é executada uma só vez por `tool_call_id`, mesmo depois de um restart.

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
- A aba **Execuções** reaproveita a lista e o detalhe do 019, com o filtro "Só falhas".
- Os fluxos podem ser exportados e importados em JSON, sem segredos.
- A tela não deixa publicar um fluxo sem nó Tool output alcançável, com porta obrigatória solta ou com nome de tool repetido.

## Bibliotecas

| Parte | Escolha | Motivo |
| --- | --- | --- |
| Canvas | `@xyflow/react` 13 | Já está no 019. Agora com edição ligada e `useUpdateNodeInternals` quando o switch muda o número de saídas |
| Editor de código | Monaco (`@monaco-editor/react`) | Destaque e autocomplete de JS. Carregado só quando abrir um nó Function |
| JavaScript no backend | GraalJS (`org.graalvm.polyglot`) | Roda na JVM, com sandbox e limite de recursos sem processo extra |
| Postgres externo | HikariCP + `NamedParameterJdbcTemplate` | Já fazem parte do Spring |
| HTTP | `RestClient` do Spring | Timeout e interceptadores para a checagem de SSRF |

## Escopo

**Dentro:**
- nós Tool, HTTP request, Function, Postgres, Switch, Set e Tool output;
- porta de erro em todos os nós;
- conexões HTTP e Postgres cifradas, com teste;
- expressões de caminho e contexto do fluxo;
- execução automática de tools ligadas a fluxos, inclusive no canal Telegram;
- editor visual, teste com entrada salva, rascunho e publicação com versões;
- detalhe de cada execução;
- exportar e importar fluxos em JSON.

**Fora:**
- outros gatilhos (HTTP de entrada, agenda, Telegram como gatilho de fluxo);
- subfluxos e chamada de um fluxo por outro (o 019 os listou no 020, mas ficaram para depois);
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
| RF-F03 | Execução automática | Uma run cujas chamadas são todas atendidas por fluxos chega a `completed` sem nenhuma chamada a `submit_tool_outputs` pelo cliente |
| RF-F04 | Execução mista | Com uma chamada de fluxo e uma sem fluxo, a run fica em `requires_action` mostrando só a chamada sem fluxo |
| RF-F05 | HTTP | Os quatro métodos funcionam. Um `404` sai pela porta 0 com `statusCode = 404`. Uma chamada a `127.0.0.1` ou `169.254.169.254` é bloqueada e vai para a porta de erro |
| RF-F06 | Function | O retorno em array distribui pelas saídas. Um laço infinito é interrompido em até 2 s. `java.lang.System` não é acessível |
| RF-F07 | Postgres | Os parâmetros chegam como parâmetros e não como texto. Em modo somente leitura, um `delete` falha |
| RF-F08 | Switch | `between 200 299` e `else` mandam `200` para a saída 0 e `500` para a saída 1 |
| RF-F09 | Erros | Uma falha sem porta de erro ligada vira `{"error": ...}` na tool, e a run continua |
| RF-F10 | Limites | Os limites da tabela de execução são aplicados e aparecem no detalhe quando estouram |
| RF-F11 | Idempotência | O mesmo `tool_call_id` não executa o fluxo duas vezes, nem depois de um restart com `postgres` |
| RF-F12 | Teste | **Testar** executa o rascunho sem afetar runs reais e mostra o resultado de cada nó |
| RF-F13 | Versões | Cada execução mostra a versão usada. Voltar para uma versão anterior publica uma versão nova com o mesmo conteúdo |
| RF-F14 | Segredos | Nenhum segredo de conexão aparece na API, nos logs, no `msg` ou na exportação |
| RF-F15 | Exportar e importar | Exportar e importar o mesmo fluxo produz o mesmo grafo. As conexões são associadas pelo nome ou ficam pendentes |
| RF-F16 | Testes e documentação | Testes de backend para o motor e cada nó, Vitest para o editor. README com um exemplo completo e o guia de migração de um flow do Node-RED |

## Riscos

- **Código de terceiros no servidor:** a Function roda dentro da JVM do Agent Server. O sandbox do GraalJS e os limites reduzem o risco, mas só usuários administradores editam fluxos, e toda publicação fica registrada.
- **SSRF e acesso a bancos internos:** o fluxo vira uma porta para a rede do servidor. A checagem de IP e a lista de hosts liberados são obrigatórias, não opcionais.
- **O modelo decide os argumentos:** o que entra na tool vem do LLM e pode ser manipulado pelo usuário final via prompt. Por isso o schema é validado, o SQL é sempre parametrizado e o Postgres vem em somente leitura.
- **Latência da run:** cada fluxo soma tempo à resposta. O timeout total e o detalhe por nó mostram onde está a demora.
- **Escopo crescendo:** o pedido natural depois disso é "mais um nó". Novos tipos entram como changes próprias, cada uma com testes e limites.
- **Uma réplica só:** a mesma restrição do 019. Execuções em andamento no restart são retomadas pelo `tool_call_id`.

## Perguntas em aberto

- Quem pode editar fluxos: só administradores, ou um papel novo de "editor de fluxos"?
- A lista de hosts liberados é global ou por conexão?
- O canal Telegram vira um gatilho de fluxo numa change futura (o fluxo fixo do 019 passaria a ser um fluxo pré-montado)?
- Vale oferecer JSONata já nas expressões, para quem vem do Node-RED?

## Fases

1. Motor, nós Tool, Set e Tool output, execução automática na run, com fluxos criados por JSON na API.
2. HTTP request e Switch, com conexões HTTP e checagem de SSRF. Já cobrem o caso "se der 200 faça isso, senão aquilo".
3. Function (GraalJS) e Postgres, com os limites.
4. Editor no React Flow, teste, versões, execuções, exportar e importar.
5. Contexto do fluxo, documentação e guia de migração do Node-RED.

Os detalhes técnicos ficam em [`design.md`](../../openspec/changes/tool-flows/design.md), e as etapas de implementação, em [`tasks.md`](../../openspec/changes/tool-flows/tasks.md).