# Proposal

## Why

Um assistant só sabe o que está nas instructions e no que as tools devolvem. Para responder com base em um catálogo ou em uma política, é preciso colar o texto nas instructions e pagar por ele em toda mensagem. Quem vem da Assistants API também não consegue trazer assistants com `file_search`: o servidor os recusa com 400.

## What Changes

- **Bases de conhecimento:** documentos (PDF, TXT, Markdown ou texto colado) ficam em bases como "Catálogo" e "Políticas". Uma base serve a vários assistants, e cada documento é indexado uma vez por base.
- **Busca pelo modelo:** um assistant com base ligada ganha a ferramenta interna `search_knowledge`. O modelo decide quando buscar, e a busca aparece no log da run. Vale para `/v1`, `/chat`, Telegram e WhatsApp.
- **API própria:** rotas `/knowledge-bases` para bases, documentos e nova tentativa.
- **Compatibilidade com a OpenAI:** `/v1/files`, `/v1/vector_stores` (arquivos, lotes e busca), tool `file_search` e `tool_resources.file_search.vector_store_ids` no assistant. São as mesmas bases da API própria.
- **Painel:** tela Knowledge (bases, envio, estado de cada documento e busca de teste) e escolha das bases no editor de assistant.
- **Custos:** as chamadas de embedding entram na auditoria e em `GET /usage/costs`.
- **Mudança para clientes atuais:** `vector_store_ids` que não existem no servidor passam a responder 400. Hoje são ignorados, e o assistant responderia sem os documentos.

**Requer** PostgreSQL com pgvector (o do compose já tem). Sem isso o servidor continua funcionando, e o recurso aparece indisponível com o motivo.

**Fora do escopo:**
- sites, DOCX e planilhas;
- páginas escaneadas de PDF;
- busca híbrida, por palavra exata e por significado (próxima change, no roadmap);
- citações (`annotations`) nas mensagens;
- vector stores por thread e anexos de mensagem;
- filtros por atributo e expiração de vector stores.

## Capabilities

### New Capabilities

- `knowledge-bases`: bases, documentos, indexação, busca pelo modelo e API própria.
- `v1-vector-stores`: arquivos e vector stores no formato da OpenAI, sobre as mesmas bases.

### Modified Capabilities

- `v1-assistants`: aceita `file_search` e `tool_resources.file_search`, e recusa bases inexistentes.
- `v1-threads-messages`: recusa vector stores por thread em vez de ignorá-los.
- `internal-tools`: `search_knowledge` é oferecida pelas bases do assistant, não por declaração de function.
- `persistence`: armazenamento das bases e banco sem pgvector.
- `usage-costs`: custo das chamadas de embedding.
- `audit-log`: eventos de embedding e de alteração das bases.
- `web-frontend`: tela Knowledge e bases no editor de assistant.

## Impact

- **Backend:** pacote novo `knowledge`, provedores (`embeddingModel`), `AgentRunner`, `RunConfig`, `AssistantToolPolicy`, `Assistant`, `AssistantService`, `PdfReader`, custos e auditoria.
- **Banco:** extensão `vector` e tabelas novas, em migração separada da principal.
- **Dependências:** nenhuma nova; os módulos do LangChain4j já usados trazem os modelos de embedding.
- **Configuração:** `AGENT_EMBEDDING_MODEL` e `AGENT_KNOWLEDGE_MAX_CHUNKS` (opcionais) e envio multipart de até 20 MB.
- **Frontend:** tela nova, editor de assistant e leitura de tools que não são `function`.
- **Documentação:** guia novo (EN e PT), guia da Assistants API, configuração, segurança e coleção da API.
