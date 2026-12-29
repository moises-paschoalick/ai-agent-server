# Spec Delta

## ADDED Requirements

### Requirement: Vídeo do YouTube no painel
A tela Knowledge SHALL ter **Add YouTube video**, com o link e o idioma opcional, e avisar antes do envio que a transcrição é cobrada pelo Apify. O vídeo aparece na lista com o estado, o título e um link para ele, que abre em outra aba.

#### Scenario: Vídeo enviado
- **WHEN** a pessoa envia um link válido
- **THEN** o documento aparece na lista em andamento e muda para o título do vídeo quando a transcrição chega

#### Scenario: Servidor sem token
- **WHEN** `APIFY_TOKEN` não foi definida
- **THEN** o botão aparece desligado e explica qual variável falta

#### Scenario: Vídeo sem legenda
- **WHEN** o documento falha com `transcript_unavailable`
- **THEN** a lista mostra o motivo e oferece **Paste text**
