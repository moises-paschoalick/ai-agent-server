# Spec Delta

## ADDED Requirements

### Requirement: PDF no canal
O canal SHALL ter uma opção para ler PDF, desligada por padrão. Com ela, o assistant recebe o texto do PDF, identificado pelo nome do arquivo, depois da legenda, se houver. As páginas escaneadas usam o modelo de leitura de imagem do canal. O PDF tem até 10 MB. Estados, repetição e cancelamento seguem as regras de áudio e imagem.

#### Scenario: PDF com legenda
- **WHEN** um contato envia um PDF com a legenda "qual é o vencimento?" a um canal que lê PDF
- **THEN** o assistant recebe a legenda e o texto do PDF em uma única mensagem

#### Scenario: Opção desligada
- **WHEN** um contato envia um PDF a um canal que não lê PDF
- **THEN** nada é registrado nem respondido

#### Scenario: PDF protegido
- **WHEN** um contato envia um PDF protegido por senha
- **THEN** a etapa 1 fica `failed` com o motivo, e o contato recebe o texto de falha

### Requirement: Acesso aos arquivos guardados do canal
Com a opção de guardar ligada, cada item de `GET /channels/{id}/messages` SHALL trazer o endereço do arquivo original, se ele existir. Quando a mensagem do canal é apagada, pela retenção ou junto com o canal ou a thread, o arquivo também é apagado.

#### Scenario: Ouvir o áudio
- **WHEN** um canal que guarda os arquivos recebeu uma mensagem de voz
- **THEN** o item traz um endereço que devolve o áudio original

#### Scenario: Retenção
- **WHEN** uma mensagem com foto guardada passa do prazo de retenção
- **THEN** a mensagem e a foto são apagadas, e a thread continua com o texto

#### Scenario: Canal apagado
- **WHEN** o cliente apaga um canal que guardou arquivos
- **THEN** os arquivos recebidos por ele são apagados, e as threads continuam

#### Scenario: Opção desligada depois
- **WHEN** a opção é desligada
- **THEN** os próximos arquivos não são guardados, e os já guardados seguem a retenção

## MODIFIED Requirements

### Requirement: Arquivos não são guardados
Por padrão, o sistema SHALL guardar só o texto extraído da mídia recebida e o texto da resposta. Os arquivos recebidos só são gravados quando a opção de guardar do canal está ligada e a leitura deu certo. Os áudios gerados não são gravados, e o conteúdo dos arquivos não aparece nos logs.

#### Scenario: Depois da resposta
- **WHEN** um áudio foi transcrito e respondido em um canal com a opção desligada
- **THEN** a thread e o acompanhamento têm a transcrição, e o servidor não tem o arquivo de áudio

#### Scenario: Opção ligada
- **WHEN** um áudio foi transcrito em um canal com a opção ligada
- **THEN** o servidor tem a transcrição e o arquivo original

#### Scenario: Leitura que falhou
- **WHEN** a opção está ligada e a leitura do arquivo falha
- **THEN** o arquivo não é guardado
