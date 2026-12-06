# Spec Delta

## MODIFIED Requirements

### Requirement: Mídia gravada por id
O sistema SHALL gravar cada arquivo de mídia com um id `med_...` gerado pelo servidor, o tipo (`image`, `audio` ou `document`), o tipo MIME, o tamanho em bytes, a data de criação e a thread a que pertence. O conteúdo de um id nunca muda depois de gravado.

#### Scenario: Imagem de uma mensagem
- **WHEN** o usuário envia pelo `POST /chat` uma mensagem com uma imagem PNG válida
- **THEN** a imagem fica gravada com um id `med_...`, tipo `image`, MIME `image/png` e a thread da conversa

#### Scenario: PDF de uma mensagem
- **WHEN** o usuário envia pelo `POST /chat` uma mensagem com um PDF válido
- **THEN** o PDF fica gravado com um id `med_...`, tipo `document`, MIME `application/pdf` e a thread da conversa

#### Scenario: Duas imagens iguais
- **WHEN** o usuário envia a mesma imagem em duas mensagens
- **THEN** cada mensagem aponta para um id diferente
