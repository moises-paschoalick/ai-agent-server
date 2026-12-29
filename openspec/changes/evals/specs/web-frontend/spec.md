# Spec Delta

## ADDED Requirements

### Requirement: Tela Evals
O painel SHALL ter a tela Evals, com os conjuntos de perguntas e as avaliações de cada um. Nela se criam, editam e apagam conjuntos e perguntas, uma a uma ou colando um JSON.

#### Scenario: Perguntas coladas
- **WHEN** a pessoa cola um JSON com 9 perguntas válidas
- **THEN** a tela mostra as 9 antes de salvar

#### Scenario: JSON com erro
- **WHEN** uma das perguntas coladas não tem resposta esperada
- **THEN** a tela indica qual é, e nada é salvo

### Requirement: Início da avaliação no painel
Antes de iniciar, o painel SHALL mostrar o número de casos e avisar que as chamadas são pagas com as chaves do servidor. Com um assistant que tem fluxos, a tela os lista e pede uma confirmação separada.

#### Scenario: Assistant com fluxo
- **WHEN** a pessoa escolhe um assistant com o fluxo `criar_pedido`
- **THEN** o botão de iniciar só é liberado depois de confirmar que o fluxo será executado de verdade

### Requirement: Resultado da avaliação no painel
O painel SHALL mostrar, por configuração, os acertos, as respostas parciais, o recall, o MRR, o custo e o tempo, e a lista de casos com pergunta, respostas esperada e obtida, nota, motivo e trechos. Cada caso abre o log da run e permite corrigir a nota.

#### Scenario: Busca certa e resposta errada
- **WHEN** a passagem veio, mas a nota é `incorrect`
- **THEN** o caso mostra as duas informações, para separar falha do modelo de falha da busca

#### Scenario: Poucos casos
- **WHEN** uma configuração tem menos de 30 casos avaliados
- **THEN** a tela avisa que a diferença entre configurações pode ser acaso
