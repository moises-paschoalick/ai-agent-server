# 25. Configurações do canal no editor

- **Mudança:** a definir (sugestão: `channel-settings-in-editor`)
- **Origem:** teste da `stop-run` em 19/12/2026: a opção do texto de falha foi difícil de encontrar
- **Depende de:** nenhuma. Combinar com o [item 21](21-flow-editor-without-channel.md), que muda o mesmo editor

## História

Como quem configura um canal, quero ver e mudar todas as configurações dele em uma só tela, para não ter que procurar em que caixa cada opção está.

## Problema

As configurações ficam em janelas que só abrem com um clique:

- as etapas **1. Message** e **3. Output** abrem cada uma a sua janela, e o fluxo mostra só um resumo;
- o lápis abre uma janela com tudo, mas é preciso rolar até o fim;
- o editor da etapa **2. Run** (**Open editor**) não mostra as opções de mensagem e de saída.

## Andamento

- [x] Ideia registrada
- [ ] Proposta, specs, design e tasks (`/opsx:propose channel-settings-in-editor`)
- [ ] Implementação
- [ ] Conferência dos itens abaixo
- [ ] Arquivamento

## Itens do PRD

### 1. Tudo no editor

- [ ] O editor do canal mostra as configurações das três etapas: mensagem, run e saída
- [ ] Inclui a opção de avisar o contato quando não há resposta e o texto enviado

### 2. Fácil de encontrar

- [ ] Configurações agrupadas por etapa, com os mesmos nomes do fluxo
- [ ] Os valores atuais aparecem sem abrir outra janela
- [ ] Clicar em uma etapa do fluxo leva direto ao grupo dela
- [ ] Fica claro quando há mudança sem salvar

## Já existe

- O formulário com todos os campos (`ChannelEditor.tsx`), dividido por etapa e reaproveitável.
- O editor da etapa **2. Run**, com abas (`RunWorkspace.tsx`).

## Decisões em aberto

- [ ] As configurações ficam em uma aba do editor ou em um painel lateral sempre visível?
- [ ] As janelas atuais e o lápis continuam, ou o editor passa a ser o único lugar?

## Como conferir

- [ ] Uma pessoa que não conhece a tela encontra o texto de falha sem ajuda
- [ ] Todo campo do lápis também aparece no editor, e salvar em um lugar atualiza o outro
