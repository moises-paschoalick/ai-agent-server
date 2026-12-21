# Spec Delta

## MODIFIED Requirements

### Requirement: Aviso quando não há resposta
Quando a run termina em `failed`, `cancelled`, `expired` ou `incomplete`, não pode ser criada ou não produz texto, o canal SHALL enviar ao contato o texto de falha, quando a opção de enviá-lo está ligada. O aviso não traz detalhes técnicos. A exceção é a run `incomplete` pelo limite de tokens com texto: o contato recebe esse texto como resposta.

#### Scenario: Run falhou
- **WHEN** a run termina `failed`
- **THEN** o contato recebe o texto de falha, a etapa 3 fica `notice_sent` e o erro aparece só no acompanhamento

#### Scenario: Assistant apagado
- **WHEN** o assistant do canal foi apagado e chega uma mensagem
- **THEN** o contato recebe o texto de falha e o acompanhamento mostra que o assistant não existe

#### Scenario: Aviso desligado
- **WHEN** a opção de enviar o texto de falha está desligada e a run termina `failed` ou `cancelled`
- **THEN** o contato não recebe nada, a etapa 3 fica `notice_skipped`, o motivo aparece no acompanhamento e a mensagem pode ser tentada de novo

#### Scenario: Resposta cortada pelo limite
- **WHEN** a run termina `incomplete` pelo limite de tokens, com parte do texto gerada
- **THEN** o contato recebe esse texto e a etapa 3 fica `sent`

### Requirement: Cancelar mensagem
`POST /channels/{id}/messages/{messageId}/cancel` SHALL cancelar uma mensagem em fila ou com run ativa. A geração em andamento é interrompida, o texto já gerado não é enviado, o contato recebe o texto de falha quando a opção de enviá-lo está ligada, e a próxima mensagem dele segue normalmente.

#### Scenario: Run ativa
- **WHEN** o cliente cancela uma mensagem com run `in_progress`
- **THEN** a run termina `cancelled`, a resposta do modelo não é enviada e, com a opção ligada, o contato recebe o texto de falha

#### Scenario: Mensagem em fila
- **WHEN** o cliente cancela uma mensagem que ainda não tem run
- **THEN** nenhuma run é criada para ela

#### Scenario: Mensagem terminada
- **WHEN** o cliente cancela uma mensagem já respondida
- **THEN** a resposta é 409 e nada muda

## ADDED Requirements

### Requirement: Opção de enviar o texto de falha
Cada canal SHALL ter a opção `send_failure_text`, que define se o contato recebe o texto de falha quando não há resposta. O padrão é ligada, inclusive nos canais criados antes da opção. Ela não muda o texto de recusa.

#### Scenario: Canal existente
- **WHEN** o cliente lê um canal criado antes da opção
- **THEN** `send_failure_text` é `true` e o contato continua recebendo o texto de falha

#### Scenario: Desligar a opção
- **WHEN** o cliente edita o canal com `send_failure_text` `false`
- **THEN** a opção fica gravada e o texto de falha configurado não se perde

#### Scenario: Contato sem acesso
- **WHEN** a opção está desligada e um contato fora do grupo exigido escreve
- **THEN** ele recebe o texto de recusa, como antes
