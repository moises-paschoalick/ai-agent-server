# Design

## Context

Motivação em `proposal.md`. O que já existe e será usado:

- `RunService` cria runs do `/v1` com modelo, instructions e tools congelados, e `RunRequest` já aceita trocar os três. O número de trechos (`max_num_results`) só muda hoje enviando `tools`.
- `Run.origin` separa playground, API e canal, e as listas de Channels filtram por ela.
- `PostgresAuditLog.costs` soma por thread, com os embeddings das buscas.
- `gateway.chat` faz uma chamada sem conversa, usada pelos geradores.
- `tools/knowledge-recall` mede só a busca, com documentos fictícios e a passagem identificada pelo texto.

O teste à mão de 2026-12-28 definiu o que medir. Com 9 perguntas, o assistant acertou 7: numa falha, a passagem não veio; na outra, veio, e o modelo escolheu outro valor. Em 4 perguntas repetidas 3 vezes, `gpt-5.4-mini` acertou 7 de 12 e `claude-haiku-5-5`, 12 de 12. Lá a nota era a presença de uma palavra na resposta, que não serve para respostas livres.

## Goals / Non-Goals

**Goals:**
- medir o assistant real, pelo mesmo caminho dos clientes;
- separar falha da busca de falha do modelo;
- custo previsível e limitado.

**Non-Goals:**
- significância estatística: a tela mostra o número de casos e avisa quando são poucos;
- substituir `tools/knowledge-recall`, que mede a busca com um conjunto fictício e versionado.

## Decisions

### D1. Cada caso é uma run de verdade
O caso cria uma thread e uma run por um método próprio do `RunService`, com a origem nova `eval`, como já é feito para os canais. Assim ele mede o que o cliente recebe, com o log pronto. *Alternativa descartada:* chamar o `AgentRunner` direto, que pularia a política de tools e o log.

As threads ficam guardadas até a avaliação ser apagada: sem o log não dá para entender um erro.

### D2. Número de trechos na run
A configuração troca o `maxNumResults` do `FileSearch` congelado na run, sem reenviar as tools. O `/v1` não muda.

### D3. A passagem é identificada pelo texto
Como em `tools/knowledge-recall`: texto com espaços normalizados. Um id de trecho mudaria a cada nova indexação. A nota usa os trechos entregues ao modelo na run, de todas as buscas dela. Com mais de uma busca, vale a melhor posição.

Uma passagem cortada entre dois trechos conta como não encontrada. A tela recomenda passagens de uma frase.

Os trechos vêm do resultado de `search_knowledge` guardado na conversa. Para não depender do formato do texto enviado ao modelo, a busca registra também posição, arquivo, página e conteúdo numa estrutura que o caso lê.

### D4. Avaliador
Uma chamada por resposta, sem tools, com a pergunta, a resposta esperada e a obtida em blocos delimitados, e a saída em JSON: `verdict` e `reason`. O JSON inválido tem uma nova tentativa e depois vira `not_graded`.

- O avaliador não recebe o nome do modelo avaliado, para não ser influenciado por ele.
- Um avaliador do mesmo fornecedor pode favorecer respostas do próprio fornecedor. A tela mostra o modelo usado, e a correção por uma pessoa fica registrada.
- *Alternativas descartadas:* comparar por palavras, que falha em respostas livres; similaridade de embeddings, que dá nota alta para "10 MB" contra "20 MB".

### D5. Armazenamento
Tabelas na migração principal, `V9`, porque evals servem também a assistants sem bases:
- `eval_sets` e `eval_questions`;
- `eval_executions`: cópia do assistant, configurações, avaliador, estado e contagem;
- `eval_cases`: cópia da pergunta, configuração, repetição, thread, run, resposta, posição da passagem, nota do avaliador, nota corrigida, motivo, custo e tempo.

Os resumos são calculados dos casos, e não guardados, para a correção de uma nota valer na hora. Com `AGENT_STORE=memory` há a versão em memória, com o mesmo contrato de testes.

### D6. Execução
Uma fila no servidor com 3 casos por vez, somando todas as avaliações, para não disputar o limite do provedor com os clientes. Os casos vão intercalando as configurações: uma instabilidade do provedor atinge todas, e não só a última.

Ao iniciar o servidor, uma avaliação em andamento vira `interrupted`. *Alternativa descartada:* retomar sozinha, que gastaria tokens sem ninguém pedir.

### D7. Efeitos reais
System tools e a busca rodam normalmente. Fluxos podem gravar em outro sistema, então exigem `allow_flows`. Tirá-los da avaliação mediria outro assistant. Tools do cliente terminam o caso (`client_tool`): não há quem as execute.

### D8. API
Rotas próprias, com a chave da API, como `/knowledge-bases`:

| Rota | Uso |
| --- | --- |
| `GET`, `POST /evals/sets` e `GET`, `PUT`, `DELETE /evals/sets/{id}` | conjuntos, com as perguntas no corpo |
| `POST /evals/sets/{id}/executions` | inicia: `assistant_id`, `variants`, `repetitions`, `judge_model`, `allow_flows` |
| `GET /evals/executions` e `GET`, `DELETE /evals/executions/{id}` | lista, resumo e remoção |
| `GET /evals/executions/{id}/cases` | casos, com filtro por configuração e nota |
| `POST /evals/executions/{id}/cancel` | cancela |
| `POST /evals/executions/{id}/grade` | avalia de novo os `not_graded` |
| `PUT /evals/cases/{id}/verdict` | nota corrigida |
| `GET /evals/compare?a=&b=` | comparação de duas configurações |

## Risks / Trade-offs

- [O avaliador erra] → motivo visível, correção por uma pessoa e contagem das notas corrigidas.
- [Poucas perguntas dão uma conclusão falsa] → repetições, número de casos ao lado de cada resultado e aviso abaixo de 30.
- [Ajustar o assistant só para passar no conjunto] → o guia recomenda guardar parte das perguntas para conferir no fim.
- [Custo inesperado] → limite de 1.000 casos, número de casos antes de iniciar e cancelamento.
- [Perguntas e respostas podem ter dados de clientes] → a auditoria registra só ids, sem textos, e o guia avisa.
- [Documentos alterados entre duas avaliações mudam o resultado] → a avaliação guarda, de cada base, o número de documentos e de trechos, e a comparação avisa quando diferem.

## Migration Plan

A `V9` só cria tabelas. Voltar à versão anterior as deixa sem uso. A origem `eval` é um valor novo de um campo que a versão anterior já lê como texto.
