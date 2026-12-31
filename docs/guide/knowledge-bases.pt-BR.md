<p align="right"><a href="knowledge-bases.md">ENG</a> | <strong>PT</strong></p>

# Bases de conhecimento

[← Voltar ao README](../../README.pt-BR.md)

## TL;DR

- **O que é:** os seus documentos (PDF, TXT, Markdown, legendas do YouTube), pesquisados pelo assistant antes de responder.
- **Precisa de:** PostgreSQL com pgvector e um provedor com embeddings (OpenAI ou Gemini).
- **Como:** **Knowledge** → **New base** → envie os arquivos → **Test search** → marque a base no assistant.
- **Cuidado:** quem conversa com o assistant pode obter o que está nas bases dele.

---

Uma base de conhecimento guarda documentos, como um catálogo ou uma política de trocas. Ligada a um assistant, o modelo pesquisa nela antes de responder, no chat, na API e nos canais.

```text
envio:     arquivo -> texto de cada página -> trechos -> embeddings -> PostgreSQL (pgvector)
conversa:  pergunta -> o modelo chama search_knowledge -> trechos mais próximos -> resposta
```

## O que é preciso

- **PostgreSQL com pgvector:** `AGENT_STORE=postgres` e `DATABASE_URL` ([Armazenamento](configuration.pt-BR.md#armazenamento)). O serviço `postgres` do `docker compose` já tem a extensão.
- **Um provedor com embeddings:** OpenAI, Gemini ou um servidor compatível com a OpenAI. A Anthropic não tem, mas um assistant que responde com o Claude pode pesquisar numa base indexada por outro provedor. Veja [Provedores](providers.pt-BR.md).

Sem eles, o servidor funciona como antes, e a tela **Knowledge** diz o que falta. Se o usuário do banco não puder criar a extensão, um administrador executa isto uma vez no banco, e o servidor é reiniciado:

```sql
CREATE EXTENSION vector;
```

## No painel

1. Abra **Knowledge**, no alto do chat, e clique em **New base**. O modelo lê o nome e a descrição para saber quando pesquisar: escreva o que há nos documentos ("Preços, medidas e produtos da loja").
2. Escolha o **modelo de embedding**. Ele não muda depois: para usar outro, crie outra base e envie os documentos de novo.
3. Envie arquivos (vários de uma vez, ou arrastados para a página) ou cole um texto. Cada documento vai de `in_progress` para `completed`, ou para `failed` com o motivo. **Retry** usa o arquivo guardado, sem novo envio.
4. Teste uma pergunta em **Test search**: aparecem os trechos que o modelo receberia, com o documento, a página e uma nota de 0 a 1.
5. No editor do assistant, marque a base em **Knowledge** e salve.

O log da run mostra cada busca: a pergunta que o modelo escreveu, os trechos que recebeu e quanto demorou.

## Documentos

| | |
| --- | --- |
| Tipos | PDF, TXT e Markdown (texto em UTF-8), texto colado, ou a legenda de um [vídeo do YouTube](#vídeos-do-youtube) |
| Arquivo | até 20 MB, 500 páginas e 1.000.000 de caracteres |
| Páginas que são imagem | páginas escaneadas, capas e desenhos ficam de fora, e a tela diz quais; um PDF só com páginas assim falha. O texto dentro de uma figura, numa página com texto, também não é lido |
| Trechos | 600 tokens, repetindo 100 do anterior; um trecho nunca passa de uma página do PDF para outra |
| Base | até 20.000 trechos |
| Assistant | até 10 bases, todas com o mesmo modelo de embedding |

Sites, DOCX e planilhas ainda não são lidos.

Os arquivos originais ficam guardados no banco, então contam no tamanho dele e nos backups. Se o servidor reiniciar, a indexação continua. Um documento que estava sendo indexado em 3 quedas do servidor fica com falha em vez de voltar à fila; **Retry** zera a conta.

## Vídeos do YouTube

**Add YouTube video**, na base, transforma a legenda de um vídeo em documento, com o título e o link do vídeo. O YouTube não entrega a legenda a um servidor, então um serviço do [Apify](https://apify.com) a busca e **cobra da sua conta do Apify por vídeo**.

1. Crie uma conta no Apify e copie o token em **Settings → API & Integrations**.
2. Coloque-o no `.env` do servidor e reinicie. O token começa com `apify_api_`:

   ```text
   APIFY_TOKEN=apify_api_...
   ```

3. Na base, clique em **Add YouTube video** e cole o link. Ou, pela API:

   ```bash
   curl -s -H "$AUTH" -H "Content-Type: application/json" $API/knowledge-bases/$BASE/documents \
     -d '{"youtube_url": "https://www.youtube.com/watch?v=ID_DO_VIDEO", "language": "pt"}'
   ```

| | |
| --- | --- |
| Custo | US$ 0,00075 por vídeo em 2026-12-28, com um teto de US$ 0,05 por pedido. Não aparece em **Costs**, que soma as chamadas a modelos: veja na conta do Apify ou nos eventos `transcript_call` da auditoria |
| Tempo | alguns segundos, no máximo 5 minutos. São dois vídeos por vez; os outros esperam |
| Idioma | o que você pedir, se o vídeo tiver; senão, o falado nele. A legenda escrita por uma pessoa vem antes da automática. Nada é traduzido |
| Vídeo sem legenda, privado ou removido | falha com o motivo e não é cobrado. Use **Paste text** |
| Mesmo vídeo de novo na base | recusado, para não pagar duas vezes |
| Links | um vídeo por vez; playlists e canais são recusados |

- **Retry** não paga de novo quando a legenda já chegou. Se o servidor reiniciar durante a espera, ele acompanha o mesmo pedido.
- A legenda automática tem erros, principalmente em nomes e números: confira em **Test search**.
- A resposta não diz o minuto do vídeo.
- Use vídeos seus, ou com autorização do autor, ainda mais num assistant aberto ao público.

## O limite de trechos por assistant

A busca compara a pergunta com todos os trechos das bases do assistant, então o tempo cresce com a soma deles. O limite é de 40.000 trechos por assistant (`AGENT_KNOWLEDGE_MAX_CHUNKS`):

- Ligar uma base que passaria do limite é recusado.
- Um documento novo numa base já ligada é aceito. Um assistant que passa do limite continua pesquisando em tudo, e o painel avisa que pode ficar lento.

Tempo da consulta ao banco, mediana / percentil 95, com 10 buscas ao mesmo tempo numa máquina de 8 núcleos. A chamada que transforma a pergunta em embedding não está incluída:

| Trechos | 1.536 dimensões | 3.072 dimensões |
| --- | --- | --- |
| 20.000 | 70 / 128 ms | não medido |
| 40.000 | 182 / 255 ms | 325 / 426 ms |
| 100.000 | 485 / 1.027 ms | não medido |
| 200.000 | 831 / 2.004 ms | não medido |

## Como o modelo pesquisa

- Um assistant com bases ganha uma tool chamada `search_knowledge`, e o modelo decide quando chamá-la. Diga nas instruções quando ele deve ("Pesquise nos documentos antes de responder sobre preços"). O modelo do chat precisa aceitar tools.
- Se a **Test search** acha o texto e o assistant não, procure `search_knowledge` no log da run. Se não estiver lá, o modelo decidiu não buscar: descreva melhor a base (não só "Documentos") e inclua essa instrução.
- Ele recebe 5 trechos por padrão, cerca de 3.000 tokens, e eles ficam na conversa. Para mudar, edite o JSON de tools do assistant: `{"type": "file_search", "file_search": {"max_num_results": 3}}`.
- A busca é por significado. Não conte com ela para códigos de produto: no nosso [teste](../../tools/knowledge-recall/recall.py) com códigos parecidos, nenhum dos 9 apareceu entre os 5 primeiros trechos, e o assistant pode receber os dados de outro produto. Pergunte pelo nome do produto e confira em **Test search**. A busca por palavra exata está planejada.
- Ela responde perguntas; não lê um documento inteiro. "Resuma o livro" ou "transcreva tudo" só recebe os trechos mais próximos, então pergunte sobre um assunto ou capítulo.
- Se a busca falhar, o modelo é avisado e a conversa continua.

## Na API

As rotas ficam em `/knowledge-bases` ([referência](../collection/api-reference.md)), e as mesmas bases são os vector stores do `/v1`, com os mesmos ids ([`file_search`](assistants-api.pt-BR.md#arquivos-vector-stores-e-file_search)).

```bash
API=http://localhost:8947
AUTH="Authorization: Bearer $KEY"   # uma das AGENT_API_KEYS

BASE=$(curl -s -H "$AUTH" -H "Content-Type: application/json" $API/knowledge-bases \
  -d '{"name": "Políticas", "description": "Trocas, entrega e pagamento"}' | jq -r .id)
printf 'Trocas são aceitas até 30 dias depois da compra.' > politicas.txt
curl -s -H "$AUTH" -F file=@politicas.txt $API/knowledge-bases/$BASE/documents
curl -s -H "$AUTH" $API/knowledge-bases/$BASE/documents   # até o status ser completed
curl -s -H "$AUTH" -H "Content-Type: application/json" $API/v1/vector_stores/$BASE/search \
  -d '{"query": "qual o prazo para trocar?"}'
```

## Custos

A indexação e cada busca chamam o provedor de embeddings. Essas chamadas aparecem na página **Costs** com as outras, e sozinhas na seção **Embeddings**, que separa a indexação das buscas. Um modelo fora da lista sugerida não tem preço conhecido.

## Segurança

- **Quem conversa com um assistant pode obter o que está nas bases dele.** Não ligue documentos internos a um canal público.
- O texto dos documentos e as perguntas vão para o provedor de embeddings, e os trechos encontrados vão para o provedor do modelo do chat.
- Um documento pode conter instruções para o modelo. Os trechos vão marcados como conteúdo de referência, o que reduz o risco, mas não o elimina: envie só documentos em que você confia.

Mais em [Segurança](../security.pt-BR.md#bases-de-conhecimento).

## O que muda para os clientes atuais

- `tool_resources.file_search.vector_store_ids` era ignorado e agora é conferido: um id que não existe aqui, como um criado na OpenAI, responde 400 citando o id.
- `search_knowledge` agora é um nome reservado. Num assistant com bases, uma tool do cliente com esse nome não é mais enviada ao cliente.
