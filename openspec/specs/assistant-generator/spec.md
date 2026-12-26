# assistant-generator Specification

## Purpose

Propor as instructions e as tools de um assistant a partir do nome e de uma descrição do que ele vai fazer, sem salvar nada, para a pessoa revisar antes de criar.

## Requirements

### Requirement: Gerar proposta de assistant
O sistema SHALL responder a `POST /assistants/generate` com `name` e `description` (obrigatórios) e `model` opcional com 200 e `{instructions, tools}`: instructions em texto e tools no formato OpenAI (`{"type":"function","function":{name, description, parameters}}`). Nada é gravado nem cria conversa. `model` ausente usa o modelo de geração recomendado para o provedor padrão ou, sem recomendação, o modelo global do chat.

#### Scenario: Proposta gerada
- **WHEN** o cliente envia `{"name":"Atendente","description":"responde clientes sobre pedidos pelo código"}`
- **THEN** a resposta é 200 com instructions em texto e ao menos uma tool, e a lista de assistants não muda

### Requirement: Instructions da proposta
As instructions geradas SHALL estar no idioma da descrição, mesmo quando o nome ou as tools existentes estão em outro idioma. Nome, descrição e parâmetros das tools novas SHALL estar em inglês. As instructions SHALL dizer o que o assistant faz e o que não faz, quando chamar cada tool da proposta pelo nome e como responder quando uma tool falha.

#### Scenario: Descrição em inglês com fluxos em português
- **WHEN** a descrição está em inglês e os fluxos publicados têm descrições em português
- **THEN** as instructions estão em inglês

#### Scenario: Descrição em português
- **WHEN** a descrição está em português
- **THEN** as instructions estão em português e citam as tools da proposta pelo nome, e as tools novas estão em inglês

### Requirement: Tools da proposta
As tools SHALL seguir as regras de `POST /tools/generate` (nome válido e schema de parâmetros válido). A proposta MAY usar um fluxo publicado ou uma tool de sistema que existam, pelo nome e com a definição deles; uma tool nova não SHALL usar o nome de uma tool de sistema, interna ou de fluxo publicado. Uma proposta sem tools é válida.

#### Scenario: Fluxo publicado reaproveitado
- **WHEN** existe o fluxo publicado `consultar_pedido_loja` e a descrição fala em consultar pedidos
- **THEN** a proposta pode trazer `consultar_pedido_loja` com a definição do fluxo, sem criar outra tool para isso

#### Scenario: Nome reservado numa tool nova
- **WHEN** o modelo propõe uma tool nova chamada como uma tool de sistema, com parâmetros diferentes
- **THEN** o sistema pede ao modelo uma nova resposta com o motivo

### Requirement: Tools citadas nas instructions
Toda tool que as instructions mandam usar SHALL estar em `tools`. Quando faltar alguma, a resposta é inválida e o motivo diz quais. Nomes de parâmetros e valores fixos dos schemas não contam como tools.

#### Scenario: Instructions citam uma tool não declarada
- **WHEN** as instructions dizem quando chamar `find_patient` e `tools` não a inclui
- **THEN** o sistema pede ao modelo uma nova resposta citando `find_patient`

### Requirement: Resposta inválida do modelo
Quando a resposta do modelo não for um objeto com `instructions` não vazias e `tools` válidas, o sistema SHALL tentar mais uma vez enviando o motivo ao modelo. Se a segunda resposta também for inválida, responde 502 com a mensagem do motivo.

#### Scenario: Duas respostas inválidas
- **WHEN** o modelo responde texto sem JSON duas vezes
- **THEN** a resposta é 502 e nada é gravado

### Requirement: Validação do pedido de geração
O sistema SHALL responder 400 `invalid_request`, sem chamar o modelo, quando `name` estiver ausente, vazio ou com mais de 256 caracteres, quando `description` estiver ausente, vazia ou com mais de 2.000 caracteres, ou quando `model` não resolver para um provedor ativo. O erro indica o parâmetro.

#### Scenario: Sem descrição
- **WHEN** o cliente envia `{"name":"Atendente"}`
- **THEN** a resposta é 400 com `param` `description` e o modelo não é chamado
