<p align="right"><a href="whatsapp.md">ENG</a> | <strong>PT</strong></p>

# Canais do WhatsApp

[← Voltar ao README](../../README.pt-BR.md)

Um canal do WhatsApp liga um número do WhatsApp Business a um assistant, pela Cloud API, a API oficial da Meta, sem integrador no meio. As etapas, as mensagens, os fluxos e as threads são os dos [canais do Telegram](telegram.pt-BR.md); aqui está só o que é diferente.

- [Testar sem conta na Meta](#testar-sem-conta-na-meta)
- [Conectar um número real](#conectar-um-número-real)
- [Como funciona](#como-funciona)
- [Custos e regras da Meta](#custos-e-regras-da-meta)
- [Roteiro de teste com o número de teste da Meta](#roteiro-de-teste-com-o-número-de-teste-da-meta)

> **Ainda não foi testado com um número real.** O canal foi feito a partir da documentação da Meta e testado com uma API falsa e com o simulador abaixo. Siga o [roteiro de teste](#roteiro-de-teste-com-o-número-de-teste-da-meta) antes de usá-lo com clientes.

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

1. Em [developers.facebook.com](https://developers.facebook.com/apps), crie um app do tipo **Empresa** (Business) e adicione o produto **WhatsApp**. A Meta dá um número de teste, que responde a até cinco números cadastrados por você.
2. Copie o **Phone number ID** em **WhatsApp → API Setup** (não é o número de telefone) e o **App secret** em **App settings → Basic**.
3. Crie o access token: em **Business settings → System users**, crie um usuário de sistema, dê a ele o app e a conta do WhatsApp e gere um token com `whatsapp_business_messaging` e `whatsapp_business_management`. O token que aparece em API Setup também funciona, mas vence em um dia.
4. Em **Channels**, crie um canal do WhatsApp com os três valores e clique em **Activate**. O servidor confere o token e o número com a Meta.
5. Em **WhatsApp → Configuration**, cole a **Callback URL** e o **Verify token** que o canal mostra e assine o campo **messages**. O canal mostra quando a Meta o verificou.

### O endereço público

A Meta só chama um endereço `https`. Em um servidor com domínio (na Railway, por exemplo), o do playground serve: só `/public/whatsapp/` fica aberto sem login.

Na sua máquina, use um túnel **só para esse caminho**. Com um [Cloudflare Tunnel com nome](https://developers.cloudflare.com/tunnel/advanced/local-management/configuration-file/), no `config.yml`:

```yaml
tunnel: <id do túnel>
credentials-file: /home/voce/.cloudflared/<id do túnel>.json
ingress:
  - hostname: whatsapp.exemplo.com
    path: ^/public/whatsapp/
    service: http://localhost:3947
  - service: http_status:404
```

`cloudflared tunnel --url http://localhost:3947`, sem domínio, abre o **playground inteiro** para a internet: não use com o admin / admin padrão.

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

- **Preço:** receber é grátis. Desde 1º de outubro de 2026, a Meta cobra cada resposta dentro da janela de 24 horas, conforme o país: veja [preços](https://developers.facebook.com/documentation/business-messaging/whatsapp/pricing) e [mensagens sem template](https://developers.facebook.com/documentation/business-messaging/whatsapp/pricing/non-template-messages). Uma resposta longa é mais de uma mensagem. O modelo é cobrado à parte.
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

Com um número do Brasil e o número de teste, a Meta pode recusar a resposta com o erro 131030 (destinatário fora da lista): cadastre o número com e sem o 9.
