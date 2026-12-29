# Proposal

## Why

Muito conteúdo útil para um assistant está em vídeos: aulas, palestras, demonstrações. Hoje, para usá-lo numa base de conhecimento, é preciso copiar a transcrição no YouTube e colar como texto, um vídeo por vez.

## What Changes

- **Vídeo como documento:** a pessoa informa o link de um vídeo do YouTube numa base, e a legenda dele vira um documento, com o título e o link do vídeo.
- **Transcrição pelo Apify:** o servidor pede o texto a um serviço do Apify, em segundo plano, com um teto de gasto por vídeo. Exige uma conta no Apify e a variável `APIFY_TOKEN`.
- **Sem pagar duas vezes:** uma falha na indexação, ou um reinício do servidor, não pede a mesma transcrição de novo.
- **Painel:** botão **Add YouTube video** na tela Knowledge.

**Por que não ler a legenda direto do YouTube:** testado em 2026-12-28 com dois vídeos públicos, o download voltou vazio, porque o YouTube exige um token de proteção contra robôs. A API oficial só baixa legendas de vídeos que a conta pode editar.

**Fora do escopo:**
- vídeos sem legenda, que exigem transcrever o áudio;
- playlists e canais inteiros;
- contornar a proteção do YouTube no próprio servidor;
- minuto do vídeo na resposta do assistant;
- atualizar o documento quando a legenda mudar;
- outros sites de vídeo.

## Capabilities

### New Capabilities

- `youtube-documents`: vídeos do YouTube como documentos das bases de conhecimento.

### Modified Capabilities

- `web-frontend`: envio de um vídeo na tela Knowledge.

## Impact

- **Depende da change `knowledge-bases`**, que precisa ser arquivada antes desta.
- **Backend:** pacote `knowledge` (envio, etapa de busca do texto antes da indexação) e um cliente HTTP do Apify.
- **Banco:** migração `V3` em `db/knowledge`, com colunas novas.
- **Configuração:** `APIFY_TOKEN` (opcional; sem ele, só este recurso fica indisponível).
- **Serviço externo:** o Apify recebe o id do vídeo e cobra pela transcrição, na conta do dono do servidor.
- **Dependências:** nenhuma nova.
- **Documentação:** guia das bases (EN e PT), configuração, segurança e coleção da API.
