# 030 — Bases de conhecimento (RAG)

**Depende de:** 007, 017, 021, 025 · **Change OpenSpec:** [`knowledge-bases`](../../openspec/changes/knowledge-bases/proposal.md) · **PRD:** [34](../prds/34-knowledge-bases.md) · **Status:** especificada; implementação não iniciada

## Objetivo

O assistant responde com base em documentos do usuário. Eles ficam em bases compartilhadas entre assistants, e o modelo busca nelas quando precisa, em qualquer canal.

## Como vai ficar

```
envio:     arquivo -> texto por página -> trechos -> embeddings -> PostgreSQL (pgvector)
conversa:  pergunta -> modelo chama search_knowledge -> trechos mais próximos -> resposta
```

- **Bases:** cada base tem nome, descrição e um modelo de embedding, que não muda depois. A descrição ajuda o modelo a saber quando buscar.
- **Documentos:** PDF, TXT, Markdown ou texto colado. A indexação roda em segundo plano e termina em `completed` ou `failed`, com o motivo. O arquivo original fica guardado, então dá para tentar de novo sem reenviar. Depois de 3 quedas do servidor no mesmo documento, ele fica com falha em vez de voltar à fila.
- **Busca:** `search_knowledge` só existe para assistants com bases ligadas. Devolve 5 trechos por padrão, com documento, página e nota.
- **Painel:** tela **Knowledge**, com envio, estado e busca de teste, e a escolha das bases no editor de assistant.
- **OpenAI:** `/v1/files`, `/v1/vector_stores` e a tool `file_search` usam as mesmas bases, com os mesmos ids.
- **Custos:** as chamadas de embedding entram na auditoria e em `GET /usage/costs`.

## Banco

As tabelas ficam numa migração separada da principal. Sem a extensão `vector`, ou sem permissão para criá-la, o servidor sobe normalmente e as bases aparecem indisponíveis, com o motivo.

## Fora desta feature

Sites, DOCX, planilhas, páginas escaneadas, citações nas mensagens e vector stores por thread. A busca híbrida (palavra exata e significado) é a próxima change no [roadmap](roadmap.md).

## Requisitos

- [ ] Banco e disponibilidade
- [ ] Modelos de embedding por provedor, com custo
- [ ] Tempo de busca medido com 1, 5 e 10 bases cheias
- [ ] Indexação em segundo plano
- [ ] Qualidade da busca medida (recall@5)
- [ ] API própria (`/knowledge-bases`)
- [ ] Busca pelo modelo em todos os canais
- [ ] `/v1/files`, `/v1/vector_stores` e `file_search`
- [ ] Painel
- [ ] Guia, segurança e teste real

As tarefas detalhadas estão em [`tasks.md`](../../openspec/changes/knowledge-bases/tasks.md).
