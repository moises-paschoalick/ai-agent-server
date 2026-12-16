# Spec Delta

## ADDED Requirements

### Requirement: Armazenamento dos fluxos
O sistema SHALL guardar fluxos (rascunho e versões publicadas), conexões e execuções conforme `AGENT_STORE`. Com `postgres`, tudo fica no banco. Com `memory`, fluxos e conexões ficam em arquivos de `data/`, com os segredos das conexões cifrados, e as execuções ficam em memória, limitadas às mais recentes.

#### Scenario: Restart com postgres
- **WHEN** o backend reinicia com `postgres` e um fluxo publicado
- **THEN** o fluxo continua publicado na mesma versão, com o mesmo rascunho, e suas execuções continuam listadas

#### Scenario: Restart com memory
- **WHEN** o backend reinicia com `memory` e um fluxo publicado
- **THEN** o fluxo e suas conexões continuam iguais, e a lista de execuções começa vazia

#### Scenario: Arquivo sem segredo aberto
- **WHEN** uma conexão com token Bearer é salva com `memory`
- **THEN** o arquivo de conexões em `data/` não contém o token em texto aberto

### Requirement: Importação dos fluxos
Na subida com `postgres`, o sistema SHALL importar os arquivos de fluxos e de conexões de `data/` quando as tabelas correspondentes estiverem vazias, mantendo ids, versões e segredos cifrados.

#### Scenario: Troca de memory para postgres
- **WHEN** o backend sobe com `postgres` pela primeira vez, havendo fluxos e conexões em `data/`
- **THEN** os mesmos fluxos e conexões aparecem nas rotas, e as conexões continuam funcionando com a mesma `AGENT_SECRETS_KEY`
