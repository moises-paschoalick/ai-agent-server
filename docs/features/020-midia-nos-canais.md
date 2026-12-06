# 020 — Áudio e imagem nos canais

**Depende de:** 019 · **Change OpenSpec:** [`channel-media`](../../openspec/changes/archive/2026-12-06-channel-media/) · **Status:** arquivada em 2026-12-06; falta concluir o teste com bot real

## Objetivo

Atender no Telegram quem manda áudio ou foto, e poder responder também por voz. Os modelos que fazem cada conversão são escolhidos em cada canal.

## Como funciona

```
 voz    --> transcrição --+
 foto   --> leitura ------+--> texto --> [ 2. Run ] --> texto --> voz (opcional)
 texto  ------------------+
 [ 1. Message ]                                        [ 3. Output ]
```

| Etapa | O que se configura |
| --- | --- |
| **1. Message** | Modelo que transcreve o áudio; modelo que lê a imagem |
| **3. Output** | Quando responder em áudio (nunca, só a quem manda áudio, sempre), modelo e voz |

## Decisões

- O assistant recebe o texto lido da imagem, e não a imagem. Funciona com qualquer modelo de assistant.
- A resposta em texto é sempre enviada. O áudio vai junto.
- Os arquivos não são guardados, só o texto extraído.
- Transcrição e voz usam o provedor `openai`. A leitura de imagem aceita qualquer modelo configurado que tenha visão.

## Requisitos

| ID | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-M01 | Áudio na entrada | Uma mensagem de voz é transcrita e respondida |
| RF-M02 | Imagem na entrada | Uma foto com legenda chega ao assistant como um texto único |
| RF-M03 | Áudio na saída | Os três modos funcionam, e o texto sempre chega |
| RF-M04 | Configuração | Modelos e voz escolhidos na tela; sem eles, o canal não muda |
| RF-M05 | Limites e custo | Áudio longo demais é recusado sem chamar o modelo; cada chamada aparece na auditoria |
| RF-M06 | Falhas | Leitura que falhou pode ser repetida; falha da voz não vira falha da resposta |

Os detalhes técnicos estão em [`design.md`](../../openspec/changes/archive/2026-12-06-channel-media/design.md).
