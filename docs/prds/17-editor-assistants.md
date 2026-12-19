# 17. Assistant de IA nos editores de SQL e de tools

- **Mudança:** a definir (sugestão: `editor-assistants`)
- **Origem:** teste da `main` no navegador em 18/12/2026; itens 5 e 6, de uma tool com Supabase em 19/12/2026
- **Depende de:** [`table-viewer`](12-table-viewer.md), [`flow-tool-sync`](14-flow-tool-sync.md) e o [gerador de tools](../features/016-gerador-de-tools.md)

## História

Como quem monta um assistant sem dominar SQL nem JSON Schema, quero ajuda da IA dentro de cada editor, para escrever a consulta, criar a tool e melhorá-la depois sem sair da tela.

O botão é sempre o mesmo: o ícone colorido de IA (`Sparkles`), já usado na criação de assistants e no gerador de tools.

## Andamento

- [x] Ideia registrada
- [ ] Proposta, specs, design e tasks (`/opsx:propose editor-assistants`)
- [ ] Implementação
- [ ] Conferência dos itens abaixo
- [ ] Arquivamento

## Itens do PRD

### 1. Databases: assistant no editor de SQL

- [ ] O assistant lê a estrutura das tabelas (colunas, tipos, chaves e índices) e sugere consultas
- [ ] A pessoa descreve o que quer e recebe o SQL pronto para revisar e executar
- [ ] Sugestões para melhorar a consulta que já está no editor, como busca parcial e sem diferenciar maiúsculas:

  ```sql
  SELECT b.title, b.author, b.price
  FROM books b
  WHERE UPPER(b.title) LIKE '%' || UPPER(:name) || '%';
  ```

### 2. Nó Postgres do fluxo

- [ ] O mesmo assistant de consultas, ligado à conexão do nó
- [ ] Cards prontos, montados com as tabelas da conexão: **Buscar X**, **Listar Y** e **Todos os registros**
- [ ] O assistant cria os **parameters** do nó a partir dos `:parametros` da consulta, ligados aos argumentos da tool

### 3. Nó da tool: criar com IA

- [ ] Gerar o **tool name**, a **description** e os **arguments**, com o tipo e se cada um é **required**
- [ ] Ao criar a tool, verificar se o system prompt do assistant precisa mudar para que o modelo a use, e propor a alteração

### 4. Editar a tool com IA

- [ ] Numa tool que já existe, pedir uma melhoria em texto livre e ver a versão nova antes de aceitar
- [ ] Vale para as tools do assistant e para as dos fluxos

### 5. Escolher as propriedades em vez de digitar

Origem: um parâmetro com `{{msg.playload.name}}` no lugar de `{{msg.payload.name}}` fez a busca voltar `[]`, sem erro.

- [ ] Nos **Parameters** do nó Postgres, um seletor com as propriedades que existem naquele ponto do fluxo
- [ ] O seletor mostra os argumentos da tool, com nome e tipo, e o que os nós anteriores gravam em `msg`: `rowCount`, `statusCode`, `headers` e os campos de um **Set**
- [ ] Depois de um nó Postgres ou HTTP, `msg.payload` é o resultado dele, e não mais os argumentos: o seletor mostra os campos vistos no último **Test**
- [ ] O mesmo seletor nos outros campos com expressão: HTTP request, Switch, Set e Tool (output)
- [ ] Digitar um valor fixo ou uma expressão continua possível
- [ ] Renomear um argumento da tool mostra os nós que ainda usam o nome antigo

### 6. Verificar o fluxo com IA

- [ ] Um botão de IA revisa o fluxo e aponta cada problema no nó, com a correção proposta para aceitar
- [ ] O que procura: expressão sem origem, parâmetro que falta ou sobra, argumento que ninguém usa e SQL que não combina com a descrição da tool
- [ ] Quando um **Test** volta vazio, oferecer a verificação ao lado do resultado

## Já existe

- O editor avisa quando uma expressão usa um campo que nada no fluxo preenche, e o botão **Add :name** cria o parâmetro que falta no SQL (feito em 19/12/2026). O aviso só confere o primeiro campo: `msg.playload` é apontado, `msg.payload.nme` não.

- `POST /tools/generate` gera nome, descrição e parâmetros a partir de um texto. Falta levá-lo ao nó da tool e aceitar uma tool existente para editar.
- O visualizador de tabelas já lê a estrutura e só executa leitura.

## Cuidados

- Nada é aplicado sozinho: SQL, tool e system prompt aparecem como proposta, e a pessoa aceita.
- O SQL é escrito na edição e revisado. Na conversa, o modelo continua enviando só os argumentos.
- Valores entram como `:parametros`, nunca colados no SQL.
- Vai para o provedor do modelo só a estrutura das tabelas, não os dados das linhas. A verificação do fluxo segue a mesma regra, mesmo depois de um **Test**.
- O seletor e os avisos funcionam sem IA e sem chave de provedor.
- O nome, a descrição e os argumentos da tool são gerados em inglês; o system prompt segue o idioma que já tem.

## Decisões em aberto

- [ ] Avisar ou pedir confirmação antes de enviar a estrutura do banco ao provedor?
- [ ] No nó com escrita ligada, o assistant pode sugerir `INSERT` e `UPDATE`, ou só consultas?
- [ ] Numa tool usada por vários assistants, propor a mudança do system prompt em todos ou só no atual?
- [ ] "Todos os registros" precisa de um `LIMIT` padrão?

## Ordem sugerida

1. Seletor de propriedades (item 5), que não depende de IA e evita o erro na origem.
2. Nó da tool: criar e editar (itens 3 e 4), que aproveita o gerador atual.
3. Assistant de SQL em Databases (item 1).
4. Nó Postgres, com cards e parameters (item 2), sobre o assistant de SQL.
5. Verificar o fluxo com IA (item 6).

## Como conferir

- [ ] "Buscar livro por parte do título" gera um SQL com parâmetro, que roda em Databases
- [ ] No nó Postgres, um card preenche o SQL e os parameters, e o **Run** pede o valor
- [ ] Descrever a tool no nó preenche nome, descrição e argumentos; nada é salvo antes do **Save**
- [ ] Criar uma tool que o system prompt não menciona mostra a sugestão de alteração
- [ ] Editar uma tool com IA mostra o antes e o depois, e cancelar não muda nada
- [ ] Criar a tool de busca por nome inteira, com o parâmetro `name` escolhido no seletor, sem digitar `{{ }}`
- [ ] Num fluxo com `{{msg.payload.nme}}`, a verificação aponta o nó e propõe `{{msg.payload.name}}`
