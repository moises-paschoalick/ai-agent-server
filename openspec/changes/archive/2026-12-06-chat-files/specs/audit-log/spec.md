# Spec Delta

## ADDED Requirements

### Requirement: Eventos de leitura de arquivos no chat
Cada chamada a um modelo para ler um arquivo do chat SHALL gerar um evento `media_call` com a operação, o modelo, a duração, o resultado e a thread, como nos canais. Cada página escaneada é uma chamada. O evento não guarda o nome do arquivo, o texto nem o conteúdo.

#### Scenario: PDF com duas páginas escaneadas
- **WHEN** o chat lê um PDF com 2 páginas escaneadas
- **THEN** a auditoria tem dois eventos `media_call` com a operação `image_reading`

#### Scenario: PDF só com texto
- **WHEN** o chat lê um PDF com texto em todas as páginas
- **THEN** nenhum evento `media_call` é criado
