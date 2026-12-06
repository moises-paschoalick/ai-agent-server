# 019 — UI de fluxo e canal Telegram

**Depende de:** 018 · **Change OpenSpec:** [`telegram-channel`](../../openspec/changes/archive/2026-12-06-telegram-channel/) · **Status:** arquivada em 2026-12-06; falta concluir o teste com bot real

## Objetivo

Atender pessoas no Telegram com um assistant, sem Node-RED. O Agent Server recebe a mensagem, executa o assistant e envia a resposta. No front, cada canal aparece como um fluxo visual de três etapas, em que dá para configurar, acompanhar e corrigir o que falhou.

## Situação atual

- **Integração:** um flow externo recebe a mensagem, cria a run, consulta o status e envia a resposta.
- **Estado espalhado:** usuários e threads ficam em uma base externa, as runs no Agent Server e os erros no editor do Node-RED.
- **Front:** conversa com assistants e gerencia threads, mas não mostra runs nem mensagens vindas de fora.

## As três etapas

```
 [ 1. Message ] ------> [ 2. Run ] ------> [ 3. Output ]
  recebe o texto         thread do contato   envia a resposta
  identifica o contato   mensagem + run      ou o aviso de falha
  confere o grupo        espera o resultado
```

| Nó | O que se configura | Estados |
| --- | --- | --- |
| **1. Message** | Bot e grupo exigido (opcional), texto de recusa | `queued`, `accepted`, `rejected`, `failed`, `cancelled` |
| **2. Run** | Assistant | os status da run no `/v1` |
| **3. Output** | Texto de falha | `pending`, `sending`, `sent`, `notice_sent`, `failed` |

Os conceitos da API continuam os mesmos:
- **Message:** o texto do contato entra na thread com a role `user`, e a resposta entra com a role `assistant`.
- **Instructions:** ficam no assistant e fazem o papel de `system`.
- **Thread:** uma por contato em cada canal.
- **Run:** uma por mensagem, e uma de cada vez por contato.

## Tela

```
Channels > Atendimento      [connected]      [Deactivate]
+-------------------------------------------------------+
|  [1. Message]  ----->  [2. Run]  ----->  [3. Output]  |
|   accepted              failed            notice_sent |
+-------------------------------------------------------+
 Contato   Mensagem          1. Message  2. Run       3. Output
 Ana       Qual o horário?   accepted    completed    sent
 Beto      Quero trocar...   accepted    in_progress  pending      [Cancel]
>Caio      Onde está...      accepted    failed       notice_sent  [Retry]
```

- Clicar em um nó abre a configuração da etapa.
- Escolher uma linha mostra o caminho daquela mensagem no fluxo.

## Biblioteca: React Flow

Usar **`@xyflow/react` 13**, o pacote atual do React Flow. Não encontrei opção melhor para este caso:

| Opção | Avaliação |
| --- | --- |
| **React Flow** (`@xyflow/react`) | **Escolhida.** MIT, aceita React 18 ou mais novo, nós são componentes React, tem navegação por teclado e instruções para Tailwind 4 |
| Rete.js | Voltada a editores com motor de execução próprio; aqui o backend executa. Última publicação em junho de 2025 |
| `@projectstorm/react-diagrams` | Última publicação em fevereiro de 2024 |
| SVG ou CSS à mão | Evita a dependência e basta para três nós fixos, mas seria refeito se o fluxo crescer |

Os pacotes foram comparados no npm em 2026-12-06. O pacote `reactflow` é o nome antigo e parou na versão 11.

## Escopo

**Dentro:**
- canal Telegram no backend, por long polling, sem rota pública;
- contatos e threads no armazenamento do Agent Server;
- grupo exigido como opção do canal;
- fila por contato, cancelar e tentar de novo;
- token do bot cifrado;
- tela **Channels** com o fluxo visual e a lista de mensagens.

**Fora:**
- criar, ligar ou apagar nós: o fluxo é fixo;
- outros canais;
- mídia, grupos e botões do Telegram;
- execução automática de tools do cliente;
- importação de usuários de bases externas.

## Requisitos

| ID | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-U01 | Cadastro de canal | Criar, editar, ativar, desativar e apagar pela tela; o token nunca volta pela API |
| RF-U02 | Recebimento | Cada texto em chat privado gera um registro e uma resposta, mesmo se entregue duas vezes |
| RF-U03 | Acesso | Com grupo exigido, quem não participa recebe a recusa, e nenhuma run é criada |
| RF-U04 | Execução | Duas mensagens seguidas do mesmo contato são respondidas na ordem |
| RF-U05 | Saída | Texto longo chega completo; run sem resposta gera aviso ao contato |
| RF-U06 | Fluxo visual | Três nós fixos, com a configuração da etapa ao clicar ou pelo teclado |
| RF-U07 | Acompanhamento | Lista e nós avançam sem recarregar a página |
| RF-U08 | Cancelar e repetir | Repetir um envio que falhou não cria outra run; repetir uma run não duplica a mensagem na thread |
| RF-U09 | Restart | Com `postgres`, mensagens em fila são respondidas depois da subida, sem run duplicada |
| RF-U10 | Testes e documentação | Testes de backend e Vitest; README com a criação do bot e a migração do Node-RED |

## Riscos

- **Custo com bot aberto:** sem grupo exigido, qualquer pessoa consome o modelo. A tela avisa ao salvar.
- **Bot com duas integrações:** o Telegram não permite webhook e long polling ao mesmo tempo. Ativar o canal pede confirmação antes de remover o webhook.
- **Uma instância só:** duas réplicas do backend disputariam o mesmo bot.
- **Dados pessoais:** o servidor passa a guardar nome, id e mensagens dos contatos, com retenção padrão de 30 dias para os registros do canal. As threads seguem até serem apagadas.

Os detalhes técnicos estão em [`design.md`](../../openspec/changes/archive/2026-12-06-telegram-channel/design.md), e as etapas de implementação, em [`tasks.md`](../../openspec/changes/archive/2026-12-06-telegram-channel/tasks.md).
