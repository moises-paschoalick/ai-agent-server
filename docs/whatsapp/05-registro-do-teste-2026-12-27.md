# 5. Registro do teste de 27/12/2026

[← Número próprio](04-numero-proprio-e-producao.md) · [Índice](README.md)

Primeiro teste do canal com a Meta real: branch `feat/whatsapp-mvp`, containers locais com PostgreSQL, túnel rápido da Cloudflare e o número de teste da Meta. IDs, números e tokens ficaram de fora de propósito.

## Resultado

**Recebimento e resposta do assistente funcionam. A entrega no celular foi bloqueada pela Meta (130497).**

## O que foi feito

| Hora | Passo | Resultado |
| --- | --- | --- |
| 21:00 | senha do painel trocada e containers atualizados | migração V8 aplicada no PostgreSQL |
| 21:02 | túnel rápido aberto | por fora, o painel pede login e o webhook responde sem login |
| 21:10 | Callback URL e Verify token colados na Meta | verificação aceita, canal "verified" |
| 21:24 | mensagem de exemplo enviada pela tela da Meta | eventos na tela da Meta, nenhum no servidor |
| 21:33 | campo `messages` conferido | já estava assinado |
| 21:35 | "oi" enviado do celular | não chegou; o túnel estava funcionando |
| 21:44 | conta do WhatsApp ligada ao app (`subscribed_apps`) | notificações passaram a chegar |
| 21:44 | segundo "oi" | resposta gerada em 1,7 s; envio recusado: **131030** |
| até 21:48 | número cadastrado também sem o 9 | a recusa não se repetiu |
| 21:48 | terceiro "oi" | resposta gerada em 1,1 s e **aceita** pela Meta |
| 21:48 | aviso de status da Meta | entrega bloqueada: **130497** |

## Problemas encontrados

1. **Conta do WhatsApp não ligada ao app.** Só um app interno da Meta estava ligado. O guia não citava esse passo; agora cita. [Solução](01-configurar-na-meta.md#6-ligue-a-conta-do-whatsapp-ao-app).
2. **Nono dígito.** O número foi cadastrado com o 9, e o WhatsApp o identifica sem. [Solução](03-problemas-e-solucoes.md#131030-destinatário-fora-da-lista).
3. **Restrição de país.** Em aberto. [O que tentar](03-problemas-e-solucoes.md#130497-conta-restrita-para-o-país).
4. **"sent" para uma mensagem não entregue.** O servidor ignorava os avisos de status. Corrigido em 28/12/2026: [como aparece agora](03-problemas-e-solucoes.md#aceita-pela-meta-e-não-entregue).

## Conferido no roteiro do guia

- [x] O canal é criado e mostra o número e o nome verificado.
- [x] A Meta aceita a Callback URL e o Verify token, e o canal mostra "verified".
- [ ] Um texto é respondido uma vez, como réplica, com formatação, lido e "digitando…": recebido e respondido, mas **não entregue**.
- [ ] Nota de voz, imagem e PDF.
- [ ] Número fora da lista de permitidos.
- [ ] App secret errado, com a Meta real.
- [ ] **Retry** depois de 24 horas.
- [ ] Contato que esconde o número.

Boa parte do que falta passou no simulador; imagem e PDF, só nos testes automáticos.

## O que falta

**Na Meta**
- [ ] Conferir o país do portfólio empresarial e testar de novo.
- [ ] Se continuar bloqueado, usar um número brasileiro próprio ou falar com o suporte.
- [ ] Trocar o token temporário por um de usuário de sistema.

**No servidor**
- [x] Ler os avisos de status e mostrar a entrega que falhou, com o motivo (28/12/2026).
- [x] Conferir essa falha no painel com um aviso da Meta real: o 130497 apareceu na mensagem (28/12/2026).
- [ ] Avaliar mostrar no painel que a conta não está ligada ao app, ou ligá-la ao ativar o canal.

**No [guia](../guide/whatsapp.pt-BR.md) (português e inglês)**
- [x] Trocar os nomes das telas antigas e incluir a ligação da conta ao app.
- [x] Corrigir o token: opção de 60 dias e permissão `business_management`. A dica do painel também dizia que ele não vencia.
- [x] Citar as 1.000 mensagens grátis por mês e o erro 130497.
- [x] Atualizar o aviso "Ainda não foi testado com um número real".
