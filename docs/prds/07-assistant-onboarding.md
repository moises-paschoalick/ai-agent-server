# 07. Onboarding de assistants

- **Mudança:** [`assistant-onboarding`](../../openspec/changes/assistant-onboarding/proposal.md)
- **Feature:** [029](../features/029-onboarding-de-assistants.md)
- **Origem:** [08-revision-adjusts-version-01.md](08-revision-adjusts-version-01.md)
- **Branch:** `feat/assistant-onboarding` (sobre `feat/parallel-tool-calls`)
- **Depende de:** [provider-keys-in-ui](05-provider-keys-in-ui.md) e [playground-polish](02-playground-polish.md); no código, de [`flow-tool-sync`](14-flow-tool-sync.md) (a proposta reaproveita fluxos publicados pela definição do fluxo)

## Andamento

- [x] Proposta
- [x] Specs, design e tasks (`/opsx:propose assistant-onboarding`)
- [x] Implementação (`/opsx:apply assistant-onboarding`)
- [ ] Conferência dos itens abaixo no navegador
- [ ] Arquivamento (`/opsx:archive assistant-onboarding`)

A proposta foi dividida: esta mudança entrega a geração com IA e as instructions num lugar só. O guia do primeiro uso, o assistant de exemplo e o fim do "No assistant" ficam para uma mudança seguinte.

## Itens do PRD

- [x] Onboarding com IA para gerar o assistant: nome, o que ele vai fazer e modelo → **Generate** → revisão → **Create**
- [x] **Start blank**, que cria só com o nome, sem chamar o modelo
- [x] `POST /assistants/generate`, que devolve instructions e tools sem gravar nada
- [x] Instructions e descrições das tools novas sempre em inglês, mesmo com a descrição, os fluxos e as tools em outro idioma
- [x] Instructions editadas só no System prompt; o editor do assistant leva até lá
- [x] Aviso de conversa nova ao salvar o System prompt com uma conversa aberta
- [ ] Trocar o "Sem assistant (global)", que confunde, por um assistant de exemplo no onboarding (próxima mudança)

## Decisões

- [x] A API `/v1/assistants` não muda: `instructions` continua aceito em criar e editar
- [x] A proposta pode reusar fluxos publicados e tools de sistema, e criar tools novas com as regras de `POST /tools/generate`
- [ ] As tools globais ainda precisam de um lugar na tela, ou ficam só na API?
- [ ] Criar o exemplo só quando a pessoa escolhe, ou já deixar criado? A proposta é só quando ela escolhe

## Como conferir

- [ ] Uma descrição em texto livre gera uma proposta, e nada é salvo antes de **Create**
- [ ] Tirar uma tool da proposta e criar: o assistant sai sem ela
- [ ] Descrição em inglês com fluxos em português: instructions em inglês
- [ ] **Start blank** cria só com o nome
- [ ] Editar um assistant: sem campo de instructions; **Edit instructions** abre o System prompt
- [ ] Salvar o System prompt com uma conversa aberta mostra o aviso de conversa nova
- [ ] `POST /chat` sem assistant continua funcionando
