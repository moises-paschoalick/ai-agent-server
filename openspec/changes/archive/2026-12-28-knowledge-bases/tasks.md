# Tasks

## 1. Banco e disponibilidade

- [x] 1.1 `KnowledgeAvailability` e a migração separada em `db/knowledge`, com `baselineOnMigrate=true` e `baselineVersion=0` (design D2 e D3). Verificar com Testcontainers: banco já migrado pela migração principal e com dados, conferindo que as tabelas das bases foram criadas e que a `V1` consta como aplicada; segundo início sem nova migração; `postgres:16-alpine` sem a extensão, usuário sem permissão, e extensão criada depois com novo início
- [x] 1.2 `GET /knowledge-bases/status` e o erro `knowledge_unavailable`. Verificar com testes de API em `memory` e em PostgreSQL

## 2. Embeddings

- [x] 2.1 `embeddingModel` nos provedores `openai-compatible` e `gemini` (D5). Verificar com servidor HTTP falso: lotes, tokens, tipo de entrada, chave recusada, tempo esgotado e Anthropic recusado
- [x] 2.2 Lista curada de modelos e preços, conferida na documentação dos provedores, e `AGENT_EMBEDDING_MODEL` com a escolha padrão. Verificar com testes de cada caso de "Modelo de embedding da base"; documentar em `docs/guide/configuration.md` e `providers.md` (EN e PT)
- [x] 2.3 Evento `embedding_call` com custo e a soma em `GET /usage/costs`, em memória e PostgreSQL (D11). Verificar com os cenários de `usage-costs` e `audit-log`
- [x] 2.4 `KnowledgeStore` com a busca exata (D4) e a coluna `embedding` da `V1` trocada para `halfvec` com `STORAGE MAIN`. Verificar ordem, filtro por base e cascata, e medir:
  - 20.000, 40.000, 100.000 e 200.000 trechos (1, 2, 5 e 10 bases cheias) de 1.536 dimensões, e 40.000 de 3.072;
  - cada caso com uma busca por vez e com 10 simultâneas, sem outra carga na máquina;
  - registrar mediana e percentil 95 no design. Com percentil 95 acima de 500 ms em 40.000 trechos, de qualquer das duas dimensões, parar e propor outro limite ou a revisão da D4. Acima de 40.000, só registrar;
  - conferir antes o espaço em disco: só os vetores de 200.000 trechos de 1.536 dimensões ocupam cerca de 600 MB

## 3. Indexação

- [x] 3.1 Leitura por páginas no `PdfReader` com limites por parâmetro, sem mudar a do chat (D8). Verificar com PDFs de texto, misto, escaneado, protegido e de 501 páginas, e com os testes atuais do chat sem alteração
- [x] 3.2 Tipo pelo conteúdo e leitura de TXT e Markdown em UTF-8. Verificar com imagem renomeada, texto com BOM e texto em outra codificação
- [x] 3.3 Divisão por tokens mantendo a página (D7). Verificar tamanhos, sobreposição e número da página
- [x] 3.4 Fila de indexação com gravação atômica, limites, retomada ao iniciar, contador de tentativas e descarte de documento apagado (D8). Verificar com os cenários de "Indexação em segundo plano", "Limite de interrupções" e "Limites de indexação", incluindo falha do provedor no meio
- [x] 3.5 Medir o recall@5 com 20 a 30 perguntas e a passagem esperada de cada uma, em três grupos: diretas, sinônimos e códigos de produto (D12). Conjunto fictício e script versionados, executados com um provedor real. Verificar que duas execuções dão o mesmo resultado e registrar os números no design

## 4. API própria

- [x] 4.1 `KnowledgeService` e as rotas de bases, com a retirada da base dos assistants ao apagar, os trechos por base e por assistant e `AGENT_KNOWLEDGE_MAX_CHUNKS`. Verificar com testes de API dos cenários de cadastro, edição, remoção e "Limite de trechos por assistant"; documentar a variável em `docs/guide/configuration.md` (EN e PT)
- [x] 4.2 Rotas de documentos: multipart até 20 MB, texto colado, lista, nova tentativa e remoção. Verificar com testes de API, incluindo 413 no formato de erro do servidor
- [x] 4.3 Eventos de alteração na auditoria. Verificar que nenhum contém nome de arquivo nem conteúdo
- [x] 4.4 Documentar as rotas em `docs/collection/generate.py` e regenerar. Verificar que os `$ref` do `openapi.yaml` resolvem

## 5. Assistant e busca pelo modelo

- [x] 5.1 Campo `fileSearch` em `Assistant` e `Run`, `file_search` e `tool_resources` em `/v1/assistants` (D10), com a recusa ao ligar uma base acima do limite de trechos (D4). Verificar com os cenários de `v1-assistants`, a leitura de assistants salvos antes e a leitura do novo formato pela versão anterior
- [x] 5.2 `KnowledgeTools` e `KnowledgeSelection` no motor (D9). Verificar com o modelo falso em `/v1`, `/chat`, Telegram e WhatsApp: busca, resultado com página, nada encontrado, falha do provedor, modelo sem tools e isolamento entre assistants
- [x] 5.3 Nome reservado no catálogo, nos fluxos e no gerador de tools. Verificar com os cenários de `internal-tools`
- [x] 5.4 `file_search` na run e recusa de vector stores por thread. Verificar com os cenários de `v1-assistants` e `v1-threads-messages`

## 6. Compatibilidade com a OpenAI

- [x] 6.1 `/v1/files`. Verificar com testes de contrato e fixtures no formato da documentação da OpenAI
- [x] 6.2 `/v1/vector_stores`, arquivos, lotes e busca. Verificar com testes de contrato dos cenários de `v1-vector-stores`
- [x] 6.3 Script com o SDK oficial em Python: enviar arquivos com `upload_and_poll`, criar o assistant, conversar e apagar. Verificar executando contra o servidor local
- [x] 6.4 Atualizar o guia da Assistants API (EN e PT) e a coleção, com o que não é suportado: `annotations`, thread, anexos, filtros e expiração. Verificar os exemplos executando-os

## 7. Painel

- [x] 7.1 Usos de `t.function` ignoram outros tipos sem removê-los (sidebar, editor, criação guiada e gerador). Verificar com Vitest: tirar, editar e gerar uma tool mantém `file_search`
- [x] 7.2 Tela Knowledge: bases, criação com modelos sugeridos, edição, remoção, estado indisponível e aviso de limite de trechos. Verificar com Vitest e no navegador, em `memory` e em PostgreSQL
- [x] 7.3 Documentos: envio múltiplo, arrastar, texto colado, estado, nova tentativa e remoção; aviso sobre canais públicos. Verificar no navegador os cenários de "Documentos no painel"
- [x] 7.4 Busca de teste. Verificar no navegador
- [x] 7.5 Seção Knowledge no editor de assistant e `search_knowledge` no log da run. Verificar no navegador os cenários de "Bases no editor de assistant", "Aviso de limite de trechos" e "Busca no log da run"
- [x] 7.6 Conferir as tabelas novas na aba Databases: embeddings e arquivos não podem travar a tela. Verificar com uma base de 1.000 trechos
- [x] 7.7 Seção Embeddings na página Costs e `embeddings` em `GET /usage/costs`, separados por uso (pedido no teste real). Verificar com o contrato da auditoria, em memória e PostgreSQL, com Vitest e no navegador
- [x] 7.8 Dizer quais páginas de um PDF ficaram de fora, na API e na tela (pedido no teste real), com a migração V2. Verificar com testes de leitura, store, API e migração, e no navegador com um livro

## 8. Documentação e verificação integrada

- [x] 8.1 Guia `docs/guide/knowledge-bases.md` (EN e PT), segurança, README, roadmap e nota sobre a mudança de `vector_store_ids`. Verificar os comandos e os links internos
- [x] 8.2 Rodar `openspec validate knowledge-bases --strict`, `./gradlew test` em `backend` e `npm test`, `npm run typecheck` e `npm run build` em `frontend`; tudo deve passar
- [x] 8.3 Enviar um arquivo de quase 20 MB pelas duas imagens Docker. Verificar que o proxy não recusa e que a indexação termina
- [ ] 8.4 Teste real com um provedor de embeddings: PDF de verdade, pergunta no playground e num canal, e custo na página Costs (feito no playground e em Costs; arquivada em 2026-12-28 sem a pergunta por um canal)

## Workflow follow-up

- Arquivar a change depois da revisão e do teste real.
