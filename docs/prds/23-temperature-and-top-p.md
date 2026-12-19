# 23. Temperature e top P: simplificar e limitar

- **Mudança:** a definir (sugestão: `sampling-controls`)
- **Origem:** teste com temperature 2 em 19/12/2026: texto muito longo e sem sentido
- **Depende de:** nenhuma; o botão para parar está no [item 22](22-stop-a-run.md)

## Problema

- A tela oferece temperature até 2, e nesse valor o modelo alucina e não para de escrever.
- São dois campos técnicos que mexem em coisas parecidas. Quem não os conhece pode piorar o assistant sem saber por quê.
- Parte dos modelos nem aceita esses campos, e o servidor deixa de enviá-los.

## Andamento

- [x] Ideia registrada
- [ ] Avaliação (item 1)
- [ ] Proposta, specs, design e tasks (`/opsx:propose sampling-controls`)
- [ ] Implementação
- [ ] Conferência dos itens abaixo
- [ ] Arquivamento

## Itens do PRD

### 1. Avaliar antes: estes campos ajudam?

- [ ] Rodar os mesmos pedidos com temperature 0, 0.3, 0.7, 1, 1.5 e 2, em pelo menos três modelos: conversa, resposta com tool e resposta em formato fixo
- [ ] Medir respostas sem sentido, tamanho, e tool chamada com os argumentos certos
- [ ] Repetir com top P em 0.1, 0.5 e 1
- [ ] Levantar quantos dos modelos recomendados aceitam os dois campos
- [ ] Com o resultado, escolher uma das opções:

| Opção | Como fica |
|---|---|
| **A. Escondidos** | Os dois vão para uma seção **Advanced**, fechada; o padrão serve para quase todos |
| **B. Um controle simples** | Um slider de **Precise** a **Creative**, que define a temperature; top P só em **Advanced** |
| **C. Os dois visíveis** | Como hoje, só que com slider |

Sugestão inicial, a confirmar na avaliação: **B**.

### 2. Slider no lugar do dropdown

- [ ] Slider para temperature e para top P, com o valor ao lado, que também pode ser digitado
- [ ] **Default** continua possível: um botão volta ao padrão, e sem valor escolhido nada é gravado no assistant
- [ ] Desativado, com a explicação, quando o modelo não aceita os campos
- [ ] Igual no editor e na criação do assistant, e usável só com o teclado

### 3. Limitar a temperature

- [ ] Máximo menor que 2 na tela (sugestão: 1), conforme a avaliação
- [ ] Um assistant que já tem um valor maior continua com ele até ser editado, com um aviso

## Já existe

- Os campos com dropdown e explicação, nas duas telas (`AssistantEditor` e `AssistantOnboarding`).
- O padrão do servidor, 0.3, usado quando o assistant não define a temperature.
- O aviso de que o modelo não aceita os campos.
- O servidor aceita temperature de 0 a 2 e top P de 0 a 1.

## Decisões em aberto

- [ ] Limitar só na tela ou também na API? Sugestão: só na tela, porque `/v1` segue o contrato da OpenAI, que aceita até 2, e um cliente atual quebraria
- [ ] O máximo deve mudar conforme o provedor?

## Como conferir

- [ ] Criar um assistant sem mexer nos campos não grava temperature nem top P
- [ ] A tela não deixa escolher acima do máximo
- [ ] Abrir e salvar um assistant com temperature 2 não muda o valor sem avisar
- [ ] O resultado da avaliação está registrado na documentação
