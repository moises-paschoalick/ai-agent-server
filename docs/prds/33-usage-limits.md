# 33. Limites de uso e canais fechados por padrão

- **Mudança:** a definir (sugestão: `usage-limits`)
- **Origem:** [item 08](08-revision-adjusts-version-01.md), 2.2 e 2.3, e [`docs/security.md`](../security.pt-BR.md#p2-canais-fechados-por-padrão), R5, R6, P2, P3 e P5
- **Depende de:** nenhuma para os itens 1 e 2. Convém integrar antes as branches do canal web, que já têm um limitador

## Problema

- Um bot do Telegram recém-criado responde quem o encontrar.
- Nada limita quantas mensagens uma pessoa envia nem quanto um canal gasta por dia. Um script num bot aberto usa o crédito do provedor até acabar.
- Com o MCP ([item 29](29-mcp-client.md)), cada mensagem pode gerar várias chamadas ao modelo e ainda consumir a cota de um serviço externo.

O chat web, na branch `feat/web-channel-security`, já limita mensagens por IP, por visitante e por canal. O Telegram e a API não têm limite.

## História

Como quem publica um assistant num canal, quero decidir quem ele atende e quanto pode gastar, para não acordar com uma conta alta nem precisar vigiar o canal.

## Andamento

- [x] Ideia registrada
- [ ] Proposta, specs, design e tasks (`/opsx:propose usage-limits`)
- [ ] Implementação
- [ ] Conferência dos itens abaixo
- [ ] Arquivamento

## Itens do PRD

### 1. Canal fechado por padrão

- [ ] Um canal novo do Telegram pede uma escolha: **Only this group**, **Only these contacts** ou **Anyone**
- [ ] **Anyone** mostra um aviso de custo e pede confirmação
- [ ] Na lista de contatos, adicionar pelo id ou escolher entre quem já escreveu para o bot
- [ ] Quem não é atendido recebe o texto de recusa do canal, no máximo uma vez por dia, e o modelo não é chamado
- [ ] Os canais que já existem continuam como estão, com um aviso na tela

### 2. Limite por contato

- [ ] Um limite por hora e um por dia para cada contato, com padrão do servidor e valor próprio por canal
- [ ] Ao passar do limite, o contato recebe um texto configurável, **uma vez** por período
- [ ] A mensagem recusada aparece em Channels com o motivo, sem run e sem evento `llm_call`
- [ ] A contagem continua depois de reiniciar o servidor
- [ ] **Retry** pelo painel não conta para o limite do contato

### 3. Teto diário

- [ ] Teto por canal e por assistant, em **dólares** ou em **tokens**
- [ ] Aviso no painel ao chegar a 80%
- [ ] No teto, o canal responde um texto configurável; a API responde **429**, com `Retry-After` e um código próprio
- [ ] Uma run que já começou termina: o teto é conferido antes de cada run, então pode ser passado por uma resposta
- [ ] Modelo sem preço conhecido não conta em dólares. Com um teto em dólares e um modelo assim, a tela pede um teto em tokens
- [ ] O dia segue um fuso configurável

### 4. Limite por chave na API

- [ ] Requisições por minuto por chave, em `POST /chat` e na criação de runs
- [ ] As consultas de uma run em andamento não contam, porque o `/v1` funciona por polling
- [ ] Acima do limite, 429 com `Retry-After`, no formato de erro que os SDKs da OpenAI já sabem repetir
- [ ] A chave do playground fica fora do limite

### 5. Ver o uso

- [ ] Em Channels, o uso de hoje e o limite de cada canal
- [ ] Os contatos que mais usaram, com um botão para bloquear um deles

## Já existe

- `GroupAccess`, que confere o grupo obrigatório, e o texto de recusa do canal.
- O custo e os tokens de cada chamada, gravados na auditoria com a thread, a run, o assistant e o hash da chave. O canal não está no evento; chega-se a ele pela mensagem que iniciou a run.
- Na branch `feat/web-channel-security`, o `WebChatLimiter`, com janelas deslizantes, e o `RateLimitedException`.

## Notas para o design

- **Um limitador só** para todos os canais e para a API, a partir do `WebChatLimiter`. Hoje ele conta na memória e zera ao reiniciar.
- **Contagem própria para o teto:** com `AGENT_STORE=memory`, a auditoria guarda só os últimos 1.000 eventos, e somá-la a cada mensagem seria caro com PostgreSQL.
- **Várias instâncias** (item 8 do [roadmap](../features/roadmap.md)): a contagem no banco já serve para esse caso.
- Os áudios e PDFs também geram custo antes da run, na leitura; o limite por contato é conferido antes deles.

## Fora do escopo

- Cobrança e planos por cliente.
- Detectar abuso pelo conteúdo da mensagem.
- Orçamento mensal e alertas por e-mail.

## Decisões em aberto

- [ ] Valores padrão. Sugestão: 30 mensagens por hora e 100 por dia por contato, e nenhum teto diário até a pessoa definir um
- [ ] No teto, desligar o canal ou só recusar até o dia seguinte? Sugestão: só recusar
- [ ] O custo de áudio e imagem, que a [`ai-finops`](11-ai-finops.md) não mede, entra no teto? Sugestão: deixar de fora e dizer isso na tela

## Ordem sugerida

1. Itens 1 e 2, que resolvem o risco maior com o menor trabalho e bastam para ligar o MCP num canal.
2. Item 3.
3. Itens 4 e 5.

## Como conferir

- [ ] Criar um canal e não escolher quem ele atende não deixa salvar
- [ ] Alguém fora da lista escreve cinco vezes: recebe uma recusa, e o modelo não é chamado
- [ ] A mensagem 31 de um contato na mesma hora recebe o texto de limite, e um segundo contato continua sendo atendido
- [ ] Reiniciar o servidor não zera a contagem
- [ ] Com um teto de US$ 0,01, o canal para de responder depois de passar dele e volta no dia seguinte
- [ ] Uma run longa do `/v1`, consultada a cada segundo, não recebe 429
- [ ] Um canal que já existia, aberto a qualquer pessoa, continua respondendo depois da atualização
