# WhatsApp: do app na Meta à primeira mensagem

Artigos escritos a partir do primeiro teste com a Meta real, em 27/12/2026. Completam o [guia do canal](../guide/whatsapp.pt-BR.md), que explica as opções, o simulador e o funcionamento.

| Artigo | Para quê |
| --- | --- |
| [1. Configurar na Meta](01-configurar-na-meta.md) | criar o app, achar os valores, ligar o webhook e a conta |
| [2. Testar na sua máquina com um túnel](02-testar-com-tunel.md) | expor o servidor local por `https`, com ou sem domínio |
| [3. Problemas e soluções](03-problemas-e-solucoes.md) | a mensagem não chega, ou a resposta não sai |
| [4. Número próprio, custos e Railway](04-numero-proprio-e-producao.md) | sair do número de teste |
| [5. Registro do teste de 27/12/2026](05-registro-do-teste-2026-12-27.md) | o que foi feito, o que funcionou e o que falta |

## Situação

- **Funciona com a Meta real:** criar o canal, verificar o webhook, receber um texto e gerar a resposta.
- **Ainda não confirmado:** a entrega no celular. A Meta aceitou a resposta e depois a bloqueou por uma regra de país ([erro 130497](03-problemas-e-solucoes.md#130497-conta-restrita-para-o-país)).
- **Entrega recusada:** a partir de 28/12/2026, o painel mostra a falha e o motivo da Meta ([detalhes](03-problemas-e-solucoes.md#aceita-pela-meta-e-não-entregue)). Confirmado com a Meta real.

## O caminho de uma mensagem

```mermaid
sequenceDiagram
    participant C as Celular do contato
    participant M as Meta (Cloud API)
    participant S as Agent Server
    participant L as Modelo de IA
    C->>M: "oi" para o número da empresa
    M->>S: POST /public/whatsapp/{canal}/webhook, assinado
    S-->>M: 200
    S->>L: run na thread do contato
    L-->>S: resposta
    S->>M: envia a resposta (access token)
    M-->>S: aceita ou recusa na hora
    M->>C: entrega
    M->>S: aviso de status (entregue ou falhou)
```

No último passo, o servidor só usa a falha, para mostrá-la no canal. Entregue e lido são ignorados.
