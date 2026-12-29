# Tasks

## 1. Serviço de transcrição

- [x] 1.1 Comparar os três serviços do design (D2) com 6 vídeos: legenda escrita, só automática, em português, com mais de 1 hora, sem legenda e removido. Registrar no design texto, idioma, título, tempo e custo de cada um, e confirmar a escolha. Precisa do `APIFY_TOKEN` do usuário, e o custo esperado fica abaixo de 0,20 dólar
- [x] 1.2 Cliente do Apify: pedido com teto de gasto, estado, resultado e interrupção (D4). Verificar com servidor HTTP falso: sucesso, sem legenda, token recusado, sem crédito, limite de execuções simultâneas (também 402), limite de uso, tempo esgotado e resposta em formato inesperado, conferindo que o token não aparece no log
- [x] 1.3 `APIFY_TOKEN` na configuração e no `SecretMasker`. Verificar com teste; documentar em `docs/guide/configuration.md` (EN e PT) e `.env.example`

## 2. Documento

- [x] 2.1 Leitura do link (D6). Verificar com testes de cada formato aceito, playlist, canal, host parecido e id inválido
- [x] 2.2 Migração `V3` e as operações no `KnowledgeStore` (D5). Verificar com Testcontainers, incluindo a migração sobre um banco com documentos e dois envios simultâneos do mesmo vídeo
- [x] 2.3 Etapa de busca do texto, com retomada, cobrança única e remoção durante a espera (D3). Verificar com os cenários de "Cobrança única", "Remoção durante a espera" e "Falhas do Apify", e que a indexação de outros documentos continua durante a espera
- [x] 2.4 `youtube_url` na rota de documentos, `source_url` na resposta e disponibilidade no status. Verificar com testes de API dos cenários de envio, repetido e sem token
- [x] 2.5 Evento de auditoria. Verificar que nenhum campo traz título, link ou texto
- [x] 2.6 Conferir `/v1/files` e `/v1/vector_stores` com um vídeo em andamento e com um pronto. Verificar com testes de contrato
- [x] 2.7 Rotas em `docs/collection/generate.py` e coleção regenerada. Verificar que os `$ref` do `openapi.yaml` resolvem

## 3. Painel

- [x] 3.1 **Add YouTube video**, link do vídeo na lista e botão desligado sem token. Verificar com Vitest e no navegador os cenários de "Vídeo do YouTube no painel"

## 4. Documentação e verificação integrada

- [x] 4.1 Seção de vídeos no guia das bases (EN e PT), com a criação do token, o custo e os direitos do autor, e nota em segurança. Verificar os comandos e os links internos
- [x] 4.2 Rodar `openspec validate youtube-documents --strict`, `./gradlew test` em `backend` e `npm test`, `npm run typecheck` e `npm run build` em `frontend`; tudo deve passar
- [x] 4.3 Teste real: um vídeo com legenda e um sem, pergunta no playground sobre o que foi dito, e o custo conferido na conta do Apify

## Workflow follow-up

- Arquivar depois da `knowledge-bases`, da revisão e do teste real.
