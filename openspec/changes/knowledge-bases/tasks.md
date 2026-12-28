# Tasks

## 1. Banco e disponibilidade

- [ ] 1.1 `KnowledgeAvailability` e a migração separada em `db/knowledge`, com `baselineOnMigrate=true` e `baselineVersion=0` (design D2 e D3). Verificar com Testcontainers: banco já migrado pela migração principal e com dados, conferindo que as tabelas das bases foram criadas e que a `V1` consta como aplicada; segundo início sem nova migração; `postgres:17` sem a extensão, usuário sem permissão, e extensão criada depois com novo início
- [ ] 1.2 `GET /knowledge-bases/status` e o erro `knowledge_unavailable`. Verificar com testes de API em `memory` e em PostgreSQL

## 2. Embeddings

- [ ] 2.1 `embeddingModel` nos provedores `openai-compatible` e `gemini` (D5). Verificar com servidor HTTP falso: lotes, tokens, tipo de entrada, chave recusada, tempo esgotado e Anthropic recusado
- [ ] 2.2 Lista curada de modelos e preços, conferida na documentação dos provedores, e `AGENT_EMBEDDING_MODEL` com a escolha padrão. Verificar com testes de cada caso de "Modelo de embedding da base"; documentar em `docs/guide/configuration.md` e `providers.md` (EN e PT)
- [ ] 2.3 Evento `embedding_call` com custo e a soma em `GET /usage/costs`, em memória e PostgreSQL (D11). Verificar com os cenários de `usage-costs` e `audit-log`
- [ ] 2.4 `KnowledgeStore` com a busca exata (D4). Verificar ordem, filtro por base e cascata, e medir com trechos de 1.536 dimensões:
  - 1 base cheia (20.000 trechos), 5 (100.000) e o máximo de 10 (200.000);
  - cada tamanho com uma busca por vez e com 10 simultâneas;
  - registrar mediana e percentil 95 no design. Com percentil 95 acima de 500 ms, parar e propor um limite de bases por assistant ou a revisão da D4;
  - conferir antes o espaço em disco: só os vetores de 200.000 trechos ocupam cerca de 1,2 GB

## 3. Indexação

- [ ] 3.1 Leitura por páginas no `PdfReader` com limites por parâmetro, sem mudar a do chat (D8). Verificar com PDFs de texto, misto, escaneado, protegido e de 501 páginas, e com os testes atuais do chat sem alteração
- [ ] 3.2 Tipo pelo conteúdo e leitura de TXT e Markdown em UTF-8. Verificar com imagem renomeada, texto com BOM e texto em outra codificação
- [ ] 3.3 Divisão por tokens mantendo a página (D7). Verificar tamanhos, sobreposição e número da página
- [ ] 3.4 Fila de indexação com gravação atômica, limites, retomada ao iniciar, contador de tentativas e descarte de documento apagado (D8). Verificar com os cenários de "Indexação em segundo plano", "Limite de interrupções" e "Limites de indexação", incluindo falha do provedor no meio
- [ ] 3.5 Medir o recall@5 com 20 a 30 perguntas e a passagem esperada de cada uma, em três grupos: diretas, sinônimos e códigos de produto (D12). Conjunto fictício e script versionados, executados com um provedor real. Verificar que duas execuções dão o mesmo resultado e registrar os números no design

## 4. API própria

- [ ] 4.1 `KnowledgeService` e as rotas de bases, com a retirada da base dos assistants ao apagar. Verificar com testes de API dos cenários de cadastro, edição e remoção
- [ ] 4.2 Rotas de documentos: multipart até 20 MB, texto colado, lista, nova tentativa e remoção. Verificar com testes de API, incluindo 413 no formato de erro do servidor
- [ ] 4.3 Eventos de alteração na auditoria. Verificar que nenhum contém nome de arquivo nem conteúdo
- [ ] 4.4 Documentar as rotas em `docs/collection/generate.py` e regenerar. Verificar que os `$ref` do `openapi.yaml` resolvem

## 5. Assistant e busca pelo modelo

- [ ] 5.1 Campo `fileSearch` em `Assistant` e `Run`, `file_search` e `tool_resources` em `/v1/assistants` (D10). Verificar com os cenários de `v1-assistants`, a leitura de assistants salvos antes e a leitura do novo formato pela versão anterior
- [ ] 5.2 `KnowledgeTools` e `KnowledgeSelection` no motor (D9). Verificar com o modelo falso em `/v1`, `/chat`, Telegram e WhatsApp: busca, resultado com página, nada encontrado, falha do provedor, modelo sem tools e isolamento entre assistants
- [ ] 5.3 Nome reservado no catálogo, nos fluxos e no gerador de tools. Verificar com os cenários de `internal-tools`
- [ ] 5.4 `file_search` na run e recusa de vector stores por thread. Verificar com os cenários de `v1-assistants` e `v1-threads-messages`

## 6. Compatibilidade com a OpenAI

- [ ] 6.1 `/v1/files`. Verificar com testes de contrato e fixtures no formato da documentação da OpenAI
- [ ] 6.2 `/v1/vector_stores`, arquivos, lotes e busca. Verificar com testes de contrato dos cenários de `v1-vector-stores`
- [ ] 6.3 Script com o SDK oficial em Python: enviar arquivos com `upload_and_poll`, criar o assistant, conversar e apagar. Verificar executando contra o servidor local
- [ ] 6.4 Atualizar o guia da Assistants API (EN e PT) e a coleção, com o que não é suportado: `annotations`, thread, anexos, filtros e expiração. Verificar os exemplos executando-os

## 7. Painel

- [ ] 7.1 Usos de `t.function` ignoram outros tipos sem removê-los (sidebar, editor, criação guiada e gerador). Verificar com Vitest: tirar, editar e gerar uma tool mantém `file_search`
- [ ] 7.2 Tela Knowledge: bases, criação com modelos sugeridos, edição, remoção e estado indisponível. Verificar com Vitest e no navegador, em `memory` e em PostgreSQL
- [ ] 7.3 Documentos: envio múltiplo, arrastar, texto colado, estado, nova tentativa e remoção; aviso sobre canais públicos. Verificar no navegador os cenários de "Documentos no painel"
- [ ] 7.4 Busca de teste. Verificar no navegador
- [ ] 7.5 Seção Knowledge no editor de assistant e `search_knowledge` no log da run. Verificar no navegador os cenários de "Bases no editor de assistant" e "Busca no log da run"
- [ ] 7.6 Conferir as tabelas novas na aba Databases: embeddings e arquivos não podem travar a tela. Verificar com uma base de 1.000 trechos

## 8. Documentação e verificação integrada

- [ ] 8.1 Guia `docs/guide/knowledge-bases.md` (EN e PT), segurança, README, roadmap e nota sobre a mudança de `vector_store_ids`. Verificar os comandos e os links internos
- [ ] 8.2 Rodar `openspec validate knowledge-bases --strict`, `./gradlew test` em `backend` e `npm test`, `npm run typecheck` e `npm run build` em `frontend`; tudo deve passar
- [ ] 8.3 Enviar um arquivo de quase 20 MB pelas duas imagens Docker. Verificar que o proxy não recusa e que a indexação termina
- [ ] 8.4 Teste real com um provedor de embeddings: PDF de verdade, pergunta no playground e num canal, e custo na página Costs

## Workflow follow-up

- Arquivar a change depois da revisão e do teste real.
