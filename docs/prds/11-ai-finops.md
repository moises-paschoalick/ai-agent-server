# 11. Quanto se gastou com IA (FinOps for AI)

- **Mudança:** [`ai-finops`](../../openspec/changes/ai-finops/proposal.md)
- **Origem:** conferência da [`model-ranking`](10-model-ranking.md), que pôs o preço por token no seletor
- **Ordem sugerida:** a próxima, depois de arquivar a `model-ranking`
- **Depende de:** `model-ranking` (preço dos modelos diretos pela OpenRouter) e da auditoria (`llm_call` com tokens)

## História

Como quem mantém assistants e chatbots, quero ver quanto cada resposta, cada thread e o projeto inteiro gastaram em dólares, e quanto custa em média cada token, para comparar modelos pelo custo real e perceber quando um bot está saindo caro.

O nome técnico da prática é **FinOps for AI** (FinOps Foundation): medir o custo de cada chamada ao modelo e somar por onde ele foi gasto. Na tela, a página se chama **Costs**.

## Andamento

- [x] Proposta
- [x] Specs, design e tasks (`/opsx:propose ai-finops`)
- [x] Implementação (`/opsx:apply ai-finops`)
- [x] Conferência dos itens abaixo
- [x] Arquivamento (`/opsx:archive ai-finops`)

## Itens do PRD

- [x] Custo em dólares de cada chamada ao modelo, gravado na auditoria na hora da chamada, com o preço daquele momento
- [x] Custo de cada resposta no chat, ao lado dos tokens de entrada e saída
- [x] Custo e tokens da thread aberta no cabeçalho do chat
- [x] Página **Costs**: total, entrada e saída, custo médio por 1M tokens, por modelo, por thread e por assistant, com filtro Today, 7 days e 30 days
- [x] `GET /usage/costs` com os mesmos totais, para scripts e painéis

## Decisões

- [x] O custo é gravado na hora e nunca recalculado: se o preço mudar, o passado não muda
- [x] Modelo sem preço conhecido dá custo desconhecido ("no price"), nunca zero
- [x] O preço vem só do cache da descoberta: nenhuma chamada de rede a mais durante a resposta
- [x] Os valores são estimados pelo preço público (OpenRouter), não pela fatura do provedor
- [x] Fora desta mudança: tokens em cache (prompt caching), custo de áudio e imagem, chamadas antigas, orçamento e alertas, outras moedas

## Como conferir

- [x] Uma resposta com modelo da OpenRouter mostra o custo, e a conta à mão (tokens × preço) bate
- [x] Um modelo sem preço mostra "no price", e a thread aparece com custo parcial
- [x] O cabeçalho da thread aumenta depois de cada resposta
- [x] A página Costs mostra os totais e as três tabelas, e o filtro Today reduz os valores
- [x] Com `AGENT_STORE=memory`, a página avisa que os totais cobrem só os últimos eventos
