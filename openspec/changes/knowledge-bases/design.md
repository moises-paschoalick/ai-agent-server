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
- `knowledge_chunks`: base, arquivo, posição, página, texto, `embedding vector`. Apagar o documento apaga os trechos em cascata.

Os bytes originais ficam guardados para `GET /v1/files/{id}/content` e para a nova tentativa.

### D4. Busca exata, com JDBC direto
A coluna `embedding` não tem dimensão fixa, porque cada base escolhe o modelo. A consulta filtra pelas bases, com índice comum em `base_id`, e ordena por distância de cosseno. A ordem é exata, sem a perda de um índice aproximado.

O custo cresce com o total de trechos do assistant, não de uma base: 5 bases cheias são 100.000 trechos, e o máximo permitido (10 bases) são 200.000. A tarefa 2.4 mede os três tamanhos (1, 5 e 10 bases), sozinhos e com 10 buscas simultâneas. O critério é o percentil 95 da consulta ao banco em até 500 ms, sem contar a chamada de embedding. Acima disso, a implementação para, e a escolha é entre um limite menor de bases por assistant e a troca desta decisão.

*Alternativas:*
- HNSW: aproximado, exige um índice por dimensão (até 2.000 em `vector`) e perde resultados com filtro. É a opção a rever se a medição da tarefa 2.4 passar do critério.
- `PgVectorEmbeddingStore` do LangChain4j: dependência nova, com tabela própria de dimensão fixa e sem transação junto do estado do documento. O projeto já usa `JdbcClient`.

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
| a medir (tarefa 3.5) | | | | | | |

O resultado decide a prioridade da busca híbrida (palavra exata e significado, combinadas por RRF), registrada no roadmap como próxima change.

## Risks / Trade-offs

- [Quem conversa com o assistant pode extrair o conteúdo das bases] → aviso na tela, no guia e em `docs/security.md`: não ligar documentos internos a canais públicos.
- [Um documento pode conter instruções para o modelo] → os trechos vêm marcados como referência, o que reduz o risco e não o elimina; documentado.
- [Resultados ficam no histórico e são reenviados a cada mensagem] → 5 trechos de 600 tokens por padrão (até cerca de 3.000 tokens por busca), ajustáveis em `max_num_results`.
- [Códigos e nomes exatos são mal encontrados por significado] → medido na tarefa 3.5 e documentado; a busca de teste mostra o problema antes do uso, e a busca híbrida é a próxima change.
- [Clientes que hoje enviam `vector_store_ids` da OpenAI passam a receber 400] → a mensagem cita o id; registrado nas notas da versão.
- [Um documento sadio que era indexado junto de outro que derruba o servidor também gasta tentativas] → a nova tentativa manual zera o contador.
- [Os arquivos aumentam o banco e os backups] → 20 MB por arquivo e tamanho visível na tela.
- [Uma tool existente chamada `search_knowledge` deixa de ir ao cliente] → registrado nas notas da versão.

## Migration Plan

1. Publicar: a migração separada cria as tabelas quando a extensão está disponível.
2. Em banco sem permissão, um administrador executa `CREATE EXTENSION vector;` e reinicia o servidor.
3. Voltar à versão anterior: as tabelas novas ficam sem uso, e assistants com `file_search` funcionam sem a busca, desde que a leitura antiga ignore o campo `fileSearch` (conferido na tarefa 5.1).
