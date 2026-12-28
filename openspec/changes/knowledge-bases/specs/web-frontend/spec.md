# Spec Delta

## ADDED Requirements

### Requirement: Tela Knowledge
O painel SHALL ter a tela Knowledge, com a lista das bases (nome, documentos, assistants que usam) e as ações de criar, editar e apagar. A confirmação de apagar SHALL citar os assistants que perdem a base.

#### Scenario: Apagar base em uso
- **WHEN** o usuário apaga "Catálogo", usada por "Loja"
- **THEN** a confirmação cita "Loja" antes de apagar

### Requirement: Bases indisponíveis no painel
Sem disponibilidade, a tela Knowledge SHALL mostrar o motivo e o que fazer, sem ações de criar ou enviar.

#### Scenario: Armazenamento em memória
- **WHEN** o servidor usa `AGENT_STORE=memory` e o usuário abre Knowledge
- **THEN** a tela explica que documentos precisam de PostgreSQL e como ligá-lo

### Requirement: Criação de base no painel
O formulário de base SHALL oferecer os modelos de embedding sugeridos dos provedores ativos e aceitar outro digitado, com o aviso de que o modelo não muda depois.

#### Scenario: Modelo recusado
- **WHEN** o usuário digita um modelo que o provedor não tem
- **THEN** o erro aparece no campo do modelo e o formulário continua preenchido

### Requirement: Documentos no painel
Dentro de uma base, o usuário SHALL poder enviar vários arquivos (escolhendo ou arrastando), colar um texto, remover um documento e repetir um que falhou. O estado de cada documento SHALL se atualizar sozinho enquanto há indexação e a aba está visível, com o motivo da falha e as páginas escaneadas puladas.

#### Scenario: Vários arquivos
- **WHEN** o usuário arrasta três arquivos e um deles é DOCX
- **THEN** dois são enviados e o terceiro aparece recusado, com os tipos aceitos

#### Scenario: Documento com falha
- **WHEN** a indexação de um documento falha
- **THEN** a linha mostra o motivo e a ação Retry

### Requirement: Busca de teste
Dentro de uma base, o usuário SHALL poder buscar uma pergunta e ver os trechos encontrados com documento, página e nota, sem conversar com um assistant.

#### Scenario: Conferir a base
- **WHEN** o usuário busca "prazo de troca"
- **THEN** a tela lista os trechos do mais ao menos relevante

### Requirement: Bases no editor de assistant
O editor de assistant SHALL ter a seção Knowledge para ligar e desligar bases. Bases de um modelo de embedding diferente das já escolhidas SHALL ficar desabilitadas, com o motivo. Salvar outros campos, ou mudar tools em qualquer tela, SHALL manter as bases ligadas.

#### Scenario: Ligar uma base
- **WHEN** o usuário marca "Catálogo" no assistant "Loja" e salva
- **THEN** a próxima mensagem para "Loja" já pode buscar em "Catálogo"

#### Scenario: Remover uma tool
- **WHEN** o usuário tira uma tool de "Loja" pela sidebar
- **THEN** "Catálogo" continua ligada

### Requirement: Busca no log da run
O log da run SHALL mostrar `search_knowledge` como as outras tools, com a pergunta, os trechos devolvidos e a duração.

#### Scenario: Ver o que foi encontrado
- **WHEN** o usuário abre no log a chamada de `search_knowledge` de uma mensagem do WhatsApp
- **THEN** a pergunta feita pelo modelo e os trechos com documento e página aparecem
