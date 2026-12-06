# Spec Delta

## ADDED Requirements

### Requirement: Eventos de mídia dos canais
Cada transcrição, leitura de imagem e geração de voz feita por um canal SHALL gerar um evento `media_call` com a operação, o modelo, a duração da chamada, o resultado e, se já existir, a thread. Quando o provedor informa o uso de tokens, o evento o traz. O evento não guarda a transcrição, o texto lido, a resposta nem o arquivo.

#### Scenario: Transcrição concluída
- **WHEN** um canal transcreve um áudio
- **THEN** a auditoria tem um evento `media_call` com a operação `transcription`, o modelo e a duração da chamada, sem o texto

#### Scenario: Geração de voz com erro
- **WHEN** o provedor recusa a geração de voz
- **THEN** a auditoria tem um evento `media_call` com a operação `speech` e o código do erro
