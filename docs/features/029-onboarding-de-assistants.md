# 029 — Onboarding de assistants

**Depende de:** 016, 026 · **Change OpenSpec:** [`assistant-onboarding`](../../openspec/changes/assistant-onboarding/proposal.md) · **PRD:** [07](../prds/07-assistant-onboarding.md) · **Status:** implementada na branch `feat/assistant-onboarding`; falta conferir no navegador

## Objetivo

Criar um assistant começava por um formulário vazio, e as instructions apareciam em dois lugares (System prompt e editor). Agora a criação pede o nome, o que o assistant vai fazer e o modelo, e o modelo propõe as instructions e as tools; as instructions passam a ser editadas só no System prompt.

## Como fica

- **Create assistant:** nome, "What it will do" e modelo. **Generate** pede a proposta ao modelo; a pessoa revisa (instructions só leitura, tools podendo sair) e **Create** salva. **Start blank** cria só com o nome.
- **Backend:** `POST /assistants/generate` devolve instructions e tools sem gravar nada. A proposta pode reusar fluxos publicados e tools de sistema e criar tools novas, com as regras de `POST /tools/generate`.
- **Idioma:** as instructions saem no idioma da descrição, para quem cria poder revisar e editar, mesmo quando os fluxos estão em outro idioma. As tools novas (nome, descrição e parâmetros) saem em inglês.
- **Editor do assistant:** sem o campo de instructions; o atalho **Edit instructions** abre o System prompt.
- **Aviso:** salvar o System prompt de um assistant com uma conversa aberta sugere começar uma conversa nova.

## Fora desta feature

Guia do primeiro uso, assistant de exemplo e o fim da opção "No assistant" (ficam para uma mudança seguinte). A API `/v1/assistants` não muda.

## Requisitos

- [x] Rota de geração e validação das tools propostas
- [x] Onboarding em dois passos e **Start blank**
- [x] Instructions só no System prompt
- [x] Aviso de conversa nova
- [ ] Conferido no navegador (inclusive descrição em inglês com fluxos em português)
