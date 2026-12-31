<p align="right"><a href="whatsapp.md">ENG</a> | <strong>PT</strong></p>

# Canais do WhatsApp

[← Voltar ao README](../../README.pt-BR.md)

## TL;DR

- **O que é:** um número do WhatsApp Business respondido por um assistant, pela API oficial da Meta.
- **Como:** crie o app na Meta, crie o canal com o Phone number ID, o token e o App secret, depois configure o webhook e ligue a conta ao app.
- **Precisa de:** um endereço público `https`. Para testar sem a Meta, use o simulador.
- **Cuidado:** a Meta cobra pelas respostas e só as aceita até 24 horas depois da última mensagem do contato.

---

Um canal do WhatsApp liga um número do WhatsApp Business a um assistant, pela Cloud API, a API oficial da Meta, sem integrador no meio. As etapas, as mensagens, os fluxos e as threads são os dos [canais do Telegram](telegram.pt-BR.md); aqui está só o que é diferente.

- [Testar sem conta na Meta](#testar-sem-conta-na-meta)
- [Conectar um número real](#conectar-um-número-real)
- [Quando algo falha](#quando-algo-falha)
- [Como funciona](#como-funciona)
- [Custos e regras da Meta](#custos-e-regras-da-meta)
- [Roteiro de teste com o número de teste da Meta](#roteiro-de-teste-com-o-número-de-teste-da-meta)

> **Testado em parte com a Meta.** Com o número de teste da Meta, um texto foi recebido e respondido, e a Meta aceitou a resposta, mas não a entregou no Brasil ([130497](#quando-algo-falha)). Voz só foi testada com o simulador; imagem e PDF, nos testes automáticos. Siga o [roteiro de teste](#roteiro-de-teste-com-o-número-de-teste-da-meta) antes de usá-lo com clientes. O primeiro teste, passo a passo, está em [docs/whatsapp](../whatsapp/README.md).

## Testar sem conta na Meta

O `tools/whatsapp-sim/sim.py` faz o papel da Meta: só precisa do Python 3.8 ou mais novo.

1. Aponte o servidor para o simulador, no `.env`, e suba-o de novo:

   ```bash
   AGENT_WHATSAPP_API_URL=http://host.docker.internal:8970   # docker compose
   AGENT_WHATSAPP_API_URL=http://localhost:8970              # backend fora do Docker
   ```

2. Inicie o simulador, para ele responder quando o canal for criado. O endereço do webhook só existe depois disso, então use qualquer um por enquanto:

   ```bash
   python3 tools/whatsapp-sim/sim.py http://localhost:3947/ --app-secret teste --host 172.17.0.1
   ```

   `--host 172.17.0.1` é o endereço desta máquina para os containers no Linux. Tire essa opção no Docker Desktop ou com o backend fora do Docker.
3. Em **Channels**, **New channel**, escolha **WhatsApp**: phone number ID `100000000000001`, qualquer access token e `teste` como app secret. Clique em **Activate**.
4. Pare o simulador (`/quit`) e inicie-o de novo com a **Callback URL** do canal.
5. Digite `/verify` e o **Verify token** do canal e, depois, uma mensagem. A resposta aparece no terminal, e a mensagem, na tela.

`/audio`, `/image` e `/pdf` mandam um arquivo, `/again` repete a última notificação, `/hide` esconde o número da pessoa e `/fail 131047` recusa a próxima resposta como a Meta faz fora da janela de 24 horas. `/undelivered 130497` aceita a próxima resposta e depois avisa que ela não chegou. Tire a `AGENT_WHATSAPP_API_URL` para voltar à Meta.

## Conectar um número real

Os nomes das telas da Meta são os de dezembro de 2026 e mudam com frequência.

1. Em [developers.facebook.com](https://developers.facebook.com/apps), crie um app com o caso de uso **Conectar-se com clientes pelo WhatsApp**, em um portfólio empresarial. A Meta dá um número de teste, que só responde aos números cadastrados como destinatários.
2. Em **Configuração da API** (ou **Etapa 1. Experimente**), copie o **Phone number ID** (não é o número de telefone) e o id da **conta do WhatsApp Business**, que também aparece como "Identificação da conta de mensagens". O **App secret** fica em **Configurações do app → Básico**.
3. Crie o access token. O gerado nessa mesma tela basta para um primeiro teste, mas dura poucas horas. Para uso contínuo, crie um usuário de sistema nas configurações do portfólio empresarial, dê a ele o app e a conta do WhatsApp e gere um token com `business_management`, `whatsapp_business_messaging` e `whatsapp_business_management`. Se escolher uma validade, como 60 dias, anote a data: com o token vencido, o canal recebe e não responde.
4. Em **Channels**, crie um canal do WhatsApp com o Phone number ID, o token e o App secret e clique em **Activate**. O servidor confere o token e o número com a Meta.
5. Em **Configuração**, cole a **Callback URL** e o **Verify token** que o canal mostra e assine o campo **messages**, que é um passo separado. O canal mostra quando a Meta o verificou.
6. Ligue a conta do WhatsApp ao app. Sem isso, o webhook é verificado e nenhuma mensagem chega. A resposta tem de ser `{"success":true}`:

   ```bash
   read -rp "ID da conta do WhatsApp Business: " WABA
   read -rsp "Access token: " TOKEN; echo
   curl -X POST "https://graph.facebook.com/v27.0/$WABA/subscribed_apps" -H "Authorization: Bearer $TOKEN"
   unset TOKEN
   ```

### O endereço público

A Meta só chama um endereço `https`. Em um servidor com domínio (na Railway, por exemplo), o do playground serve: só `/public/whatsapp/` fica aberto sem login.

Na sua máquina, um Cloudflare Tunnel dá esse endereço, de graça.

#### Túnel rápido, sem conta nem domínio

Para um teste curto. Ele abre o **playground inteiro** para a internet, atrás do login, então troque a senha antes.

1. Defina uma `FRONTEND_PASSWORD` forte no `.env` (`openssl rand -hex 16` gera uma) e suba os containers de novo. O `unset` importa quando o seu terminal exporta essas variáveis: elas valeriam no lugar do `.env`.

   ```bash
   unset FRONTEND_USER FRONTEND_PASSWORD
   docker compose up -d
   ```

2. Instale o `cloudflared`. No Ubuntu ou Debian de 64 bits (para outros, veja os [downloads da Cloudflare](https://developers.cloudflare.com/tunnel/downloads/)):

   ```bash
   curl -L -o /tmp/cloudflared.deb https://github.com/cloudflare/cloudflared/releases/latest/download/cloudflared-linux-amd64.deb
   sudo dpkg -i /tmp/cloudflared.deb
   ```

3. Abra o túnel e deixe o terminal aberto:

   ```bash
   cloudflared tunnel --url http://localhost:3947
   ```

4. Copie o endereço `https://....trycloudflare.com` que aparece e abra o playground por ele: a Callback URL do canal já sai com o endereço certo.
5. Ao terminar, feche com `Ctrl+C`. O endereço muda a cada vez que o túnel é aberto, e aí a Callback URL precisa ser atualizada na Meta.

#### Túnel com nome, com um domínio na Cloudflare

O endereço é fixo, e **só o caminho do webhook** fica aberto. Com um [túnel com nome](https://developers.cloudflare.com/tunnel/advanced/local-management/configuration-file/), no `config.yml`:

```yaml
tunnel: <id do túnel>
credentials-file: /home/voce/.cloudflared/<id do túnel>.json
ingress:
  - hostname: whatsapp.exemplo.com
    path: ^/public/whatsapp/
    service: http://localhost:3947
  - service: http_status:404
```

## Quando algo falha

| O que aparece | Causa e solução |
| --- | --- |
| O webhook foi verificado, mas nenhuma mensagem chega | o campo **messages** não está assinado, ou a conta não está ligada ao app (passos 5 e 6) |
| `subscribed_apps` responde erro 100, subcódigo 33 | id errado (é o da conta, não o do número) ou token sem acesso a essa conta |
| 131030: destinatário fora da lista | só com o número de teste: cadastre o número da pessoa. No Brasil, com e sem o 9 depois do DDD |
| 131047: mais de 24 horas | só o contato pode retomar a conversa |
| 130497: conta restrita para o país | a Meta restringe mensagens entre alguns países, como para o Brasil. Compare o país do endereço do portfólio empresarial com o do contato; veja os [códigos de erro da Meta](https://developers.facebook.com/documentation/business-messaging/whatsapp/support/error-codes) |
| As mensagens chegam e as respostas falham com erro de token | o token venceu: digite um novo no canal |

## Como funciona

- **Webhook:** cada canal tem o seu endereço. Toda notificação é conferida com o app secret (`X-Hub-Signature-256`) antes de qualquer gravação, e uma repetida é respondida uma vez só. Até 1 MB cada e 600 por minuto em cada canal.
- **O que ele lê:** texto e, com as opções do canal, áudio, imagens e PDF. Figurinhas, localizações, contatos, reações e grupos são ignorados.
- **Respostas:** com a formatação do WhatsApp, em mensagens de até 4096 caracteres, a primeira como réplica. Links vão como texto e endereço. A resposta em voz vai como arquivo de áudio, não como nota de voz.
- **Lido e digitando:** a mensagem é marcada como lida ao ser aceita, e o contato vê "digitando…" se a opção estiver ligada.
- **Números permitidos:** com uma lista, quem está fora dela recebe o texto de recusa. Números do Brasil valem com ou sem o 9 depois do DDD, porque as contas mais antigas não o têm.
- **Quem esconde o número:** a Meta manda um id como `BR.1234...` no lugar dele. A pessoa é respondida, a menos que o canal tenha uma lista de números. Se o número aparecer depois, passa a ser outro contato.
- **24 horas:** a Meta só aceita respostas até 24 horas depois da última mensagem do contato. Um **Retry** depois disso falha, e a mensagem diz o motivo. Mensagens que iniciam a conversa (templates) não são suportadas.
- **Recusas da Meta:** excesso de chamadas e falhas temporárias são repetidos até três vezes. Depois de uma falha do lado da Meta (HTTP 5xx), a mensagem pode, raramente, chegar duas vezes. Um token vencido ou a janela fechada falham na hora.
- **Aceita e não entregue:** a Meta pode aceitar uma resposta e avisar depois que ela não chegou (por uma restrição de país, por exemplo). A saída passa de "sent" para "failed", com o motivo da Meta, e **Retry** envia o que não chegou.
- **Token vencido:** digite o novo no canal, que pode continuar ativo.
- **Reinício:** com `AGENT_STORE=memory`, contatos e mensagens se perdem. A Meta entrega de novo o que o servidor não conseguiu receber.

| Variável | Padrão | O que é |
| --- | --- | --- |
| `AGENT_WHATSAPP_API_URL` | `https://graph.facebook.com` | endereço da Graph API; outro, só para o simulador |
| `AGENT_WHATSAPP_GRAPH_VERSION` | `v27.0` | versão da Graph API |

## Custos e regras da Meta

Leia as páginas da Meta antes de colocar no ar, porque os dois mudam com frequência:

- **Preço:** receber é grátis. Desde 1º de outubro de 2026, a Meta cobra cada resposta dentro da janela de 24 horas, conforme o país: as 1.000 primeiras entregues no mês são grátis em cada número, e sem forma de pagamento a Meta para de entregar depois delas. Veja [preços](https://developers.facebook.com/documentation/business-messaging/whatsapp/pricing) e [mensagens sem template](https://developers.facebook.com/documentation/business-messaging/whatsapp/pricing/non-template-messages). Uma resposta longa é mais de uma mensagem. O modelo é cobrado à parte.
- **Assistentes de IA:** a Meta restringe assistentes de uso geral no WhatsApp Business e cobra por eles onde é obrigada a permiti-los, como no Brasil: veja [AI providers](https://developers.facebook.com/documentation/business-messaging/whatsapp/pricing/ai-providers). Um assistant do seu próprio negócio (pedidos, suporte, agendamentos) é outro caso. Escreva instruções que o mantenham nesse assunto.

## Roteiro de teste com o número de teste da Meta

- [ ] O canal é criado e mostra o número e o nome verificado.
- [ ] A Meta aceita a callback URL e o verify token, e o canal mostra "verified".
- [ ] Um texto é respondido uma vez, como réplica, com negrito onde o assistant usou negrito; a mensagem aparece como lida e o "digitando…" aparece.
- [ ] Uma nota de voz é transcrita e respondida em áudio, com a opção ligada.
- [ ] Uma imagem e um PDF são lidos.
- [ ] Um número fora da lista de permitidos recebe o texto de recusa.
- [ ] Com o app secret errado no canal, nada chega, e a Meta mostra um erro de entrega.
- [ ] **Retry** em uma mensagem de mais de 24 horas diz que só o contato pode retomar a conversa.
- [ ] Se você conhece alguém que esconde o número: a pessoa é respondida.
