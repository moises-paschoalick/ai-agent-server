## ADDED Requirements

### Requirement: Custo de cada resposta
O chat SHALL mostrar, em cada resposta do modelo recebida na sessão, o custo em dólares ao lado dos tokens de entrada e saída. Sem custo conhecido, SHALL mostrar "no price" no lugar do valor, e nunca "$0".

#### Scenario: Resposta com custo
- **WHEN** a resposta chega com `cost_usd` 0,0011, `prompt_tokens` 1000 e `completion_tokens` 200
- **THEN** a mensagem mostra os tokens e o custo de US$ 0.0011

#### Scenario: Resposta sem preço
- **WHEN** a resposta chega com `cost_usd` `null`
- **THEN** a mensagem mostra os tokens e "no price"

### Requirement: Custo da thread no cabeçalho
O cabeçalho do chat SHALL mostrar o custo e os tokens da thread aberta, lidos de `GET /usage/costs?thread_id=...`, e atualizar os valores depois de cada resposta. Quando a thread tem chamadas sem preço, o valor SHALL vir marcado como parcial.

#### Scenario: Nova resposta
- **WHEN** chega uma resposta na thread aberta
- **THEN** o custo e os tokens do cabeçalho aumentam

#### Scenario: Thread com chamadas sem preço
- **WHEN** a thread tem uma chamada sem preço
- **THEN** o custo aparece marcado como parcial, com a dica de quantas chamadas ficaram sem preço

### Requirement: Página de custos
O front SHALL ter uma página **Costs**, no menu, com os dados de `GET /usage/costs` e o filtro de período **Today**, **7 days** e **30 days** (padrão). A página SHALL mostrar o custo total, o de entrada e o de saída, os tokens, o custo médio por 1M tokens, as chamadas sem preço, e as tabelas por modelo, por thread (com link para abrir a thread) e por assistant, do mais caro ao mais barato.

#### Scenario: Trocar o período
- **WHEN** o usuário escolhe **Today**
- **THEN** a página mostra os totais e as tabelas só com as chamadas de hoje

#### Scenario: Abrir uma thread cara
- **WHEN** o usuário clica numa thread da tabela por thread
- **THEN** o chat abre essa thread

#### Scenario: Sem chamadas
- **WHEN** não houve chamadas no período
- **THEN** a página mostra US$ 0 e uma mensagem de que não há gastos no período

### Requirement: Avisos da página de custos
A página **Costs** SHALL dizer que os valores são estimados pelo preço público dos modelos, e avisar quando o armazenamento é em memória e os totais cobrem só os últimos eventos.

#### Scenario: Servidor em memória
- **WHEN** `GET /usage/costs` responde com `store` `memory`
- **THEN** a página mostra o aviso de que os totais cobrem só os últimos eventos
