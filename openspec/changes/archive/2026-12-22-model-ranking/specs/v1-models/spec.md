## ADDED Requirements

### Requirement: Notas do modelo
Cada item de `GET /v1/models` SHALL ter `scores`, com `intelligence` (0 a 100) e `popularity` (posição no top semanal, começando em 1), cada um `null` quando não se sabe; `scores` é `null` quando o modelo não tem nenhum dos dois. Um alias SHALL ter as notas do modelo para o qual aponta.

#### Scenario: Modelo com notas
- **WHEN** a descoberta traz inteligência 65 e popularidade 3 para `openrouter:google/gemini-4-neon`
- **THEN** o item tem `scores` `{"intelligence":65,"popularity":3}`

#### Scenario: Modelo sem notas
- **WHEN** o modelo é só declarado, ou nenhuma fonte tem notas para ele
- **THEN** o item tem `scores` `null`

### Requirement: Informação das fontes na listagem
A resposta de `GET /v1/models` SHALL ter `scores_info` com as fontes das notas (nome e link), para o cliente dar o crédito; `null` quando nenhum item tem notas.

#### Scenario: Crédito
- **WHEN** algum modelo tem notas
- **THEN** a resposta tem `scores_info` com Artificial Analysis e OpenRouter, com os links

### Requirement: Modelos de áudio curados
`GET /models/audio` SHALL devolver os modelos de transcrição e de voz da lista curada, cada um com `id`, `recommended` e `note`, os recomendados primeiro.

#### Scenario: Lista de áudio
- **WHEN** o cliente pede os modelos de áudio
- **THEN** recebe `transcription` e `speech`, cada lista com os recomendados primeiro
