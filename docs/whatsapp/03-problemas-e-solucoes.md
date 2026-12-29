# 3. Problemas e soluções

[← Túnel](02-testar-com-tunel.md) · [Índice](README.md) · [Próximo: número próprio →](04-numero-proprio-e-producao.md)

## Descubra onde parou

| O que você vê | Onde parou | Vá para |
| --- | --- | --- |
| A Meta não aceita a Callback URL | verificação | [A verificação falha](#a-verificação-falha) |
| Mandou "oi" e o painel continua em "No messages yet" | entre a Meta e o servidor | [A mensagem não chega](#a-mensagem-não-chega-ao-servidor) |
| A mensagem aparece com falha no envio | a Meta recusou a resposta | [A Meta recusa](#a-meta-recusa-a-resposta) |
| A saída passa de "sent" para "failed", ou fica em "sent" e nada chega | entrega | [Aceita e não entregue](#aceita-pela-meta-e-não-entregue) |

Para ver o que a Meta chamou, na pasta do projeto:

```bash
docker compose logs --since 15m frontend | grep /public/whatsapp
```

- **GET com 200:** a verificação foi aceita.
- **POST com 200:** uma notificação chegou. Pode ser uma mensagem ou só um status.
- **POST com 401:** assinatura errada. Confira o **App secret** do canal.
- **Nenhum POST:** a Meta não está chamando o seu servidor.

## A verificação falha

- O túnel está aberto, e o endereço é o atual?
- A Callback URL na Meta começa com `https://` e termina em `/webhook`?
- O Verify token é o que o canal mostra agora? O botão **New** cria outro.

## A mensagem não chega ao servidor

Nesta ordem:

1. **Campo `messages`:** em **Configuração → Campos do webhook**, precisa estar **Assinado**.
2. **Conta ligada ao app:** consulte e ligue com o [`subscribed_apps`](01-configurar-na-meta.md#6-ligue-a-conta-do-whatsapp-ao-app). Foi a causa no teste de 27/12. O sinal: os eventos aparecem em **Verifique webhooks de teste**, na Meta, e nenhum POST chega aqui.
3. **Botão Teste** na linha `messages`: mostra se a Meta alcança o servidor.
4. **App não publicado:** veja se a tela de Configuração tem algum aviso. No teste, as mensagens chegaram depois do passo 2, sem nenhuma mudança na publicação do app.

Depois de corrigir, mande uma mensagem nova. As que você mandou antes podem não ser reenviadas.

### `subscribed_apps` responde erro 100, subcódigo 33

"Object does not exist, cannot be loaded due to missing permissions": o ID está errado ou o token não alcança a conta. Confira se usou o ID da **conta**, e não o do número, e gere o token de novo, liberando a conta certa. Para ver as permissões do token:

```bash
read -rsp "Access token: " TOKEN; echo
curl -sG "https://graph.facebook.com/v27.0/debug_token" --data-urlencode "input_token=$TOKEN" -H "Authorization: Bearer $TOKEN"
unset TOKEN
```

Em `scopes`, precisam aparecer `whatsapp_business_management` e `whatsapp_business_messaging`. `expires_at` é a validade, em segundos Unix (`date -d @VALOR`).

## A Meta recusa a resposta

### 131030: destinatário fora da lista

Só acontece com o número de teste. No Brasil, a causa comum é o **nono dígito**:

| | Exemplo |
| --- | --- |
| Cadastrado na Meta | `+55 11 98765-4321` |
| Como o WhatsApp identifica a conta | `55 11 8765-4321` |

O servidor responde para o número que o WhatsApp informa. Para a Meta, os dois são diferentes, e o segundo não está na lista. Cadastre também o número **sem o 9** e clique em **Retry** na mensagem, ou mande outra.

O **Allowed numbers** do canal já trata os dois como a mesma pessoa.

### Token vencido

O token da Configuração da API dura pouco. A mensagem chega, mas a resposta não sai. Gere outro, edite o canal, cole e salve, sem desativá-lo.

### Janela de 24 horas (131047)

A Meta só aceita respostas até 24 horas depois da última mensagem do contato. A pessoa precisa escrever de novo.

## Aceita pela Meta e não entregue

**"sent" quer dizer que a Meta aceitou a resposta, não que a entregou.** Se a entrega falhar, a Meta avisa segundos depois. A saída passa para **failed**, com o motivo na linha da mensagem, em **Channels**. **Retry** envia só o que não chegou, e vale a pena depois de resolver a causa.

Mensagens enviadas antes dessa mudança (28/12/2026) continuam como "sent".

Se ficar em "sent" e nada chegar, veja o aviso na própria Meta:

1. Na Meta, abra **Configuração da API → Verifique webhooks de teste**.
2. Abra o **Payload** mais recente e procure `"statuses"`.
3. Se `"status"` for `"failed"`, o motivo está em `"errors"`.

### 130497: conta restrita para o país

"Business account is restricted from messaging users in this country."

A [documentação da Meta](https://developers.facebook.com/documentation/business-messaging/whatsapp/support/error-codes) diz que restrições entre países podem afetar mensagens para o **Brasil** e a Indonésia, inclusive respostas. Ela manda:

- comparar o país do **endereço do portfólio empresarial** com o de quem recebe;
- conferir a [política de mensagens](https://business.whatsapp.com/policy) para a categoria do negócio;
- se a restrição parecer errada, falar com o [suporte](https://business.facebook.com/direct-support), com o Phone number ID, o país e o ID da mensagem.

O que tentar, do mais simples ao mais trabalhoso:

1. Pôr no portfólio o endereço verdadeiro da empresa e mandar outra mensagem.
2. Usar um [número brasileiro próprio](04-numero-proprio-e-producao.md). O de teste é dos EUA (`+1 555`), e isso **pode** ser parte do problema. A Meta não diz se é.
3. Falar com o suporte.

Nenhuma dessas saídas foi confirmada por nós ainda. A Meta também não informa quanto tempo a mudança de endereço leva para valer, nem se verificar a empresa resolve.
