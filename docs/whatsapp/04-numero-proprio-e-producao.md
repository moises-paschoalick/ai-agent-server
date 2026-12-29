# 4. Número próprio, custos e Railway

[← Problemas](03-problemas-e-solucoes.md) · [Índice](README.md) · [Próximo: registro →](05-registro-do-teste-2026-12-27.md)

> Nada deste artigo foi testado por nós ainda. Ele vem da documentação da Meta e da do projeto, lidas em 27/12/2026.

## Qual número usar

Use um número **só para o assistente**. Ele precisa:

- ser seu, com código de país e DDD;
- receber SMS ou ligação, para o código;
- **não estar em uso no WhatsApp**: a Meta exige apagar a conta antes. Por isso, não use o seu número pessoal.

O mais simples é um chip pré-pago novo, sem criar WhatsApp nele. Telefone fixo serve, com o código por ligação. Em número virtual, confirme que ele recebe SMS ou chamadas internacionais.

Um portfólio novo pode ter até **dois** números. O limite sobe para 20 com a empresa verificada ou com limite de envio de 2.000.

**Antes de comprar o chip**, confira o país do portfólio: com o endereço em outro país, um número brasileiro também pode ser barrado ([130497](03-problemas-e-solucoes.md#130497-conta-restrita-para-o-país)).

## Cadastrar o número

1. Na Meta, abra a etapa **Configuração da produção**, em **Registre seu número de telefone do WhatsApp**.
2. Informe o nome de exibição e o número, e confirme o código.
3. **Registre o número pela API**, com um PIN de 6 dígitos criado por você. Segundo a Meta, isso não é feito pelas telas:

   ```bash
   read -rp "Phone number ID novo: " PHONE
   read -rsp "Access token: " TOKEN; echo
   read -rsp "PIN de 6 dígitos: " PIN; echo
   curl -X POST "https://graph.facebook.com/v27.0/$PHONE/register" \
     -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
     -d "{\"messaging_product\":\"whatsapp\",\"pin\":\"$PIN\"}"
   unset TOKEN PIN
   ```

   Guarde o PIN: ele é pedido para registrar o número de novo. São até 10 tentativas em 72 horas.
4. Se o número ficou em outra conta do WhatsApp, [ligue-a ao app](01-configurar-na-meta.md#6-ligue-a-conta-do-whatsapp-ao-app).
5. No Agent Server, crie um canal com o Phone number ID novo e atualize a Callback URL e o Verify token na Meta.

## Token que dura mais

Nas configurações do portfólio, crie um **usuário de sistema** e dê a ele o app (gerenciar app) e a conta do WhatsApp (gerenciar contas). Gere o token com:

- `business_management`
- `whatsapp_business_messaging`
- `whatsapp_business_management`

A tela oferece validade de **60 dias**. Se escolher essa opção, anote a data: com o token vencido, o canal recebe, mas não responde.

## Quanto custa

| Item | Custo |
| --- | --- |
| Receber mensagens | grátis |
| Responder na janela de 24 horas | 1.000 mensagens entregues grátis por mês, por número; depois, cobrança por mensagem |
| Preço no Brasil depois da cota | cerca de US$ 0,0068 por mensagem |
| Número na Meta | nenhuma taxa citada nas páginas lidas; o chip é pago à operadora |
| Modelo de IA | à parte, conforme o provedor |

- As respostas são cobradas desde 1º de outubro de 2026.
- Sem forma de pagamento, a Meta para de entregar quando a cota acaba, em vez de cobrar.
- Uma resposta longa vira mais de uma mensagem.
- A Meta tem preço e regras próprios para "AI providers". Pelo texto, um assistente do seu próprio negócio segue o preço normal, mas isso é a nossa leitura.

Os preços mudam: confira a página da Meta antes de pôr no ar.

## Na Railway

Com o endereço `https` da Railway, não precisa de túnel. Siga o [deploy](../deployment.pt-BR.md#railway) e confira:

- `FRONTEND_USER` e uma `FRONTEND_PASSWORD` forte **antes** de criar o domínio público;
- PostgreSQL, para as conversas sobreviverem aos deploys;
- um volume em `/data` ou uma `AGENT_SECRETS_KEY` fixa, ou o access token e o app secret precisarão ser digitados de novo a cada deploy;
- uma réplica só, sempre ligada;
- sem `AGENT_WHATSAPP_API_URL`.

Crie o canal no painel **da Railway**: a Callback URL já vem com o endereço certo. O webhook do app aponta para um endereço por vez. Ao mudar, desative o canal local. Para manter os dois ambientes, use um app e um número para cada um.

## Fontes

- [Números de telefone](https://developers.facebook.com/documentation/business-messaging/whatsapp/business-phone-numbers/phone-numbers) e [registro](https://developers.facebook.com/documentation/business-messaging/whatsapp/business-phone-numbers/registration)
- [Preços](https://developers.facebook.com/documentation/business-messaging/whatsapp/pricing), [mensagens sem template](https://developers.facebook.com/documentation/business-messaging/whatsapp/pricing/non-template-messages) e [AI providers](https://developers.facebook.com/documentation/business-messaging/whatsapp/pricing/ai-providers)
