# Tasks

## 1. Backend: geração de assistant

- [x] 1.1 Extrair do `ToolGenerator` a checagem de uma tool nova (nome, nomes reservados, schema) para um método compartilhado, sem mudar `/tools/generate`.
- [x] 1.2 `AssistantGenerator` e `POST /assistants/generate`: validação de `name`, `description` e `model` (400 com `param`, sem chamar o modelo), prompt com fluxos publicados e tools de sistema, parse de `instructions` e `tools` (`use` e tools novas), nomes repetidos, segunda tentativa com o motivo e 502.
- [x] 1.3 Testes: proposta válida com tool nova, com fluxo publicado e com tool de sistema; `use` inexistente; nome reservado numa tool nova; duas respostas inválidas → 502; validações 400; nada gravado.

## 2. Front: editor de edição sem instructions

- [x] 2.1 `AssistantForm` sem `instructions`; `fromAssistantForm` não envia `instructions`; ajustar os testes dos mappers.
- [x] 2.2 Editor de edição sem o campo de instructions e com **Edit instructions**, que fecha o editor e abre o System prompt do assistant (`openInstructions` na `Sidebar`, abrindo a sidebar se estiver fechada).
- [x] 2.3 Aviso de conversa nova movido para o salvar do System prompt de um assistant; `onSaved` do editor volta a receber só o assistant.

## 3. Front: onboarding na criação

- [x] 3.1 `apiService.generateAssistant(name, description, model)` e os tipos da resposta.
- [x] 3.2 `AssistantOnboarding`: passo 1 (nome, o que vai fazer, modelo, **More settings** fechado), **Generate**, **Start blank**, erros sem perder o digitado.
- [x] 3.3 Passo 2 (revisão): instructions só leitura com a nota do System prompt, tools com origem e ação de tirar, **Back**, **Generate again**, **Create**; criar envia `POST /v1/assistants` e seleciona o assistant.
- [x] 3.4 Cancel, fechar e Esc conforme a spec (Esc não fecha com texto digitado ou com proposta na revisão).
- [x] 3.5 Testes das funções puras (corpo do create a partir da proposta, origem das tools, tirar tool).

## 4. Docs e verificação

- [x] 4.1 Guia de assistants (en/pt): instructions só no System prompt e o onboarding; `generate.py` com `POST /assistants/generate` e regenerar a coleção.
- [x] 4.2 Testes do backend da área, Vitest, typecheck, build e `openspec validate assistant-onboarding --strict`; reconstruir o compose (backend e frontend na 3001).
- [x] 4.3 Conferência no navegador (usuário): criar com **Generate**, tirar uma tool, criar; **Start blank**; editar sem instructions e **Edit instructions**; aviso ao salvar o System prompt com conversa aberta.
