# Design

## Context

Motivação em `proposal.md`. O que já existe:

- `KnowledgeService.paste` cria um documento com o texto pronto, e o `KnowledgeIndexer` lê os bytes do arquivo, divide, gera os embeddings e grava tudo no fim. A fila são os documentos `in_progress` do banco, retomados ao iniciar.
- `knowledge_files.bytes` é obrigatório: um vídeo entra sem texto, que só chega depois.
- Os documentos têm contador de tentativas e nova tentativa manual.

## Goals / Non-Goals

**Goals:**
- o vídeo vira um documento comum, sem caminho próprio na busca;
- nunca pagar duas vezes pela mesma transcrição sem alguém pedir.

**Non-Goals:**
- uma camada genérica de fontes externas. Sites e DOCX têm outras necessidades e ficam para quando existirem.

## Decisions

### D1. Apify, e não o YouTube direto
| Caminho | Resultado |
| --- | --- |
| Legenda da página do vídeo | download vazio nos 2 vídeos testados em 2026-12-28; exige um token de proteção contra robôs |
| API oficial (`captions.download`) | só para vídeos que a conta pode editar |
| Apify | serviço pago que entrega o texto; depende de terceiros |

Contornar a proteção no servidor quebraria a cada mudança do YouTube e não é um comportamento que o projeto deva ter.

### D2. Serviço escolhido
Dados públicos do Apify em 2026-12-28, plano gratuito:

| Serviço | Execuções em 30 dias | Sem sucesso | Preço por vídeo | Vídeo sem legenda |
| --- | --- | --- | --- | --- |
| `pintostudio/youtube-transcript-scraper` | 272.375 | 4,4% | US$ 0,01 | não informado |
| `tidydata/youtube-transcript-scraper` | 12.254 | 0,2% | US$ 0,00075 | grátis |
| `zinin/youtube-transcript-scraper` | 299 | 1,7% | US$ 0,00099 | grátis |

Os outros três consultados tinham menos de 60 execuções no mês.

Comparação com 6 vídeos reais em 2026-12-28 (plano gratuito, 18 execuções, US$ 0,047 no total), sem informar o idioma ao `tidydata` e ao `zinin`; no `pintostudio` ele é obrigatório:

| Vídeo | `tidydata` | `zinin` | `pintostudio` |
| --- | --- | --- | --- |
| Legenda escrita, inglês | certo, 21,7 s | certo, 4,9 s | certo, 9,5 s |
| Só automática, português | certo, 11,3 s | certo, 4,9 s | certo, 4,3 s |
| Escrita, português, também em inglês | português, 7,8 s | **inglês**, 5,2 s | português, 10,2 s |
| Mais de 1 hora, escrita e automática | escrita, 8,9 s | escrita, 3,9 s | **automática**, 19,7 s |
| Sem legenda | `no_transcript`, grátis | `NO_CAPTIONS`, grátis | resultado vazio, grátis |
| Removido | `not_found`, grátis | `VIDEO_UNAVAILABLE`, grátis | resultado vazio, grátis |
| Título e idioma na resposta | sim | sim | não |
| Texto em parágrafos | sim | não | não |
| Custo por vídeo com texto | US$ 0,00075 | US$ 0,00099 | US$ 0,01 |

**Escolhido: `tidydata`.** Foi o único que, sem o idioma, trouxe a legenda no idioma original e preferiu a escrita nos vídeos testados. Também distingue "sem legenda" de "removido" e é o mais barato. Ser mais lento não pesa, porque a busca é em segundo plano. Nos três, a execução termina como `SUCCEEDED` mesmo sem texto: quem decide é o `status` do resultado, não o da execução.

O serviço fica fixo no código. *Alternativa descartada:* deixá-lo configurável, porque a entrada e a saída de cada um são diferentes.

### D3. Etapa de busca antes da indexação
O arquivo é criado com zero bytes, `source_url` e o nome provisório. Um documento cujo arquivo tem `source_url` e zero bytes passa primeiro pela busca do texto, num grupo próprio de 2 threads, para a espera não parar a indexação dos outros. Quando o texto chega, o arquivo recebe os bytes e o título, e o documento segue para a fila que já existe.

Isso resolve a cobrança única: com bytes, a nova tentativa vai direto à indexação.

### D4. Execução assíncrona no Apify
`POST /v2/actors/{id}/runs` com `maxTotalChargeUsd` e `timeout`, consulta do estado e leitura do resultado. O id da execução é gravado assim que volta, e é ele que permite retomar depois de um reinício. *Alternativa descartada:* a chamada síncrona, que perde a execução se a conexão cair, e o texto já pago com ela.

Dois comportamentos vistos na comparação:
- o plano gratuito aceita 5 execuções ao mesmo tempo, e a sexta recebe 402 com `concurrent-runs-limit-exceeded`. O 402 também é a resposta para falta de crédito, então o cliente olha o `type` do erro: limite de execuções espera e tenta de novo, falta de crédito falha;
- o custo (`usageTotalUsd`) aparece zerado logo que a execução termina e só depois recebe o valor. O evento de auditoria relê a execução antes de gravar.

Entre o pedido e a gravação do id há uma janela curta em que um reinício faria um segundo pedido. O teto de gasto limita o prejuízo.

Quando o idioma pedido não existe, o serviço responde `language_not_available`, sem cobrar, e o servidor faz um segundo pedido sem idioma, que traz o original.

Se o token deixa de funcionar durante a espera, o id da execução fica guardado, e a nova tentativa lê o texto já pago. O id só é apagado quando a execução terminou sem texto.

Uma falha de rede no pedido não é repetida, porque ele pode ter sido criado. As consultas são.

O token vai no cabeçalho `Authorization`, nunca na URL, e entra no `SecretMasker`.

### D5. Banco
`V3` em `db/knowledge`, com colunas que aceitam nulo em `knowledge_files`: `source_url`, `source_id` (id do vídeo), `source_language` (idioma pedido, para a nova tentativa e a retomada) e `fetch_run_id`. O vídeo repetido é conferido por `source_id` na mesma base, dentro da transação que cria o documento.

### D6. Link
O servidor extrai o id (11 caracteres de `A-Za-z0-9_-`) de uma lista fixa de hosts e formatos, e monta ele mesmo o link enviado ao Apify. O link recebido nunca é acessado, então não há como usá-lo para alcançar a rede interna.

### D7. Custo fora da página Costs
A página Costs soma chamadas a modelos. O valor do Apify fica na auditoria, e a cobrança oficial é a da conta no Apify. Se vier a pesar, entra como mais um grupo em `GET /usage/costs`.

## Risks / Trade-offs

- [O serviço sai do ar, muda de preço ou de formato] → teto de gasto, erro claro, **Paste text** como alternativa e o serviço isolado numa classe.
- [Legenda automática tem erros e pouca pontuação] → a legenda escrita vem antes, e o guia recomenda conferir com a busca de teste.
- [Direitos do autor do vídeo] → o guia e o painel recomendam vídeos próprios ou com autorização, ainda mais num assistant público.
- [Um vídeo pode conter instruções para o modelo] → os trechos já são entregues marcados como referência, o que reduz o risco sem eliminá-lo.
- [O Apify fica sabendo quais vídeos são usados] → documentado em segurança. Só o id do vídeo e o idioma são enviados.

## Migration Plan

A `V3` só acrescenta colunas. Ao voltar à versão anterior, um vídeo ainda sem texto falha na indexação, e os que já têm texto continuam funcionando.
