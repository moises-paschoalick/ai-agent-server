# Proposal

## Why

Hoje a mesma tool tem duas definições: o gatilho do fluxo (nome, descrição, argumentos) e a `function` nas tools do assistant. O editor só acrescenta a function na primeira publicação; depois disso, mudar a descrição ou os argumentos no fluxo não muda o assistant, e editar a function no assistant não muda nada na run (o servidor já usa o schema do fluxo). Quem configura não sabe qual vale. Além disso, importar um fluxo que usa uma conexão que não existe no servidor é recusado: o usuário precisa criar a conexão à mão, com o mesmo nome, e importar de novo.

## What Changes

- **O fluxo manda na tool.** A function de um fluxo nas tools de um assistant passa a ser uma cópia mantida pelo servidor:
  - criar um fluxo pelo espaço de trabalho da run declara a tool no assistant do canal já no primeiro **Save**;
  - publicar atualiza a function em todo assistant que declara o fluxo (descrição, argumentos e, numa troca de nome, o nome);
  - criar ou editar um assistant com uma function de mesmo nome de um fluxo grava a definição do fluxo, não a enviada;
  - apagar um fluxo tira a function dos assistants que o declaram.
- **Declarado e não publicado fica de fora.** Uma function que nomeia um fluxo existente mas não publicado (rascunho novo ou despublicado) não vai para o modelo, em vez de virar tool do cliente e deixar a run esperando em `requires_action`. **BREAKING** (pequeno): hoje um fluxo despublicado volta a ser tool do cliente.
- **No assistant, tool de fluxo é só leitura.** A sidebar e o editor de assistant mostram as tools de fluxo com a etiqueta `flow` e o estado, sem editar, com a indicação de que se editam no editor de fluxo; tirar a tool do assistant continua possível.
- **Export leva a conexão sem segredo.** O arquivo `.flow.json` passa a levar, para cada conexão usada, o que é preciso para recriá-la: Postgres (host, porta, banco, usuário, SSL, provedor, pooler) e HTTP (URL base, tipo de auth, usuário ou nome do header, headers). Senha, token e valor de header de auth nunca vão. O formato continua JSON; YAML fica para outra change.
- **Import cria a conexão que falta.** Quando o arquivo usa uma conexão que não existe, o import abre um passo com cada conexão que falta: escolher uma conexão existente do mesmo tipo, ou criar uma com o formulário preenchido pelo arquivo, digitando só o segredo. Arquivos antigos, que só têm id, nome e tipo, abrem o formulário com o nome e o tipo.

## Capabilities

### New Capabilities

(nenhuma)

### Modified Capabilities

- `tool-flows`: publicação e remoção atualizam as declarações nos assistants; despublicar deixa a function fora da run em vez de virar tool do cliente.
- `v1-assistants`: uma function com nome de fluxo é declaração desse fluxo, e a definição do fluxo prevalece ao gravar.
- `web-frontend`: declaração no primeiro Save, tools de fluxo só leitura no assistant, export com os dados da conexão sem segredo e import que cria ou escolhe a conexão que falta.

## Impact

- Backend: `FlowService` (criar, publicar, apagar), um ouvinte no pacote de assistants que reescreve as tools (`AssistantService`/repositório), `AssistantToolPolicy` e `FlowTools` (saber se um nome é de fluxo não publicado), validação de tools do assistant.
- Frontend: `FlowEditor` (declarar no primeiro Save; Publish não precisa mais declarar), `services/flows.ts` (`exportFlow`, `importFlow`), `RunWorkspace` (passo de conexões do import), `ConnectionField` (formulário reaproveitado), sidebar de tools e editor de assistant.
- API: o corpo de `POST/POST {id} /v1/assistants` pode voltar com a definição do fluxo no lugar da enviada; documentar na coleção e no guia de fluxos.
- Docs: `docs/guide/tool-flows*.md`, `docs/security.md` (o que o export leva).
