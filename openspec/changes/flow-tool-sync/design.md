# Design

## Context

- Um fluxo não pertence a um assistant. O assistant declara a tool pelo nome, como uma `function` nas suas `tools`. Na run, `AssistantToolPolicy` separa as functions: system, internal, fluxo publicado (`FlowTools.isFlow`) e, o que sobra, tool do cliente. Para um fluxo publicado o modelo já recebe o schema do gatilho publicado (`FlowToolExecutor.definitions`); a descrição e os `parameters` gravados no assistant são ignorados na run.
- O editor declara a function só no **Publish**, e só quando o nome ainda não está nas tools (`withFunction` em `services/flows.ts`, D12 da change tool-flows). Depois disso, o assistant guarda uma cópia que envelhece.
- Só nomes publicados são únicos (`refuseTakenName`). Dois rascunhos podem ter o mesmo gatilho.
- O import (`importFlow` + `RunWorkspace`) junta as conexões por nome e tipo e recusa o arquivo quando falta alguma. O export leva só `{id, name, type}` de cada conexão.

## Goals / Non-Goals

**Goals:**
- Uma só definição da tool: a do fluxo. O assistant guarda uma cópia que o servidor mantém igual.
- Criar um fluxo na run já o deixa ligado ao assistant do canal, sem quebrar o canal enquanto não é publicado.
- Importar um fluxo com conexões que não existem sem sair da tela.

**Non-Goals:**
- Trocar o formato do arquivo para YAML (change futura).
- Ligar um fluxo a um assistant no modelo de dados (o vínculo continua sendo o nome declarado).
- Exportar segredos, nem cifrados.

## Decisions

### D1. A sincronização é do servidor
O servidor, não a tela, mantém a cópia: assim um fluxo publicado pela API ou por outra tela também atualiza os assistants. Alternativa descartada: o editor atualizar o assistant do canal no Publish; deixaria os outros assistants que declaram o fluxo com a cópia velha.

### D2. Um ouvinte no pacote de assistants, chamado pelo FlowService
`FlowService` não conhece assistants. Ele chama uma interface `FlowToolListener` (pacote `flows`) com dois eventos: `toolChanged(String oldName, FlowTrigger trigger)` depois de criar, salvar e publicar, e `toolRemoved(String name)` depois de apagar. A implementação em `assistants` (`AssistantFlowSync`) percorre `AssistantRepository.findAll()` e regrava, em cada assistant que declara `oldName` (ou o nome novo), a function com nome, descrição e `parameters` do gatilho, na mesma posição; numa troca de nome tira duplicatas. Sem fluxos ligados, um ouvinte vazio. Alternativa descartada: eventos do Spring; deixam a ordem e os erros menos explícitos para algo síncrono e pequeno.

### D3. Qual definição vale
- Fluxo publicado: o gatilho da versão publicada. Salvar um rascunho de fluxo publicado não muda os assistants (a run usa a versão publicada até a próxima publicação).
- Fluxo nunca publicado: o gatilho do rascunho, atualizado a cada Save; numa troca de nome no rascunho, os assistants que declaravam o nome antigo passam ao novo.
- Despublicado: continua valendo o gatilho da última versão publicada.
- Dois fluxos com o mesmo nome: o servidor recusa criar ou salvar um fluxo com o nome de tool de outro (D10). Para dados antigos que já tenham dois, vale o fluxo publicado com esse nome; sem publicado, o atualizado mais recentemente.

### D4. Normalizar ao gravar o assistant
`AssistantService.create/update`, depois de validar as tools, troca a descrição e os `parameters` de cada function que nomeia um fluxo (D3) pelos do fluxo, usando um `FlowCatalog`/porta já existente estendido com `definitionOf(name)`. Assim `{"type":"function","function":{"name":"x"}}` basta para declarar, como já acontece com system tools, e uma definição divergente enviada por um cliente não fica gravada. A resposta traz o que foi gravado. Com fluxos desligados, nada muda.

### D5. Declarado e não publicado fica fora da run
`FlowTools` ganha `isDraftFlow(name)`: um fluxo com esse gatilho existe e não tem versão publicada com esse nome. `AssistantToolPolicy` descarta essas functions (nem modelo, nem cliente). Isso muda o comportamento de hoje, em que um fluxo despublicado volta a ser tool do cliente: num canal, isso deixava a run em `requires_action` sem ninguém para responder. Um cliente da API que queira de fato uma tool do cliente com esse nome precisa de outro nome, o que já era o caso para fluxos publicados.

### D6. Declarar no primeiro Save
No `FlowEditor`, o primeiro Save de um fluxo novo (sem id) chama `POST /flows` e, em seguida, `POST /v1/assistants/{id}` com as tools do assistant do canal mais `{"type":"function","function":{"name":<gatilho>}}` (D4 completa a definição). Se o nome já está declarado, nada a fazer. Publish deixa de declarar: o servidor já mantém a cópia. Uma falha ao declarar mostra o aviso que existe hoje ("Add the function … to its tools") e o fluxo continua salvo.

### D7. Export com os dados da conexão
`exportFlow` passa a gravar em `connections[]`, além de `id`, `name`, `type`: `postgres: {host, port, database, username, ssl_mode, provider, transaction_pooler}` ou `http: {base_url, auth: {type, username, header_name}, headers}`. Vem de `GET /flow-connections`, que já não devolve segredos. A versão do formato continua `1`: os campos são opcionais, e o import antigo os ignora.

### D8. Passo de conexões no import
`importFlow` passa a devolver `missing: MissingConnection[]` (a ref do arquivo, nome, tipo, dados exportados e os nós que a usam) em vez de texto. `RunWorkspace` abre um modal **Connections to set up** com uma linha por conexão: um seletor "Use existing" (conexões do mesmo tipo) ou **Create**, que abre o `ConnectionForm` já exportado por `ConnectionField` preenchido com `toForm` a partir dos dados do arquivo e com foco no campo de segredo. Criada ou escolhida, a linha fica resolvida. **Import** fica ativo quando todas estão resolvidas; aí o rascunho é montado com o mapa ref → id local e criado. Cancelar não cria o fluxo; conexões já criadas ficam (são úteis e aparecem na aba Databases).

### D9. Tools de fluxo só leitura no assistant
A sidebar e o editor de assistant leem `GET /flows` (quando fluxos ligados) e marcam as functions cujo nome é a tool publicada ou o gatilho de um fluxo: etiqueta `flow`, estado, sem editar, com o aviso "Edited in the flow editor (Channels → 2. Run)". No JSON de tools do editor de assistant, uma mudança na definição dessas functions é desfeita pelo servidor ao salvar (D4); o editor avisa isso abaixo do campo.

### D10. Nome de tool único entre fluxos
Só nomes publicados eram únicos, e dois rascunhos com o mesmo nome entravam os dois nas abas do assistant (a lista casa pelo nome), um se confundindo com o outro. `create` e `update` recusam com 409 um nome usado por outro fluxo (rascunho, publicado ou declarado). O editor avisa antes de enviar e desabilita Test e Publish; o import renomeia para `<nome>_2`. Sem Save: Test e Publish salvam, para haver um caminho só até a run.

## Risks / Trade-offs

- [Regravar muitos assistants a cada Save] → só os que declaram o nome; a lista de assistants é pequena e já é lida inteira em `findAll`.
- [Um cliente da API vê a definição que enviou ser trocada] → documentado no guia e na coleção; é o mesmo que já acontece com system tools na run.
- [Mudança de comportamento no despublicar (D5)] → anotada como BREAKING na proposta; o cenário antigo da spec muda.
- [Corrida entre um Save de fluxo e uma edição de assistant] → `FlowService` já é `synchronized`; o ouvinte regrava a partir do assistant lido na hora. A última escrita ganha, como hoje.
- [Export com host e usuário] → não são segredos, mas revelam a infraestrutura; o guia e `docs/security.md` dizem o que vai no arquivo.

## Migration Plan

Nada a migrar nos dados. Assistants que já declaram fluxos ficam com a cópia antiga até o próximo Save, publicação ou edição do assistant; a run já usava o schema do fluxo. Arquivos exportados antes continuam importando (D8, arquivo antigo).

## Open Questions

- Mostrar no editor de fluxo quais assistants declaram a tool? Útil, mas fica para depois se a lista de assistants crescer.
