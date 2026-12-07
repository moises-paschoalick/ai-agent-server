# Design

## Context

A motivação está em proposal.md, na seção Why. O que já existe e molda a solução:

- **Vínculo:** `channel_contacts.thread_id` guarda a thread atual do contato, com `ON DELETE SET NULL`. `ChannelStore` já tem `setContactThread` e `clearContactThreads`.
- **Uso:** `ChannelProcessor.admit` lê o vínculo depois de ler o arquivo, cria a thread se ele é null e grava o `threadId` na mensagem. Daí em diante só usa o `threadId` da mensagem, inclusive em `retry`.
- **Mesma thread em dois clientes:** quando o playground está usando a thread, o worker recebe `ActiveRunException`, espera e tenta de novo.
- **Contexto dos arquivos:** o texto de um PDF enviado pelo chat já entra nas runs da mesma thread.
- **Instância única:** as regras de canal rodam em métodos `synchronized` de `ChannelService`.

## Goals / Non-Goals

**Goals:**
- Trocar a thread sem mudar como a mensagem é processada.
- Impedir por engano que um contato receba a conversa de outro.

**Non-Goals:**
- Controlar o que o contato pode ler dentro da thread escolhida.

## Decisions

### D1. Escolha por contato, não por canal

Uma thread única para o canal seria mais simples, mas juntaria todos os que escrevem ao bot na mesma conversa. Sem grupo obrigatório, qualquer pessoa poderia perguntar pelos dados de outra.

Uma thread por mensagem também foi descartada: o assistant perderia o contexto a cada pergunta.

### D2. Rotas de contato

| Rota | Corpo | Resposta |
| --- | --- | --- |
| `GET /channels/{id}/contacts` | — | lista paginada (`limit`, `after`) de `{id, name, thread_id}` |
| `POST /channels/{id}/contacts/{contactId}` | `{"thread_id": "thread_..."}` ou `{"thread_id": null}` | o contato atualizado |

`thread_id` é obrigatório no corpo, porque null tem significado. O `POST` para alterar segue o padrão de `/channels`.

A ordem vem da maior `seq` das mensagens do contato, pelo índice `channel_messages_contact`. Contatos sem mensagens ficam no fim, por id.

### D3. Vínculo do worker só quando não há escolha

Hoje o worker cria a thread e grava o vínculo sem condição. Se a escolha chegasse entre a leitura e a gravação, seria perdida. O store ganha uma operação que grava a thread só se o vínculo ainda é null e devolve a que ficou valendo. Se a criada pelo worker não for usada, ela é apagada.

### D4. Quando a thread é de outro contato

`ChannelService` recusa a thread em dois casos, consultados no store:

1. Ela é a atual de outro contato, em qualquer canal. Assim cada thread tem no máximo um contato, e `contact` no resumo é um valor só.
2. Ela tem mensagens de canal com outro id do Telegram. Cobre a conversa antiga de outra pessoa, depois de uma troca de assistant ou de thread.

O método é `synchronized`, e o worker só vincula threads que acabou de criar. Por isso não é preciso um índice único nem migração.

Se a thread for apagada durante a escolha, a chave estrangeira recusa a gravação, e a resposta é o mesmo 400 de thread inexistente.

### D5. Contato no resumo das threads

`ThreadController` junta aos resumos os vínculos atuais, obtidos do `ChannelStore` em uma consulta. Os stores de conversa continuam sem conhecer canais.

Alternativa: usar o `channel_id` que a thread de canal já tem no `metadata`. Ele diz onde a thread nasceu, não quem a usa agora, e não existe em uma thread do playground escolhida para um contato.

### D6. Escolha salva com o formulário

As threads ficam no formulário de **2. Run** e são gravadas no mesmo **Save**, uma chamada por contato alterado, depois do canal. Se uma for recusada, as já gravadas permanecem, e o formulário mostra o motivo da que faltou.

Trocar o assistant apaga os vínculos. Por isso, com o assistant alterado e não salvo, a lista fica desabilitada.

As opções vêm de `GET /threads/summaries`, já usado pelo menu. As threads com `contact` de outra pessoa aparecem desabilitadas. O caso 2 de D4 só é conhecido pelo backend e aparece como erro ao salvar.

### D7. Thread lembrada no navegador

`agentServer.currentThread` no `localStorage`, como as outras preferências do playground. Ao carregar, o front pede o histórico dessa thread: 404 apaga a lembrança e abre uma conversa nova. Outro erro é mostrado e mantém a thread, para um backend reiniciando não levar a mensagem seguinte a outra conversa.

O assistant selecionado já é lembrado à parte e não muda com a reabertura.

## Risks / Trade-offs

- [A thread escolhida tem dados que o contato não deveria ver] → aviso na tela; a escolha é de quem opera o canal.
- [Depois da retenção (30 dias), as mensagens de canal somem e o caso 2 de D4 não reconhece uma conversa antiga de outra pessoa] → a thread atual continua protegida pelo vínculo; as antigas aparecem com título e podem ser abertas antes de escolher.
- [O Telegram mostra a conversa inteira, mas o assistant só conhece a thread atual] → explicado na tela e no README.
- [O assistant do canal responde em uma thread que outro assistant começou e pode imitar o anterior] → é o comportamento de threads no `/v1`; a lista mostra o assistant que respondeu por último.

## Migration Plan

Sem migração. Os contatos atuais mantêm as suas threads. Voltar à versão anterior também mantém a thread escolhida, porque o vínculo é o mesmo.
