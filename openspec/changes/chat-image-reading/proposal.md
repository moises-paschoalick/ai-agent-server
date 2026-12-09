# Proposal

## Why

No playground, o modelo de leitura de imagem só serve para páginas escaneadas de PDF. Uma imagem enviada no chat vai direto para o modelo do assistant e não é aproveitada quando ele não aceita imagens. Nos canais do Telegram isso já funciona: um modelo lê a imagem, e o assistant recebe o texto.

## What Changes

- **Chat:** com um modelo de leitura de imagem escolhido, as imagens da mensagem também são lidas por ele. O assistant recebe o texto visível e uma descrição curta, como nos canais.
- **Sem modelo escolhido:** tudo continua como hoje, e a imagem vai direto para o modelo do assistant.
- **Painel:** "Reads scanned PDF pages" passa a dizer que o modelo lê imagens e páginas escaneadas.
- **Histórico:** a imagem continua aparecendo na conversa.

**Fora do escopo:** escolher o modelo de leitura automaticamente; ler imagens em `/v1/threads/{id}/messages`; mudar a leitura nos canais.

## Capabilities

### New Capabilities

Nenhuma.

### Modified Capabilities
- `chat-files`: `image_model` também vale para as imagens da mensagem.
- `sync-api`: o que o assistant recebe de `images` quando há `image_model`.
- `web-frontend`: texto e alcance do modelo de leitura no painel.

## Impact

- **Backend:** `ChatController`, `ChatFiles` e `ChatService`. `MediaReader.readImage` já existe e é usado pelos canais.
- **Front:** `Sidebar` e o envio de `image_model` quando a mensagem só tem imagens.
- **API:** **BREAKING** para quem já envia `images` junto com `image_model`: hoje o campo não afeta as imagens, e depois elas passam a chegar ao assistant como texto.
- **Custo:** cada imagem lida é mais uma chamada paga.

## Open Questions

- Quando o modelo do assistant já aceita imagens, o modelo de leitura deve valer mesmo assim? A proposta diz que sim, porque a escolha é explícita. Enviar a imagem direto preservaria mais detalhes.
