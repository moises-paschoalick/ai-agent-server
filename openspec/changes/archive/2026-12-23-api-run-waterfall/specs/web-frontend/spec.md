## MODIFIED Requirements

### Requirement: Chamadas na run da API
Ao abrir uma run em **Channels** › **API**, a tela SHALL mostrar, acima do log, uma seção **Calls** em cascata: as chamadas do programa em volta da run, mais antiga primeiro, com hora, método, rota, status HTTP e duração em colunas fixas e uma barra na posição e no tamanho de cada chamada, num eixo de tempo comum com o lado do servidor; num grupo de consultas, quantas foram e o último status lido, com a barra do primeiro ao último `GET`. A seção se atualiza enquanto a run não termina.

#### Scenario: Programa que não enviou o resultado
- **WHEN** uma run está em `requires_action` e o programa só a consultou depois disso
- **THEN** a seção mostra o grupo de consultas com o último status `requires_action`, nenhum envio de resultado depois dele, e a tool do cliente como aguardando

#### Scenario: Colunas alinhadas
- **WHEN** a seção lista chamadas com rotas de tamanhos diferentes
- **THEN** o status, a duração e o começo das barras ficam alinhados de uma linha para outra

## ADDED Requirements

### Requirement: Lado do servidor na cascata
A seção **Calls** SHALL mostrar, na mesma sequência das chamadas do programa e por ordem de início, o que o servidor fez na run, cada linha marcada com o seu lado (`LLM`, `TOOL`): cada chamada ao modelo com a barra dividida em "até o primeiro token" e "resposta", e cada tool com a sua duração. A tool do cliente aparece como espera do programa, ou como aguardando enquanto ele não envia o resultado. Ao passar o mouse numa barra, a tela mostra os números dela.

#### Scenario: Sequência por horário
- **WHEN** o programa criou a run, o modelo começou a responder e o programa passou a consultar a run
- **THEN** a linha do modelo aparece entre a criação da run e o grupo de consultas, na ordem em que cada um começou

#### Scenario: Tool do cliente aguardando
- **WHEN** a run está em `requires_action` e o programa não enviou o resultado
- **THEN** a tool do cliente aparece como aguardando, com a barra crescendo até a hora atual

#### Scenario: Modelo lento para começar
- **WHEN** uma chamada ao modelo levou 2 s até o primeiro token e 0,5 s para o resto
- **THEN** a barra dessa chamada mostra a parte até o primeiro token maior que a da resposta, e ao passar o mouse mostra os dois tempos
