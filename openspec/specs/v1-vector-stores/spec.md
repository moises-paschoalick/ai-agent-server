# v1-vector-stores Specification

## Purpose

Arquivos e vector stores no formato da OpenAI, para que clientes da Assistants API enviem e consultem documentos sem mudar o código. São as mesmas bases de `knowledge-bases`.

## Requirements

### Requirement: Arquivos no /v1
O sistema SHALL oferecer `POST /v1/files` (multipart com `file` e `purpose` `assistants`), a listagem, a consulta, `GET /v1/files/{id}/content` e a remoção, com o objeto `file` da OpenAI e `id` `file-` seguido de 24 caracteres alfanuméricos. Valem os tipos e o limite de tamanho das bases. Outro `purpose` SHALL responder 400.

#### Scenario: Envio pelo SDK
- **WHEN** o cliente envia `faq.md` com `purpose` `assistants`
- **THEN** a resposta é 200 com `object` `file`, `bytes`, `filename` `faq.md` e `purpose` `assistants`

#### Scenario: Purpose não suportado
- **WHEN** o cliente envia um arquivo com `purpose` `fine-tune`
- **THEN** a resposta é 400 com `param` `purpose`

#### Scenario: Arquivo removido
- **WHEN** o cliente apaga um arquivo que está em dois vector stores
- **THEN** ele some dos dois e das buscas

### Requirement: Vector stores
O sistema SHALL criar, listar, consultar, alterar (`name` e `metadata`) e remover vector stores em `/v1/vector_stores`, com o objeto da OpenAI (`file_counts`, `usage_bytes`, `status`, `metadata`). A criação aceita `file_ids` e `chunking_strategy` e usa o modelo de embedding padrão. `expires_after` é ignorado e volta `null`. Sem `name`, o nome é o próprio id; nomes repetidos são aceitos.

#### Scenario: Mesma base nas duas APIs
- **WHEN** o cliente cria o vector store "FAQ" em `/v1/vector_stores`
- **THEN** `GET /knowledge-bases` mostra a base "FAQ" com o mesmo id

#### Scenario: Criado com arquivos
- **WHEN** o cliente cria um vector store com dois `file_ids`
- **THEN** a resposta tem `status` `in_progress` e `file_counts.total` 2, e uma consulta depois da indexação traz `completed`

### Requirement: Remoção de vector store
Remover um vector store SHALL responder com o objeto `vector_store.deleted`, tirar o store dos assistants e manter os arquivos em `/v1/files`.

#### Scenario: Arquivos preservados
- **WHEN** o cliente remove um vector store com arquivos enviados por `/v1/files`
- **THEN** os arquivos continuam na listagem de `/v1/files`

### Requirement: Arquivos do vector store
`/v1/vector_stores/{id}/files` SHALL associar um arquivo por `file_id`, listar (com `filter` por estado), consultar e desassociar, com o objeto `vector_store.file`, `status` e `last_error` (`code` `unsupported_file`, `invalid_file`, `server_error` ou `rate_limit_exceeded`). Associar de novo um arquivo já presente SHALL devolver o existente. Desassociar não apaga o arquivo.

#### Scenario: Arquivo sem texto
- **WHEN** o cliente associa um PDF escaneado
- **THEN** a consulta traz `status` `failed` e `last_error` com `code` `invalid_file` e o motivo

### Requirement: Lotes de arquivos
`POST /v1/vector_stores/{id}/file_batches` SHALL associar até 100 arquivos de uma vez. A consulta do lote SHALL trazer `status` e `file_counts`, e `/files`, os arquivos dele. O cancelamento de lote não é oferecido e SHALL responder 404.

#### Scenario: Envio em lote pelo SDK
- **WHEN** o cliente cria um lote com 3 arquivos e consulta até terminar
- **THEN** `status` passa de `in_progress` a `completed` e `file_counts.completed` é 3

### Requirement: Divisão dos arquivos
`chunking_strategy` SHALL aceitar `auto` e `static`, com `max_chunk_size_tokens` de 100 a 4096 e `chunk_overlap_tokens` de até metade disso. `auto` usa trechos de 600 tokens com sobreposição de 100. O objeto do arquivo SHALL devolver os valores usados no formato `static`.

#### Scenario: Sobreposição inválida
- **WHEN** o cliente envia `max_chunk_size_tokens` 400 e `chunk_overlap_tokens` 300
- **THEN** a resposta é 400 com `param` `chunking_strategy`

### Requirement: Busca no vector store
`POST /v1/vector_stores/{id}/search` SHALL aceitar `query` (texto ou lista de textos), `max_num_results` (1 a 50, padrão 10) e `ranking_options.score_threshold`, e responder uma página de resultados com `file_id`, `filename`, `score`, `attributes` e `content`. `filters` SHALL responder 400.

#### Scenario: Busca simples
- **WHEN** o cliente busca "prazo de troca" com `max_num_results` 3
- **THEN** vêm até 3 resultados, do maior para o menor `score`

#### Scenario: Filtro não suportado
- **WHEN** o cliente envia `filters`
- **THEN** a resposta é 400 com `param` `filters`
