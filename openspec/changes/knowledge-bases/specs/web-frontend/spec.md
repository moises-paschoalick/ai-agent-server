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

### Requirement: Aviso de limite de trechos
A base e o editor de assistant SHALL avisar quando um assistant passa do limite de trechos, com a soma, o limite e o aviso de que a busca pode ficar lenta. O editor SHALL mostrar a soma das bases marcadas e, quando ligar mais uma passa do limite, o motivo da recusa na seção Knowledge.

#### Scenario: Base que cresceu
- **WHEN** um documento novo em "Políticas" leva "Interno" a 40.300 trechos
- **THEN** a tela de "Políticas" e o editor de "Interno" mostram 40.300 de 40.000 e o aviso de lentidão

#### Scenario: Base grande demais
- **WHEN** o usuário marca no editor uma base que leva a soma a 43.000 trechos e salva
- **THEN** a seção Knowledge mostra a soma e o limite, e o formulário continua preenchido

### Requirement: Busca no log da run
O log da run SHALL mostrar `search_knowledge` como as outras tools, com a pergunta, os trechos devolvidos e a duração.

#### Scenario: Ver o que foi encontrado
- **WHEN** o usuário abre no log a chamada de `search_knowledge` de uma mensagem do WhatsApp
- **THEN** a pergunta feita pelo modelo e os trechos com documento e página aparecem

### Requirement: Embeddings na página de custos
A página **Costs** SHALL ter a seção Embeddings, com o custo e os tokens das bases de conhecimento no período, separados em indexação, buscas e verificação do modelo, e dizer que já estão no total. Sem chamadas de embedding no período, a seção SHALL não aparecer.

#### Scenario: Livro indexado
- **WHEN** um documento foi indexado e um assistant fez buscas no período
- **THEN** a seção mostra uma linha para a indexação e outra para as buscas, cada uma com custo, tokens e chamadas
