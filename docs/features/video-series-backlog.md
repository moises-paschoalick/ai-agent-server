# Backlog da série de vídeos

[Voltar ao checklist do projeto](check-list.md)

A série tem 12 episódios publicados. Este backlog reúne as correções
encontradas na revisão da série e as demonstrações que ficaram faltando
depois dos merges. Os MP4, as miniaturas e as capturas da série ficam em
[`assets/ai-agent-server`](https://github.com/moises-paschoalick/assets/tree/main/ai-agent-server).
O HTML, as legendas em inglês e o build do sitemap ficam neste repositório.

## Prioridade alta

- [ ] **Episódio 2, criação do assistente, 2:25.** Corrigir a narração, a
  legenda e a tela do terminal. Com o Docker Compose, o playground abre em
  `http://localhost:3947` e a API em `http://localhost:8947`. As portas são
  locais por padrão. Atualizar a primeira execução para mostrar o login local
  padrão `admin` / `admin` e o cadastro da chave do provedor em
  **Configuration → Settings → LLM providers**.
  [Episódio 2](https://moises-paschoalick.github.io/ai-agent-server/series/watch/create-an-assistant-with-tools.html?t=145)
- [ ] **Episódio 9, migração da Assistants API, 1:13 a 1:26.** Trocar
  `http://localhost:8080/v1` por `http://localhost:8947/v1` no exemplo Python
  da gravação. Mostrar que a chave é a do Agent Server e apontar para o guia
  de compatibilidade do `/v1`.
  [Episódio 9](https://moises-paschoalick.github.io/ai-agent-server/series/watch/migrate-from-openai-assistants.html?t=73) ·
  [Guia do /v1](../guide/assistants-api.pt-BR.md)
- [ ] **Episódio 10, chat e streaming.** Atualizar a URL da API de
  `8080` para `8947` nos trechos com o proxy Web e o Newman.
  Em **2:34**, substituir a contagem de 85 requisições por uma referência à
  coleção atual. A coleção tinha 98 requisições na auditoria, e esse número
  muda a cada revisão. Conferir os comandos de `/chat` e `/tools/result`
  contra a versão que for gravada.
  [Episódio 10](https://moises-paschoalick.github.io/ai-agent-server/series/watch/streaming-chat-api.html?t=154) ·
  [Coleção Postman](../collection/README.md)
- [ ] **Datas de publicação e SEO.** Os episódios 5 a 10 já estão acessíveis,
  mas os metadados usam datas planejadas de janeiro e fevereiro de 2027.
  Confirmar a primeira data pública de cada um e corrigir `uploadDate` em
  `site/series/index.html`. Rodar `python3 site/build.py` e conferir as
  datas nas páginas individuais e em `video:publication_date` no sitemap.
  [Sitemap publicado](https://moises-paschoalick.github.io/ai-agent-server/sitemap.xml)

## Complementos à série

- [ ] **Episódio 5, threads, runs e steps.** Gravar um capítulo complementar
  sobre **Channels → API → Calls**. Mostrar uma chamada externa, o waterfall
  com HTTP, modelo, tools e tempo até o primeiro token, e a diferença entre
  uma run da API e uma run do Playground. Ao demonstrar uma tool do cliente
  em um canal, mencionar a espera padrão de 30 segundos e o que acontece
  quando o resultado não chega nesse prazo.
  [Episódio 5](https://moises-paschoalick.github.io/ai-agent-server/series/watch/threads-runs-and-steps.html?t=85) ·
  [Guia de Channels](../guide/telegram.pt-BR.md)
- [ ] **Introdução e canais.** Atualizar o trecho que apresenta os canais
  para incluir Telegram, WhatsApp e WebChat. Manter o exemplo de Telegram
  e explicitar que a configuração sem webhook é a do Telegram. Usar o
  diagrama revisto na edição seguinte do vídeo e citar RAG, MCP e os fluxos
  com requisições HTTP ou consultas PostgreSQL.
  [Introdução](https://moises-paschoalick.github.io/ai-agent-server/series/watch/overview.html) ·
  [Diagrama em revisão](https://github.com/moises-paschoalick/ai-agent-server/pull/112)
- [ ] **WhatsApp Cloud API.** Gravar um episódio próprio com a criação do
  canal, o webhook HTTPS e a primeira resposta. Usar o simulador ou um
  número de teste e manter as credenciais fora da gravação.
  [Guia do WhatsApp](../guide/whatsapp.pt-BR.md)
- [ ] **WebChat.** Gravar a criação e a ativação do canal, como abrir ou
  incorporar o chat num site e a primeira conversa.
  [Guia de WebChat](../guide/web-channel.pt-BR.md)
- [ ] **Bases de conhecimento e RAG.** Mostrar os requisitos de PostgreSQL
  com pgvector e de um provedor de embeddings. Adicionar um documento,
  vincular a base ao assistente e demonstrar uma resposta que consulta o
  documento. A importação de legendas do YouTube pode ser um capítulo opcional.
  [Guia de bases de conhecimento](../guide/knowledge-bases.pt-BR.md)
- [ ] **MCP e ferramentas HTTP.** Mostrar como conectar um servidor MCP
  via Streamable HTTP, selecionar uma tool no assistente e ver a chamada
  no log. Complementar o episódio 4 com um fluxo que chama uma API pelo
  nó **HTTP request**, além do exemplo de PostgreSQL já gravado.
  [Guia de MCP](../guide/mcp.pt-BR.md) ·
  [Guia de fluxos](../guide/tool-flows.pt-BR.md) ·
  [Episódio 4](https://moises-paschoalick.github.io/ai-agent-server/series/watch/visual-tool-editor.html)

## O que já está encaminhado

- [x] Publicar a série com 12 páginas individuais, capítulos clicáveis,
  transcrições, legendas e sitemap na [PR #103](https://github.com/moises-paschoalick/ai-agent-server/pull/103).
- [ ] Confirmar o merge e o deploy da [PR #112](https://github.com/moises-paschoalick/ai-agent-server/pull/112).
  Ela inclui o link do GitHub abaixo dos vídeos e atualiza o diagrama da
  página da série. O diagrama dentro do vídeo da introdução fica no
  item de atualização da gravação acima.

## Conferência antes de publicar

- [ ] Ao revisar uma gravação, atualizar também as legendas `.vtt`, a
  transcrição em HTML e os tempos dos capítulos que mudaram. Preservar
  o endereço da página do episódio e atualizar a duração quando necessário.
- [ ] Publicar os MP4 e as miniaturas no repositório `assets`. Conferir
  reprodução, legendas e saltos por capítulo nas páginas já publicadas.
