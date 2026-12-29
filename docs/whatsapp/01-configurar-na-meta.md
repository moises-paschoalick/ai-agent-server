# 1. Configurar na Meta

[← Índice](README.md) · [Próximo: túnel →](02-testar-com-tunel.md)

Para testar, você não precisa de chip nem do aplicativo WhatsApp Business. A Meta fornece um **número de teste** para o assistente, e você escreve para ele do seu WhatsApp comum.

Os nomes das telas são os vistos em dezembro de 2026 e mudam com frequência.

## Os valores e para que servem

| Valor | Quem cria | Onde fica | Para que serve | Secreto |
| --- | --- | --- | --- | --- |
| **Phone number ID** | Meta | Configuração da API | dizer de qual número enviar; não é o telefone | não |
| **ID da conta do WhatsApp Business** (WABA) | Meta | Configuração da API | ligar a conta ao app | não |
| **Access token** | Meta | Configuração da API, ou usuário de sistema | enviar mensagens e consultar o número | **sim** |
| **App secret** | Meta | Configurações do app → Básico | conferir que a notificação veio da Meta | **sim** |
| **Callback URL** | Agent Server | tela do canal | endereço que a Meta chama | não |
| **Verify token** | Agent Server | tela do canal | provar à Meta que o endereço é seu | pouco: só serve na verificação |

Não cole o access token nem o app secret em chats, prints ou commits.

## Passo a passo

### 1. Crie o app

Em [developers.facebook.com/apps](https://developers.facebook.com/apps), crie um app com o caso de uso **Conectar-se com clientes pelo WhatsApp** (*Connect with customers through WhatsApp*) e escolha ou crie um portfólio empresarial.

**Confira o endereço do portfólio** nas informações da empresa, em [business.facebook.com/settings](https://business.facebook.com/settings). Para falar com números do Brasil, o país pode fazer diferença: veja o [erro 130497](03-problemas-e-solucoes.md#130497-conta-restrita-para-o-país).

### 2. Copie os valores

1. Em **Configuração da API** (*API Setup*), copie o **Phone number ID** e o **ID da conta do WhatsApp Business**.
2. Clique em **Gerar token de acesso**. Se a janela perguntar quais contas liberar, marque a do número de teste.
3. Em **Configurações do app → Básico** (*App settings → Basic*), clique em **Mostrar** e copie o **App secret**.

O token dessa tela é temporário. O do teste de 27/12 vencia poucas horas depois. Para uso contínuo, crie um [token de usuário de sistema](04-numero-proprio-e-producao.md#token-que-dura-mais).

### 3. Cadastre quem vai receber

Com o número de teste, a Meta só entrega a números cadastrados. No campo **Destinatário**, adicione o seu celular e confirme o código.

**No Brasil, cadastre o número com e sem o 9** depois do DDD. O WhatsApp pode identificar a conta sem ele, e a resposta vai para o número que o WhatsApp informa.

> **Não use a tela "Registre seu número de telefone do WhatsApp"** para isso. Ela é a da produção e cadastra o número **da empresa**. Não ponha ali o seu número pessoal.

### 4. Crie o canal

No Agent Server, em **Channels → New channel → WhatsApp**:

- escolha o assistant;
- preencha o Phone number ID, o access token e o app secret;
- em **Allowed numbers**, ponha o seu número com 55 e DDD. Aqui, com ou sem o 9 dá no mesmo. Com a lista vazia, qualquer pessoa pode usar o assistente;
- clique em **Activate**. O canal deve ficar "connected" e mostrar o número.

### 5. Ligue o webhook

O servidor precisa de um endereço `https` público: um [túnel](02-testar-com-tunel.md) ou uma [hospedagem](04-numero-proprio-e-producao.md#na-railway).

1. No painel, abra **Webhook** no canal e copie a Callback URL e o Verify token.
2. Se o painel estiver aberto por `localhost`, troque `http://localhost:3947` pelo endereço público **ao colar na Meta**. No painel, o campo é só para copiar: ele mostra o endereço da barra do navegador.
3. Na Meta, em **Configuração** (*Configuration*), cole os dois e clique em **Verificar e salvar**. O canal passa a mostrar "verified".
4. Em **Campos do webhook**, assine **messages**. A verificação não faz isso por você.

O botão **New** do painel troca o Verify token. A troca não afeta um webhook já verificado, mas a próxima verificação precisa do novo.

### 6. Ligue a conta do WhatsApp ao app

**Este passo é fácil de esquecer.** Mesmo com o webhook verificado e `messages` assinado, a conta do WhatsApp pode não estar ligada ao seu app. Os eventos aparecem na tela da Meta e nunca chegam ao servidor.

Em um terminal, para o token não aparecer na tela nem no histórico:

```bash
read -rp "ID da conta do WhatsApp Business: " WABA
read -rsp "Access token: " TOKEN; echo

# apps ligados hoje: o seu precisa estar na lista
curl "https://graph.facebook.com/v27.0/$WABA/subscribed_apps" -H "Authorization: Bearer $TOKEN"

# liga o app dono do token
curl -X POST "https://graph.facebook.com/v27.0/$WABA/subscribed_apps" -H "Authorization: Bearer $TOKEN"

unset TOKEN
```

O `POST` deve responder `{"success":true}`. O `WA DevX Webhook Events 1P App`, que pode aparecer na lista, é um app da própria Meta.

### 7. Mande "oi"

Do seu WhatsApp, escreva para o número de teste. A mensagem aparece no canal, no painel. Se algo falhar, veja [Problemas e soluções](03-problemas-e-solucoes.md).

## Fontes

- [Primeiros passos](https://developers.facebook.com/documentation/business-messaging/whatsapp/get-started)
- [Números de telefone](https://developers.facebook.com/documentation/business-messaging/whatsapp/business-phone-numbers/phone-numbers)
