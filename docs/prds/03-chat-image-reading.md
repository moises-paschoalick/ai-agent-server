# 03. Leitura de imagens no chat

- **Mudança:** [`chat-image-reading`](../../openspec/changes/chat-image-reading/proposal.md)
- **Origem:** [08-revision-adjusts-version-01.md](08-revision-adjusts-version-01.md)
- **Ordem sugerida:** 7ª (pode ser feita a qualquer momento)
- **Depende de:** nenhuma

## Andamento

- [x] Proposta
- [ ] Specs, design e tasks (`/opsx:propose chat-image-reading`)
- [ ] Implementação (`/opsx:apply chat-image-reading`)
- [ ] Conferência dos itens abaixo
- [ ] Arquivamento (`/opsx:archive chat-image-reading`)

## Itens do PRD

- [ ] adicionar em "Reads scanned PDF pages" a leitura de imagem também

## Decisões em aberto

- [ ] Usar o modelo de leitura mesmo quando o modelo do assistant já aceita imagens? A proposta diz que sim

## Como conferir

- [ ] Com modelo de leitura, um assistant que não aceita imagens responde sobre a imagem enviada
- [ ] Sem modelo de leitura, a imagem vai direto ao modelo do assistant, como hoje
- [ ] A imagem continua aparecendo no histórico
