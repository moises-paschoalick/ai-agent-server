# knowledge-bases Specification

## Purpose

Bases de conhecimento: documentos do usuário indexados por significado, compartilhados entre assistants e consultados pelo modelo durante a conversa, em qualquer canal.

## Requirements

### Requirement: Disponibilidade das bases
As bases SHALL existir só com `AGENT_STORE=postgres` e a extensão `vector` no banco. `GET /knowledge-bases/status` SHALL responder `available`, `reason` (texto, ou `null` quando disponível) e `default_embedding_model`. Sem disponibilidade, as outras rotas de bases, arquivos e vector stores SHALL responder 400 com `code` `knowledge_unavailable` e o motivo.

#### Scenario: Armazenamento em memória
- **WHEN** o servidor usa `AGENT_STORE=memory` e o cliente envia `POST /knowledge-bases`
- **THEN** a resposta é 400 com `code` `knowledge_unavailable` e a mensagem diz que é preciso PostgreSQL

#### Scenario: Estado disponível
- **WHEN** o servidor usa PostgreSQL com pgvector e um provedor com embeddings configurado
- **THEN** `GET /knowledge-bases/status` traz `available` `true`, `reason` `null` e o modelo padrão

### Requirement: Cadastro de base
`POST /knowledge-bases` SHALL criar uma base com `name` (obrigatório, até 100 caracteres), `description` (até 500) e `embedding_model` (`provedor:modelo`, opcional). A resposta traz `id` (`vs_` e 24 caracteres alfanuméricos), as contagens de documentos por estado, o total de trechos e os assistants que usam a base. Nome repetido SHALL responder 409.

#### Scenario: Base criada
- **WHEN** o cliente envia `{"name":"Catálogo"}`
- **THEN** a resposta é 201 com um `id` `vs_...`, o modelo de embedding padrão e nenhum documento

#### Scenario: Nome repetido
- **WHEN** já existe a base "Catálogo" e o cliente cria outra com o mesmo nome
- **THEN** a resposta é 409

### Requirement: Modelo de embedding da base
O modelo SHALL ser conferido com uma chamada real na criação da base e SHALL NOT mudar depois. Sem `embedding_model`, vale `AGENT_EMBEDDING_MODEL`; sem ela, o modelo sugerido do primeiro provedor ativo entre `openai` e `gemini`. Sem modelo utilizável, ou com a conferência recusada, a resposta SHALL ser 400 com `param` `embedding_model`.

#### Scenario: Provedor sem embeddings
- **WHEN** o cliente cria uma base com `embedding_model` `anthropic:claude-sonnet-5-6`
- **THEN** a resposta é 400 com `param` `embedding_model` e a mensagem diz que o provedor não tem embeddings

#### Scenario: Nenhum modelo padrão
- **WHEN** só o provedor `anthropic` está ativo, `AGENT_EMBEDDING_MODEL` está vazia e o cliente cria uma base sem `embedding_model`
- **THEN** a resposta é 400 e a mensagem cita `AGENT_EMBEDDING_MODEL`

#### Scenario: Troca recusada
- **WHEN** o cliente envia `PATCH /knowledge-bases/{id}` com outro `embedding_model`
- **THEN** a resposta é 400 e a base não muda

### Requirement: Consulta e edição de base
O sistema SHALL listar as bases, consultar uma por id e alterar `name` e `description` com `PATCH`. Id inexistente SHALL responder 404.

#### Scenario: Trocar a descrição
- **WHEN** o cliente envia `PATCH /knowledge-bases/{id}` com `{"description":"Preços e produtos"}`
- **THEN** a resposta traz a nova descrição, com nome e documentos iguais

### Requirement: Remoção de base
Apagar uma base SHALL apagar os documentos indexados e tirar a base dos assistants que a usam. Os arquivos que nenhuma outra base usa e que foram enviados por `/knowledge-bases` também são apagados; os enviados por `/v1/files` permanecem.

#### Scenario: Base em uso
- **WHEN** o cliente apaga "Catálogo", ligada ao assistant "Loja" junto de "Políticas"
- **THEN** a base deixa de existir e "Loja" continua ligado só a "Políticas"

### Requirement: Envio de documento
`POST /knowledge-bases/{id}/documents` SHALL aceitar um arquivo multipart (PDF, TXT ou Markdown, até 20 MB) ou o JSON `{"name","text"}`. O tipo SHALL ser conferido pelo conteúdo, e texto SHALL estar em UTF-8. A resposta é 202 com o documento em `in_progress`. Tipo não aceito SHALL responder 400, e arquivo acima do limite, 413.

#### Scenario: PDF enviado
- **WHEN** o cliente envia `catalogo.pdf`
- **THEN** a resposta é 202 com `id` `file-...`, o nome, o tamanho e `status` `in_progress`

#### Scenario: Arquivo com extensão trocada
- **WHEN** o cliente envia uma imagem com o nome `catalogo.pdf`
- **THEN** a resposta é 400 e nada é gravado

#### Scenario: Texto colado
- **WHEN** o cliente envia `{"name":"Horários","text":"Aberto das 9h às 18h"}`
- **THEN** a resposta é 202 e o texto é indexado como documento

### Requirement: Indexação em segundo plano
A indexação SHALL acontecer depois da resposta e levar o documento a `completed` ou `failed`. Um documento `failed` SHALL trazer `error` com o motivo em texto simples, sem dados do provedor. Só documentos `completed` SHALL aparecer nas buscas, e um documento nunca fica indexado pela metade.

#### Scenario: Documento pronto
- **WHEN** a indexação de `catalogo.pdf` termina
- **THEN** o documento fica `completed`, com a quantidade de trechos e de tokens

#### Scenario: Provedor fora do ar
- **WHEN** o provedor de embeddings recusa a chamada no meio da indexação
- **THEN** o documento fica `failed` com o motivo e nenhum trecho dele aparece nas buscas

#### Scenario: Reinício no meio
- **WHEN** o servidor reinicia com um documento em `in_progress`
- **THEN** a indexação dele recomeça sozinha e termina em `completed` ou `failed`

### Requirement: Limite de interrupções
Um documento cuja indexação foi interrompida 3 vezes por queda do servidor SHALL ficar `failed`, com o motivo, em vez de voltar à fila. Esperar na fila e o desligamento normal do servidor SHALL NOT contar. A nova tentativa manual SHALL zerar a contagem.

#### Scenario: Documento que derruba o servidor
- **WHEN** o servidor cai pela terceira vez enquanto indexa o mesmo documento e inicia de novo
- **THEN** o documento fica `failed`, a mensagem diz que a indexação foi interrompida 3 vezes, e os outros documentos seguem na fila

#### Scenario: Desligamento normal
- **WHEN** o servidor é desligado normalmente quatro vezes durante a indexação de um documento
- **THEN** o documento volta à fila a cada início

#### Scenario: Contagem zerada
- **WHEN** o cliente pede nova tentativa de um documento que falhou por interrupções
- **THEN** ele volta a `in_progress` e pode ser interrompido de novo até 3 vezes

### Requirement: Limites de indexação
Um documento SHALL ter até 500 páginas e 1.000.000 de caracteres, e uma base, até 20.000 trechos. Acima disso o documento SHALL ficar `failed` com o limite na mensagem, sem ser cortado.

#### Scenario: Documento longo demais
- **WHEN** o cliente envia um PDF com 620 páginas
- **THEN** o documento fica `failed` e a mensagem cita as 620 páginas e o limite de 500

### Requirement: Limite de trechos por assistant
O limite SHALL ser de 40.000 trechos por assistant, somando os documentos `completed` das bases ligadas, e SHALL ser configurável em `AGENT_KNOWLEDGE_MAX_CHUNKS`. Um documento novo numa base já ligada SHALL ser aceito mesmo quando um assistant passa do limite, e a busca dele SHALL continuar em todos os trechos. `GET /knowledge-bases/status` SHALL trazer o limite em `max_chunks_per_assistant`, e as respostas de base SHALL trazer, para cada assistant que a usa, a soma em `chunks` e `over_limit`.

#### Scenario: Base compartilhada cresce
- **WHEN** "Interno" soma 39.900 trechos e o cliente envia para "Políticas", ligada a ele, um documento de 400 trechos
- **THEN** o documento fica `completed`
- **AND** `GET /knowledge-bases/{id}` de "Políticas" traz "Interno" com `chunks` 40300 e `over_limit` `true`

#### Scenario: Busca acima do limite
- **WHEN** "Interno" está acima do limite e a resposta está no último documento enviado
- **THEN** a busca encontra o trecho desse documento

### Requirement: Páginas escaneadas
Páginas sem texto SHALL ficar fora do índice, e o documento SHALL trazer `skipped_pages` com a quantidade e `skipped_page_numbers` com os números, mostrados no painel. Um PDF sem nenhum texto SHALL ficar `failed`, com a explicação de que é escaneado.

#### Scenario: PDF misto
- **WHEN** um PDF tem 10 páginas, 2 delas escaneadas
- **THEN** o documento fica `completed` com `skipped_pages` 2 e os números das duas em `skipped_page_numbers`

#### Scenario: PDF escaneado
- **WHEN** todas as páginas do PDF são imagens
- **THEN** o documento fica `failed` e a mensagem diz que o PDF é escaneado

### Requirement: Gestão de documentos
O sistema SHALL listar os documentos de uma base, repetir a indexação de um documento `failed` com `POST /knowledge-bases/{id}/documents/{documentId}/retry` e remover um documento. Repetir um documento que não está `failed` SHALL responder 409. Um documento removido SHALL deixar de aparecer nas buscas na hora.

#### Scenario: Nova tentativa
- **WHEN** um documento falhou porque a chave do provedor era inválida, a chave foi corrigida e o cliente pede nova tentativa
- **THEN** o documento volta a `in_progress` sem novo envio e termina `completed`

#### Scenario: Documento removido
- **WHEN** o cliente remove `catalogo.pdf` e o modelo busca um assunto que só estava nele
- **THEN** a busca não devolve nenhum trecho de `catalogo.pdf`

### Requirement: Ferramenta de busca do assistant
Uma execução com assistant que tem `file_search` e ao menos uma base SHALL oferecer ao modelo a ferramenta `search_knowledge`, com o argumento `query`, em `/v1`, `/chat` e canais. A descrição dela SHALL citar o nome e a descrição das bases ligadas. Uma execução sem assistant, ou com assistant sem bases, SHALL NOT recebê-la.

#### Scenario: Pergunta pelo WhatsApp
- **WHEN** o assistant do canal usa "Catálogo", e o contato pergunta o preço de um produto do catálogo
- **THEN** o modelo pode chamar `search_knowledge`, a busca roda no servidor e a resposta segue para o contato sem ação do cliente

#### Scenario: Chat sem assistant
- **WHEN** existem bases e o cliente envia `POST /chat` sem `assistant_id`
- **THEN** o modelo não recebe `search_knowledge`

### Requirement: Resultado da busca
A busca SHALL devolver ao modelo os trechos mais próximos da pergunta entre as bases do assistant, do mais ao menos relevante, cada um com o nome do documento, a página (em PDF) e a nota de 0 a 1. O padrão é 5 trechos. O texto SHALL avisar que os trechos são conteúdo de referência, e não instruções.

#### Scenario: Trecho de PDF
- **WHEN** o modelo busca "prazo de troca" e a resposta está na página 4 de `politicas.pdf`
- **THEN** o resultado traz o trecho com `politicas.pdf`, a página 4 e a nota

#### Scenario: Nada encontrado
- **WHEN** as bases do assistant não têm documentos `completed`
- **THEN** o resultado diz que nada foi encontrado, e a conversa segue

### Requirement: Falha da busca
Uma falha ao buscar SHALL voltar ao modelo como resultado de erro em texto simples, sem interromper a execução nem expor dados do provedor.

#### Scenario: Provedor fora do ar na busca
- **WHEN** o provedor de embeddings não responde durante uma busca
- **THEN** o resultado da ferramenta começa com `Error:` e o modelo ainda responde

### Requirement: Modelo sem tools com bases
Uma execução com bases ligadas e um modelo que não aceita tools SHALL falhar com o erro já usado para tools não suportadas, em vez de responder sem os documentos.

#### Scenario: Modelo que recusa tools
- **WHEN** o assistant usa "Catálogo" e o modelo dele não aceita tools
- **THEN** a run termina `failed` com `tools_not_supported`

### Requirement: Isolamento entre assistants
A busca SHALL consultar só as bases ligadas ao assistant da execução, qualquer que seja o argumento enviado pelo modelo.

#### Scenario: Base de outro assistant
- **WHEN** "Loja" usa "Catálogo", "Interno" usa "Salários", e um contato de "Loja" pede os salários
- **THEN** nenhuma busca de "Loja" devolve trechos de "Salários"
