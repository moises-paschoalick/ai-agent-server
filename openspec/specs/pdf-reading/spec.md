# pdf-reading Specification

## Purpose

Define como um PDF recebido pelo chat ou por um canal vira texto para o assistant, com limites de tamanho, custo e segurança.

## Requirements

### Requirement: Texto do PDF
O sistema SHALL extrair o texto de cada página do PDF, na ordem, com a indicação do número da página. Páginas que têm texto não usam nenhum modelo.

#### Scenario: Documento de duas páginas
- **WHEN** um PDF tem texto nas duas páginas
- **THEN** o resultado traz os dois textos, cada um com o número da sua página

### Requirement: Páginas escaneadas
Uma página sem texto SHALL ser lida como imagem pelo modelo de leitura de imagem. Sem esse modelo, a página é indicada como não lida no resultado. Se nenhuma página puder ser lida, a leitura falha com o motivo.

#### Scenario: Documento escaneado
- **WHEN** um PDF escaneado de 3 páginas é lido com um modelo de imagem
- **THEN** o resultado traz o texto das 3 páginas

#### Scenario: Escaneado sem modelo
- **WHEN** todas as páginas são escaneadas e não há modelo de imagem
- **THEN** a leitura falha e o motivo diz que falta o modelo de imagem

#### Scenario: Uma página escaneada sem modelo
- **WHEN** só a página 2 é escaneada e não há modelo de imagem
- **THEN** o resultado traz as outras páginas e diz que a página 2 não foi lida

### Requirement: Limites do PDF
O sistema SHALL recusar PDF com mais de 100 páginas ou com mais de 10 páginas escaneadas a ler, sem chamar nenhum modelo. O texto extraído tem no máximo 100 mil caracteres: o que passar é cortado, com a indicação do corte no próprio texto.

#### Scenario: Páginas demais
- **WHEN** o PDF tem 180 páginas
- **THEN** a leitura falha e o motivo cita o limite de 100

#### Scenario: Muitas páginas escaneadas
- **WHEN** o PDF tem 40 páginas escaneadas e há modelo de imagem
- **THEN** a leitura falha, o motivo cita o limite de 10, e nenhum modelo é chamado

#### Scenario: Texto longo
- **WHEN** o texto passa de 100 mil caracteres
- **THEN** o assistant recebe o começo e a indicação de que o documento foi cortado

### Requirement: PDF que não pode ser aberto
Um PDF protegido por senha, corrompido ou que leve mais de 30 segundos para ser processado, sem contar as chamadas a modelos, SHALL falhar com o motivo, sem afetar as outras conversas.

#### Scenario: Protegido por senha
- **WHEN** o PDF exige senha para abrir
- **THEN** a leitura falha e o motivo diz que o arquivo é protegido
