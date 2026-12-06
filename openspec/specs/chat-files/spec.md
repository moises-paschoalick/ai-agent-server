# chat-files Specification

## Purpose

Permite enviar áudio e PDF em uma mensagem do chat. O servidor transforma cada arquivo em texto para o assistant e guarda o original com a conversa.

## Requirements

### Requirement: Arquivos na mensagem do chat
`POST /chat` SHALL aceitar `files`, uma lista de arquivos de áudio e PDF com nome e data URL base64, com ou sem `prompt`, `images` e streaming. Cada arquivo é transformado em texto antes da chamada ao assistant, que recebe a mensagem e o texto de cada arquivo, identificado pelo nome.

#### Scenario: PDF com pergunta
- **WHEN** o cliente envia um PDF com o `prompt` "qual é o total?"
- **THEN** o assistant recebe a pergunta e o texto do PDF, e a resposta vem no formato de sempre

#### Scenario: Só áudio
- **WHEN** o cliente envia um áudio sem `prompt`
- **THEN** o assistant recebe a transcrição e responde

#### Scenario: Assistant sem visão
- **WHEN** o modelo do assistant só aceita texto e o cliente envia um PDF
- **THEN** a resposta é gerada normalmente

#### Scenario: Pergunta seguinte
- **WHEN** o cliente pergunta de novo na mesma thread, sem reenviar o arquivo
- **THEN** o assistant ainda tem o texto do arquivo, e ele não é lido outra vez

### Requirement: Modelos de leitura da mensagem
`POST /chat` SHALL aceitar `transcription_model` e `image_model`, como `provedor:modelo`, com as mesmas regras dos canais. Um áudio exige `transcription_model`. Um PDF só usa `image_model` nas páginas sem texto.

#### Scenario: Áudio sem modelo
- **WHEN** o cliente envia um áudio sem `transcription_model`
- **THEN** a resposta é 400, cita o campo, e nada é gravado

#### Scenario: PDF com texto e sem modelo
- **WHEN** o cliente envia um PDF com texto em todas as páginas, sem `image_model`
- **THEN** o PDF é lido sem nenhuma chamada extra a um modelo

### Requirement: Limites dos arquivos da mensagem
Uma mensagem SHALL ter no máximo 4 arquivos. Cada áudio tem até 20 MB, cada PDF até 10 MB, e arquivos e imagens somam até 20 MB. O formato é conferido pelo conteúdo. Fora disso, a resposta é 400 com o motivo, nenhum modelo é chamado e nada é gravado.

#### Scenario: PDF grande demais
- **WHEN** o cliente envia um PDF de 12 MB
- **THEN** a resposta é 400 e cita o limite de 10 MB

#### Scenario: Conteúdo diferente do declarado
- **WHEN** o cliente envia um arquivo ZIP declarado como `application/pdf`
- **THEN** a resposta é 400 e nada é gravado

### Requirement: Falha na leitura de um arquivo
Se um arquivo não puder ser lido, o sistema SHALL responder com erro que cita o nome do arquivo e o motivo, sem chamar o assistant e sem gravar a mensagem. Com streaming, a resposta é o mesmo erro JSON, porque nenhum texto foi enviado ainda.

#### Scenario: Provedor fora do ar
- **WHEN** a transcrição falha
- **THEN** o cliente recebe o erro com o nome do arquivo, e o histórico não muda

#### Scenario: Áudio sem fala
- **WHEN** a transcrição volta vazia
- **THEN** o cliente recebe um erro que diz que não há fala no áudio

### Requirement: Arquivos guardados com a conversa
O sistema SHALL guardar o arquivo original como mídia da thread, e o texto extraído com a mensagem, separado do que o usuário escreveu. Apagar a thread apaga os dois.

#### Scenario: Thread apagada
- **WHEN** o cliente apaga uma thread que tem um PDF
- **THEN** o endereço do PDF passa a responder 404
