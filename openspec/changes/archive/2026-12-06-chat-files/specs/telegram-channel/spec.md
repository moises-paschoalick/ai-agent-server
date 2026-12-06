# Spec Delta

## MODIFIED Requirements

### Requirement: Recebimento de mensagens
O canal ativo SHALL registrar cada mensagem de texto recebida em chat privado antes de confirmá-la ao Telegram, e processá-la uma única vez. Áudio e imagem são tratados da mesma forma quando o canal tem o modelo correspondente, e PDF, quando a opção está ligada. Mensagens de grupos, edições e os demais conteúdos são ignorados.

#### Scenario: Texto em chat privado
- **WHEN** uma pessoa envia um texto ao bot
- **THEN** a mensagem aparece no acompanhamento do canal e segue para a execução

#### Scenario: Áudio em chat privado
- **WHEN** uma pessoa envia uma mensagem de voz a um canal com modelo de transcrição
- **THEN** a mensagem aparece no acompanhamento do canal e é lida antes da execução

#### Scenario: PDF em chat privado
- **WHEN** uma pessoa envia um PDF a um canal que lê PDF
- **THEN** a mensagem aparece no acompanhamento do canal e é lida antes da execução

#### Scenario: Entrega repetida
- **WHEN** o Telegram entrega a mesma mensagem duas vezes
- **THEN** só um registro e uma resposta são criados

#### Scenario: Mensagem de grupo
- **WHEN** alguém escreve num grupo em que o bot está
- **THEN** nada é registrado nem respondido
