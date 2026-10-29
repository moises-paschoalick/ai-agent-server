# Tasks

## 0. Pré-requisito

- [x] 0.1 Arquivar `assistants-web-view` (013) depois da conferência visual dela. Verificar com `openspec validate assistant-scoped-chat --strict` sem o aviso de "Seleção de assistant na sidebar not found"

## 1. Backend: thread ligada a um assistant

- [x] 1.1 `POST /chat` com `assistant_id` opcional (assistant desconhecido → 404 sem gravar); `POST /threads` sem corpo e thread sem assistant (revisado: a primeira versão gravava `metadata.assistant_id`). Testes MockMvc. Verificar com `./gradlew test`
- [x] 1.2 Conversão `AssistantTool` → `ToolSpecification` compartilhada entre `RunWorker` e `ChatService`, sem mudar o comportamento das runs. Verificar com `./gradlew test` (testes de runs continuam verdes)
- [x] 1.3 `ChatService`: `configFor` resolve a configuração pelo assistant da mensagem (ou do turno que pediu a tool, em `/tools/result`) ou pelo estado global; respostas gravadas com o `assistant_id`. Testes com o LLM falso: prompt, modelo e `temperature` do assistant, tool global ausente, edição na mensagem seguinte, dois assistants na mesma thread, ciclo de tool no mesmo assistant, assistant apagado no meio do ciclo → 404, mensagem sem assistant segue o global. Verificar com `./gradlew test`

## 2. Backend: resumo das threads

- [x] 2.1 `GET /threads/summaries`: `conversation_id`, `created_at`, `assistant_id` (último que respondeu), `title` (primeira mensagem do usuário, até 80 caracteres), `message_count` (visíveis), `last_activity_at`; ordenado pela atividade mais recente. Testes: thread do front, thread do `/v1` com run, thread vazia, ordem, e `GET /threads` sem mudança. Verificar com `./gradlew test`

## 3. Front: cliente, tipos e mapeadores

- [x] 3.1 `api.ts`: `sendMessage(..., assistantId?)` e `getThreadSummaries()`. `types.ts`: `Thread` com os campos do resumo. Testes Vitest das duas chamadas. Verificar com `npm test`
- [x] 3.2 `mappers.ts`: `toThreadSummaries` e `groupThreads(summaries, assistants, selectedId, query)` (selecionado primeiro, depois pela atividade, "Sem assistant" no fim; assistant apagado pelo id; busca por título e id sem diferenciar maiúsculas); conversão entre tool do modal e `AssistantTool`. Remover `toChatTools`. Testes Vitest. Verificar com `npm test`

## 4. Front: seleção do assistant e sidebar

- [x] 4.1 Subir a seleção para o `App` (`selectedAssistantId`, lista, detalhe do selecionado) e deixar o `AssistantPicker` controlado, com a opção "Sem assistant". Remover `handleApplyAssistant` e o link "Load into chat". Verificar com `npm run typecheck`
- [x] 4.2 `Sidebar` com assistant selecionado: modelo, system instructions e tools do assistant, salvando por `updateAssistant`; sem assistant, o comportamento atual. Remover a seção de threads da sidebar e o `</>` do cabeçalho dela. Verificar com `npm run typecheck`

## 5. Front: menu de threads e cabeçalho

- [x] 5.1 `components/ThreadMenu.tsx` no cabeçalho do `ChatContainer`: botão com o título da thread, painel com busca, nova thread, grupos, tempo relativo, histórico e apagar com confirmação; fecha com Esc e clique fora; abrir uma thread seleciona o assistant dela. Cada mensagem leva o assistant selecionado; "nova thread" só limpa o chat e a thread é criada na primeira mensagem; trocar o assistant abre a thread mais recente que ele respondeu. O resumo é recarregado depois de criar, apagar e enviar. Verificar com `npm run typecheck && npm run build`
- [x] 5.2 Botão `</>` no canto direito do cabeçalho do chat. Verificar com `npm run build`

## 6. Documentação e verificação

- [x] 6.1 README do monorepo (contrato síncrono: `POST /threads {assistant_id}`, `GET /threads/summaries`, chat pelo assistant da thread), `frontend/README.md`, master spec §11 e check-list (RF-P01 a RF-P09). Verificar lendo os arquivos e com `openspec validate assistant-scoped-chat --strict`
- [x] 6.2 Verificar no front reconstruído (`docker compose up -d --build`): mensagens com "Teste" e com "Weather" respondem cada uma com o seu prompt, inclusive na mesma thread (CA-16); o menu agrupa e busca, inclusive uma thread criada pelo Node-RED; abrir uma thread de outro assistant troca o seletor; com assistant, a sidebar edita o assistant e o `GET /system-prompt` global não muda; `</>` no cabeçalho. Rodar `./gradlew test`, `npm run typecheck && npm test && npm run build` e a checagem da chave no bundle

## Workflow follow-up

- `/opsx:archive assistant-scoped-chat` e commit no branch da feature.
