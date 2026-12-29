# 34. Bases de conhecimento (RAG)

- **Mudança:** [`knowledge-bases`](../../openspec/changes/archive/2026-12-28-knowledge-bases/proposal.md)
- **Feature:** [030](../features/030-bases-de-conhecimento.md)
- **Origem:** [roadmap](../features/roadmap.md), item 9, e [master-spec](master-spec.md), Q-7
- **Branch:** `feat/knowledge-bases` (sobre `feat/whatsapp-mvp`)
- **Depende de:** PostgreSQL com pgvector e um provedor com embeddings (OpenAI, Gemini ou compatível com a API da OpenAI)

## Problema

- O assistant só sabe o que está nas instructions e no que as tools devolvem. Para responder com base num catálogo, é preciso colar o texto nas instructions e pagar por ele em toda mensagem.
- Quem vem da Assistants API com `file_search` recebe 400.

## História

Como quem publica um assistant, quero enviar os documentos da empresa uma vez e ligá-los aos assistants que precisam deles, para que respondam com o que está escrito ali, em qualquer canal.

## Andamento

- [x] Proposta, specs, design e tasks (`/opsx:propose knowledge-bases`)
- [x] Implementação (`/opsx:apply knowledge-bases`)
- [ ] Conferência dos itens abaixo
- [x] Arquivamento (`/opsx:archive knowledge-bases`), em 2026-12-28

## Itens do PRD

### 1. Bases e documentos

- [ ] Criar, editar e apagar bases como "Catálogo" e "Políticas"
- [ ] Enviar PDF, TXT, Markdown ou texto colado, até 20 MB e 500 páginas por documento
- [ ] Indexação em segundo plano, com o estado de cada documento, o motivo da falha e nova tentativa sem reenviar
- [ ] Um documento que derruba o servidor três vezes fica com falha e não volta à fila; a nova tentativa manual recomeça a contagem
- [ ] Uma base serve a vários assistants; o documento é indexado uma vez por base

### 2. Busca na conversa

- [ ] O modelo decide quando buscar, com a ferramenta `search_knowledge`
- [ ] Funciona no playground, no `/v1`, no `/chat`, no Telegram e no WhatsApp
- [ ] O resultado traz o documento, a página e a nota de cada trecho, e aparece no log da run
- [ ] Um assistant só busca nas bases ligadas a ele
- [ ] Busca no banco em até 500 ms (percentil 95) com 40.000 trechos no assistant e 10 buscas simultâneas; acima disso, até 200.000, o tempo é medido e documentado
- [ ] Até 40.000 trechos por assistant (cerca de 20 a 40 mil páginas), somando as bases: ligar uma base que passe disso é recusado
- [x] Recall@5 medido com 20 a 30 perguntas, incluindo sinônimos e códigos de produto

### 3. Painel

- [ ] Tela **Knowledge**: bases, documentos e envio de vários arquivos
- [ ] Busca de teste, sem conversar com um assistant
- [ ] Seção **Knowledge** no editor de assistant
- [ ] Aviso na base e no assistant quando um documento novo leva o assistant a passar de 40.000 trechos
- [ ] Sem PostgreSQL ou pgvector, a tela explica o motivo e o que fazer

### 4. Compatibilidade com a OpenAI

- [ ] `/v1/files` e `/v1/vector_stores`, sobre as mesmas bases do painel
- [ ] Tool `file_search` e `tool_resources` no assistant
- [ ] Um `vector_store_ids` que não existe no servidor responde 400

### 5. Custos

- [ ] As chamadas de embedding entram na auditoria e na página de custos

## Já existe

- A imagem do compose já é `pgvector/pgvector:pg17`.
- `PdfReader` lê PDF por página, com proteções de tempo e memória; os limites dele são os do chat.
- As ferramentas internas (`generate_image`) e as tools de fluxo, que são o molde de `search_knowledge`.
- O log da run, que já mostra argumentos e resultado de cada tool.

## Decisões

- **O modelo decide quando buscar**, em vez de uma busca em toda mensagem. Exige um modelo com suporte a tools.
- **Só PostgreSQL.** Com `AGENT_STORE=memory`, o recurso fica indisponível.
- **Bases compartilhadas** entre assistants, em vez de documentos dentro de cada um.
- **API da OpenAI incluída** nesta mudança.
- **O modelo de embedding é fixo por base**, e as bases de um assistant usam o mesmo, porque as notas de modelos diferentes não são comparáveis.
- **O limite de trechos avisa, mas não bloqueia documentos.** Uma base compartilhada continua crescendo mesmo com um assistant cheio; a busca dele pode ficar lenta. O limite é configurável.
- **PostgreSQL sem pgvector não impede o servidor de subir.**

## Fora do escopo

- Sites, DOCX, planilhas e páginas escaneadas.
- Busca híbrida (palavra exata e significado): códigos de produto podem ser mal encontrados. É a próxima change no [roadmap](../features/roadmap.md), com a prioridade definida pelo recall@5.
- Citações (`annotations`), vector stores por thread e anexos de mensagem.

## Riscos

- Quem conversa com o assistant pode extrair o conteúdo das bases. Documentos internos não devem ser ligados a canais públicos; a tela e o guia avisam.
- Um documento pode conter instruções para o modelo. Os trechos vão marcados como referência, o que reduz o risco e não o elimina.
- Os trechos ficam no histórico e são reenviados a cada mensagem, o que aumenta o custo da conversa.

## Como conferir

- [ ] Enviar um PDF, ligar a base a um assistant e perguntar algo que só está nele: a resposta está certa, e o log mostra o trecho e a página
- [ ] A mesma pergunta por um canal recebe a mesma informação
- [ ] Um assistant sem a base não sabe responder
- [ ] Apagar o documento e perguntar numa conversa nova: a informação não aparece
- [ ] Reiniciar o servidor no meio de uma indexação: ela termina sozinha
- [ ] Um PDF escaneado fica com falha e o motivo
- [ ] Subir com `AGENT_STORE=memory`: a tela **Knowledge** explica o que falta, e o resto funciona
- [ ] Um script com o SDK da OpenAI envia arquivos, cria o assistant com `file_search` e conversa
