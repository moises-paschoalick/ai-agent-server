# 24. Menos chamadas repetidas na tela Channels

- **Mudança:** a definir (sugestão: `lighter-polling`)
- **Origem:** pergunta em 19/12/2026 sobre as várias chamadas a `GET /api/channels/{id}/messages?limit=50`
- **Depende de:** nenhuma

## Problema

A tela Channels consulta o servidor a cada 3 segundos, porque ele não avisa o navegador quando algo muda. São duas chamadas por ciclo: a lista de canais e as 50 mensagens mais recentes. Elas só leem o banco, sem chamar o modelo, mas parte é desperdício:

- continua com o **2. Run** aberto e com o item **Playground** selecionado, quando as mensagens do canal não aparecem;
- o intervalo é o mesmo com o canal parado;
- uma chamada nova sai mesmo que a anterior não tenha terminado;
- as 50 mensagens voltam inteiras, mesmo sem mudança.

## Andamento

- [x] Ideia registrada
- [ ] Proposta, specs, design e tasks (`/opsx:propose lighter-polling`)
- [ ] Implementação
- [ ] Conferência dos itens abaixo
- [ ] Arquivamento

## Itens do PRD

### 1. Só o necessário

- [ ] Buscar as mensagens do canal só quando elas estão na tela
- [ ] Não começar uma consulta antes de a anterior terminar

### 2. Intervalo conforme a atividade

- [ ] 3 segundos com alguma run ativa, e de 10 a 15 segundos com tudo parado
- [ ] Consultar na hora ao voltar para a aba do navegador, trocar de canal ou fazer uma ação
- [ ] O mesmo para o item **Playground** de Channels

### 3. Depois, se fizer falta

- [ ] O servidor avisar o navegador por SSE. Só compensa com muitos canais ou vários usuários

## Já existe

- A consulta para com a aba do navegador escondida (`useVisiblePolling`).

## Decisões em aberto

- [ ] Uma mensagem nova num canal parado pode demorar até 15 segundos para aparecer?

## Como conferir

- [ ] Com o **2. Run** aberto, a aba Network do navegador não mostra chamadas de mensagens
- [ ] Com o canal parado, o intervalo aumenta; com uma run ativa, volta a 3 segundos
- [ ] Uma mensagem do Telegram aparece sem recarregar a página
