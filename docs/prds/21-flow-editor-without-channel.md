# 21. Criar tools no editor sem precisar de um canal

- **Mudança:** a definir (sugestão: `flow-editor-without-channel`)
- **Origem:** teste no navegador em 19/12/2026
- **Depende de:** [`flow-tool-sync`](14-flow-tool-sync.md), [`playground-runs`](15-playground-runs.md) e [`table-viewer`](12-table-viewer.md)

## Problema

O editor de fluxos e a tela de Databases só abrem por dentro de um canal (**Channels → 2. Run**). Quem usa só o playground precisa criar um bot do Telegram para criar uma tool que o servidor executa, mesmo sem querer o Telegram.

Os fluxos não dependem do canal: funcionam com qualquer assistant que os declare, inclusive no playground. A limitação é só da tela.

## História

Como quem usa o playground, quero criar, testar e publicar uma tool no editor a partir do assistant escolhido, sem criar um canal.

## Andamento

- [x] Ideia registrada
- [ ] Proposta, specs, design e tasks (`/opsx:propose flow-editor-without-channel`)
- [ ] Implementação
- [ ] Conferência dos itens abaixo
- [ ] Arquivamento

## Itens do PRD

- [ ] Abrir o editor de fluxos pelo playground, para o assistant escolhido, sem nenhum canal criado
- [ ] Na lista de tools da sidebar, ao criar uma tool, escolher entre **o servidor executa** (abre o editor de fluxos) e **o meu sistema executa** (o formulário de hoje)
- [ ] **Edit** de uma tool de fluxo na sidebar abre o editor também quando o assistant não tem canal
- [ ] O primeiro **Save** declara a tool no assistant do playground, como já acontece com o do canal
- [ ] Depois de publicar, voltar para a conversa e usar a tool na mensagem seguinte
- [ ] Databases e conexões acessíveis pelo mesmo caminho
- [ ] O item **Playground**, em Channels, com a mesma área de execução dos canais

## Já existe

- A API de fluxos (`/flows`) e de conexões (`/flow-connections`) não exige canal.
- O `FlowEditor` e o `DatabasesView` são componentes separados; o `RunWorkspace`, que os reúne, é que exige um `channel`.

## Decisões em aberto

- [ ] Sem assistant escolhido ("No assistant"), pedir que a pessoa escolha ou crie um?
- [ ] Um item próprio no menu para Tools e Databases, ou só o caminho pela sidebar?

## Como conferir

- [ ] Numa instalação sem nenhum canal, criar uma tool com o nó Postgres, publicar e usá-la no playground
- [ ] A tool criada aparece na sidebar com a etiqueta `flow`
- [ ] O caminho atual, por **Channels → 2. Run**, continua funcionando
