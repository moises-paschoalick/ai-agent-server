## ADDED Requirements

### Requirement: Canais Web no armazenamento
O sistema SHALL guardar canais Web nos dois armazenamentos, com `bot_id` nulo no Postgres (migração `V7`), sem conflito entre vários canais Web. Canais gravados antes do campo `type` são lidos como `telegram`.

#### Scenario: Dois canais web
- **WHEN** o cliente cria dois canais Web com `AGENT_STORE=postgres`
- **THEN** os dois são gravados e lidos de volta com `type: "web"`

#### Scenario: Canal antigo
- **WHEN** o servidor lê um canal gravado antes da migração
- **THEN** o canal tem `type: "telegram"` e continua funcionando
