# Design

## Context

Motivação e escopo em `proposal.md`. O que condiciona o desenho:

- `InternalToolExecutor` oferece ferramentas com definição fixa. `search_knowledge` depende das bases do assistant, como as tools de fluxo dependem da seleção (`FlowTools` e `FlowToolSelection`).
- `Assistant.tools` só guarda `function`, e vários pontos usam `t.function().name()` sem conferir nulo, no backend e no painel.
- `/v1`, `/chat` e canais passam por `AssistantToolPolicy.resolve`, chamado em `ChatService` e `RunWorker`.
- `PdfReader` corta o texto em 100.000 caracteres e recusa mais de 100 páginas, limites pensados para uma mensagem de chat.
- A descoberta descarta modelos de embedding, então `ModelPrices` não conhece o preço deles.
- `PostgresDatabase` roda o Flyway ao criar o pool: um erro de migração impede o servidor de subir.
- `vector.control` da imagem `pgvector/pgvector:pg17` (0.8.7) não tem `trusted`: criar a extensão exige superusuário ou permissão dada pelo provedor do banco.
- Os proxies aceitam corpos de 30 MB; o multipart do Spring tem limite padrão menor e precisa ser configurado.

## Goals / Non-Goals

**Goals:**
- Uma implementação só para a API própria e para `/v1`.
- A mesma busca em todos os canais, sem código por canal.
- Quem não usa RAG não é afetado, inclusive com PostgreSQL sem pgvector.

**Non-Goals:**
- Armazenamento vetorial em memória ou externo.
- Várias instâncias do servidor indexando ao mesmo tempo.
- Trocar o modelo de embedding de uma base existente.

## Decisions

### D1. Uma base é um vector store
`/knowledge-bases` e `/v1/vector_stores` usam o mesmo `KnowledgeService`, com ids `vs_` e `file-`. As diferenças ficam nos controllers: formato dos objetos, nome único só na API própria e o envio do arquivo numa chamada só.

*Alternativa:* modelos separados com conversão. Recusada: duplicaria indexação e exclusão, e uma base criada de um lado não apareceria no outro.

### D2. Migração separada e opcional
As tabelas ficam em `db/knowledge`, com histórico próprio no Flyway (`flyway_knowledge_history`), executado depois da migração principal. Antes, o servidor verifica a extensão e tenta `CREATE EXTENSION IF NOT EXISTS vector`. Se faltar ou for negada, guarda o motivo em `KnowledgeAvailability` e segue. A cada início tenta de novo.

Esse Flyway sempre encontra um schema com tabelas, as da migração principal, e sem o histórico dele. Por isso usa `baselineOnMigrate=true` com `baselineVersion=0`: sem o primeiro, a migração falha; com a versão padrão (1), a `V1` seria marcada como aplicada e as tabelas não seriam criadas.

*Alternativa:* uma `V9` na migração principal. Recusada: derrubaria quem usa um PostgreSQL sem pgvector e disputaria o número com outras branches.

### D3. Tabelas
- `knowledge_bases`: id, nome, descrição, modelo de embedding, dimensão, metadata, data.
- `knowledge_files`: id, nome, tipo, tamanho, bytes, origem (`panel` ou `v1`), data.
- `knowledge_documents`: base e arquivo (chave primária), estado, erro, tentativas, páginas puladas, tokens, divisão usada, lote, data.
- `knowledge_chunks`: base, arquivo, posição, página, texto, `embedding halfvec` (D4). Apagar o documento apaga os trechos em cascata.

Os bytes originais ficam guardados para `GET /v1/files/{id}/content` e para a nova tentativa.

### D4. Busca exata, com JDBC direto
A coluna `embedding` não tem dimensão fixa, porque cada base escolhe o modelo. A consulta filtra pelas bases, com índice comum em `base_id`, e ordena por distância de cosseno. A ordem é exata, sem a perda de um índice aproximado.

Os vetores ficam em `halfvec` (metade da precisão e do espaço), na própria linha: `STORAGE MAIN` só os tira dela quando não cabem na página, enquanto o texto do trecho vai para fora. Na medição abaixo, isso foi muito mais rápido que `vector`, que o PostgreSQL guarda fora da linha. A busca continua exata sobre os valores guardados.

O custo cresce com o total de trechos do assistant, não de uma base. O limite é de 40.000 trechos por assistant, somando os documentos `completed` das bases ligadas, configurável em `AGENT_KNOWLEDGE_MAX_CHUNKS`:
- Ligar uma base que passe do limite é recusado com 400.
- Um documento novo numa base já ligada não é recusado por causa desse limite. Se um assistant passar do limite, ele continua buscando em todos os trechos, e a API própria e o painel avisam. Recusar o documento deixaria um assistant cheio travar a base para os outros.
- O teto continua sendo o de 10 bases de 20.000 trechos, 200.000 no total.

O critério é o percentil 95 da consulta ao banco em até 500 ms com 40.000 trechos e 10 buscas simultâneas, sem contar a chamada de embedding. Acima do limite, os tempos são só registrados, para o guia.

*Alternativas:*
- HNSW: aproximado, exige um índice por dimensão (até 2.000 em `vector`) e perde resultados com filtro. É a opção a rever se 40.000 trechos por assistant forem pouco. Não foi medido.
- Limite menor de bases por assistant: mais simples, mas impede várias bases pequenas.
- Coluna `vector`: precisão inteira, mas não atende ao critério nem com uma base cheia (medição abaixo).
- `PgVectorEmbeddingStore` do LangChain4j: dependência nova, com tabela própria de dimensão fixa e sem transação junto do estado do documento. O projeto já usa `JdbcClient`.

*Medição de 2026-12-28, que levou a esta decisão.* PostgreSQL 17 com pgvector em contêiner, máquina de 8 núcleos e 11 GB, vetores aleatórios de 1.536 dimensões, 5 resultados, rodadas de 6 a 12 s. Tempos em mediana / percentil 95.

Com a coluna `vector`, a primeira versão desta decisão. O teste parou em 5 bases, já acima do critério; 10 bases não foram medidas, e parte da rodada dividiu a máquina com uma compilação:

| Trechos | 1 busca | 10 simultâneas |
| --- | --- | --- |
| 20.000 | 316 / 357 ms | 998 / 1.145 ms |
| 100.000 | 1.216 / 3.573 ms (7 buscas) | não medido |

Com `halfvec` (metade do espaço) gravado na própria linha (`STORAGE PLAIN`), ainda com busca exata e sem outra carga:

| Trechos | 1 busca | 10 simultâneas |
| --- | --- | --- |
| 10.000 | 18 / 20 ms | 37 / 81 ms |
| 20.000 | 34 / 37 ms | 76 / 144 ms |
| 50.000 | 71 / 84 ms | 381 / 829 ms |
| 100.000 | 91 / 99 ms | 494 / 1.027 ms |

Numa rodada separada de `halfvec`, com outra carga na máquina, 40.000 trechos deram 292 / 318 ms e 60.000 deram 452 / 500 ms, com 10 simultâneas.

*Medição do esquema final, no mesmo dia (tarefa 2.4): critério atendido.* Tabela da `V1`, `halfvec` com `STORAGE MAIN`, sem outra carga, rodadas de 8 s:

| Trechos | Dimensões | 1 busca | 10 simultâneas |
| --- | --- | --- | --- |
| 20.000 | 1.536 | 30 / 34 ms | 70 / 128 ms |
| **40.000** | 1.536 | 72 / 84 ms | **182 / 255 ms** |
| **40.000** | 3.072 | 114 / 129 ms | **325 / 426 ms** |
| 100.000 | 1.536 | 86 / 109 ms | 485 / 1.027 ms |
| 200.000 | 1.536 | 176 / 213 ms | 831 / 2.004 ms |

### D5. Modelos de embedding por provedor
`LlmProvider` ganha `embeddingModel(nome)`, que por padrão recusa. `openai-compatible` usa `OpenAiEmbeddingModel`, e `gemini`, `GoogleAiEmbeddingModel`. As chamadas usam `EmbeddingRequest` com tipo de entrada pergunta ou documento só quando o modelo declara suporte. O Anthropic não tem embeddings.

Uma lista curada traz os modelos sugeridos e seus preços, como já existe para áudio. Os nomes e preços são conferidos na documentação dos provedores durante a implementação. Fora da lista, o custo é desconhecido.

A conferência na criação embute um texto curto: valida chave e modelo e descobre a dimensão.

### D6. Um modelo de embedding por assistant
Notas de modelos diferentes não são comparáveis, então as bases de um assistant devem usar o mesmo modelo. A regra dá erro ao salvar, em vez de ordenar mal em silêncio.

### D7. Divisão do texto
`DocumentSplitters.recursive` com contagem de tokens da OpenAI (aproximada para outros provedores), por página nos PDFs para manter o número da página. Padrão: 600 tokens com sobreposição de 100. O `auto` da OpenAI usa 800 e 400, o que repete metade do texto entre trechos e encarece cada resposta.

### D8. Indexação
Um executor com 2 threads lê o arquivo, divide, gera os embeddings em lotes e, numa transação só, grava os trechos e marca `completed`. Antes de gravar, confere se o documento ainda existe: apagado no meio, o resultado é descartado.

Ao iniciar, o servidor recoloca na fila os documentos `in_progress`. Para um documento que derruba o servidor não voltar para sempre:
- `attempts` sobe e é gravado antes de o trabalho começar, então conta mesmo quando o processo morre; esperar na fila não conta.
- Um desligamento normal devolve a tentativa: publicar versões não esgota o contador.
- No início, um documento `in_progress` com 3 tentativas vira `failed`, com o motivo.
- A nova tentativa manual zera o contador.

`PdfReader` ganha uma leitura por páginas com limites por parâmetro; a do chat continua igual, com as mesmas proteções de tempo e memória.

### D9. Ferramenta por execução
`KnowledgeTools`, no molde de `FlowTools`, recebe uma `KnowledgeSelection` (bases, máximo de resultados, nota mínima) no `RunConfig` e devolve a definição com os nomes das bases. As bases vêm sempre da seleção, nunca do argumento do modelo. O `kind` na auditoria e nos passos é `internal`, e o passo continua no formato `function`.

Com bases ligadas, o motor trata a execução como de tools obrigatórias: um modelo que as recusa falha com `tools_not_supported`.

### D10. `file_search` fora da lista de functions
`Assistant` e `Run` ganham um campo `fileSearch` (opções e ids das bases), e `tools` continua só com `function`. As respostas do `/v1` juntam `{"type":"file_search"}` à lista. Assim nenhum uso de `function()` precisa mudar no backend. No painel, a tool chega na lista e os usos de `t.function` passam a ignorar outros tipos sem removê-los.

### D11. Custos
O evento `embedding_call` guarda tokens e custo, e as consultas de custo passam a contar `llm_call` e `embedding_call`. O custo mostrado em cada resposta continua só o das chamadas ao modelo de chat; o da thread inclui as buscas.

### D12. Medida de qualidade
Um conjunto fixo de documentos fictícios e de 20 a 30 perguntas, cada uma com a passagem esperada, mede o recall@5: a parte das perguntas em que a passagem aparece entre os 5 trechos devolvidos. A passagem é identificada pelo texto, e não pela posição do trecho, para o conjunto continuar válido se a divisão mudar. As perguntas se dividem em diretas, sinônimos e códigos de produto, com um resultado por grupo. Os documentos somam ao menos 200 trechos, porque com poucos quase tudo cabe entre os 5 primeiros.

A medida chama um provedor real, então é um script executado à mão, fora do CI.

| Data | Modelo | Perguntas | Diretas | Sinônimos | Códigos | Total |
| --- | --- | --- | --- | --- | --- | --- |
| 2026-12-28 | `openai:text-embedding-3-small` | 28 | 10/10 (100%) | 8/9 (89%) | 0/9 (0%) | 18/28 (64%) |

O script é `tools/knowledge-recall/recall.py`. O conjunto tem 24 documentos e 260 trechos: 6 de políticas da loja, escritos à mão, e um catálogo de 324 produtos gerado sempre igual. Os produtos de uma categoria e os códigos são parecidos de propósito (4520, 4502, 4250). Duas execuções deram o mesmo resultado, pergunta por pergunta.

Nos códigos, a busca traz quase sempre a categoria certa, mas com produtos de código vizinho: o trecho certo aparece da 7ª posição em diante ou fica fora das 50 primeiras. Aumentar `max_num_results` não resolve. O assistant pode receber a ficha de outro produto, então a busca híbrida tem prioridade alta para catálogos com código. Os números valem para comparar versões da busca neste conjunto, e não como previsão para documentos reais.

O resultado decide a prioridade da busca híbrida (palavra exata e significado, combinadas por RRF), registrada no roadmap como próxima change.

## Risks / Trade-offs

- [Quem conversa com o assistant pode extrair o conteúdo das bases] → aviso na tela, no guia e em `docs/security.md`: não ligar documentos internos a canais públicos.
- [Um documento pode conter instruções para o modelo] → os trechos vêm marcados como referência, o que reduz o risco e não o elimina; documentado.
- [Resultados ficam no histórico e são reenviados a cada mensagem] → 5 trechos de 600 tokens por padrão (até cerca de 3.000 tokens por busca), ajustáveis em `max_num_results`.
- [Códigos e nomes exatos são mal encontrados por significado] → medido na tarefa 3.5 (nenhum dos 9 códigos encontrado entre os 5 primeiros) e documentado; a busca de teste mostra o problema antes do uso, e a busca híbrida é a próxima change.
- [Clientes que hoje enviam `vector_store_ids` da OpenAI passam a receber 400] → a mensagem cita o id; registrado nas notas da versão.
- [Um documento sadio que era indexado junto de outro que derruba o servidor também gasta tentativas] → a nova tentativa manual zera o contador.
- [Uma base que cresce deixa lentos os assistants acima de 40.000 trechos] → aviso no painel e na API própria; o limite é configurável, porque depende da máquina.
- [Os arquivos aumentam o banco e os backups] → 20 MB por arquivo e tamanho visível na tela.
- [Uma tool existente chamada `search_knowledge` deixa de ir ao cliente] → registrado nas notas da versão.

## Migration Plan

1. Publicar: a migração separada cria as tabelas quando a extensão está disponível.
2. Em banco sem permissão, um administrador executa `CREATE EXTENSION vector;` e reinicia o servidor.
3. Voltar à versão anterior: as tabelas novas ficam sem uso, e assistants com `file_search` funcionam sem a busca, desde que a leitura antiga ignore o campo `fileSearch` (conferido na tarefa 5.1).
