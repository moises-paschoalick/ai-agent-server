# Proposal

## Why

Quem abre o playground pela primeira vez encontra "Sem assistant (global)" selecionado, um conceito que confunde quem só quer criar um assistant. Também não há exemplo pronto nem ajuda para escrever as instruções.

## What Changes

- **Primeiro uso:** sem nenhum assistant, o playground abre um guia com duas opções: descrever o que se quer ou começar por um exemplo.
- **Criar com IA:** a partir de uma descrição em texto livre, o modelo propõe nome, descrição e instruções. A pessoa revisa e edita no editor atual, e nada é salvo antes de ela confirmar.
- **Assistant de exemplo:** um assistant pronto, que pode ser editado e apagado como qualquer outro. Depois de apagado, não volta sozinho.
- **BREAKING no playground: fim da opção sem assistant:** o seletor mostra só assistants. Threads antigas sem assistant continuam abrindo e, ao continuar uma delas, responde o assistant selecionado.
- **Depois do primeiro uso:** "criar com IA" continua disponível ao criar um assistant.

**Fora do escopo:** gerar tools junto com o assistant (o gerador de tools já existe no editor); galeria de modelos prontos; mudar a API `/chat`, que continua aceitando mensagens sem assistant.

## Capabilities

### New Capabilities
- `assistant-generator`: geração de uma proposta de assistant a partir de uma descrição, sem salvar.

### Modified Capabilities
- `web-frontend`: guia do primeiro uso, criação com IA, assistant de exemplo e seletor sem a opção "sem assistant".

## Impact

- **Depende de `provider-keys-in-ui`:** o guia começa pela chave do provedor quando ainda não há nenhuma. `playground-polish` vem antes e só troca o texto da opção que esta mudança remove.
- **Backend:** rota nova para gerar a proposta, no mesmo estilo de `POST /tools/generate`.
- **Front:** `AssistantPicker`, `AssistantEditor`, `Sidebar`, `App` e `ThreadMenu`.
- **Recursos globais:** prompt, modelo e tools globais só são editados com "Sem assistant" selecionado. Sem essa opção, continuam disponíveis apenas pela API.
- **Custo:** cada geração é uma chamada paga ao modelo.

## Open Questions

- As tools globais ainda precisam de um lugar na tela? A proposta as deixa só na API. Decidir antes das specs.
- O exemplo é criado quando a pessoa escolhe, ou já vem criado? A proposta é criar só quando ela escolhe, para não gravar nada sem pedido.
