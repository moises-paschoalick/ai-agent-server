# Proposal

## Why

Uma resposta que sai do controle não pode ser parada. Num teste com temperature 2, o modelo escreveu sem fim, e a única saída foi abrir outra thread. Nos canais, o **Cancel** só descarta a resposta depois de pronta: o modelo gera até o fim e os tokens são gastos.

## What Changes

- **Stop no playground:** enquanto a resposta é gerada, o botão de enviar vira **Stop**, com o streaming ligado ou desligado.
- **Stop em Channels:** botão visível na mensagem com run ativa e no item **Playground**.
- **Parar de verdade:** cancelar uma run interrompe a geração no provedor, no playground, nos canais e no `/v1`.
- **Texto parcial guardado só para mostrar:** o que já tinha chegado fica na conversa, marcado como interrompido, e não é enviado ao modelo nas mensagens seguintes. Vale também quando o cliente do streaming desconecta; hoje esse texto é descartado.
- **Limite de tokens por resposta:** 4096 por padrão em todos os provedores, configurável. Uma resposta cortada termina como `incomplete`, com o motivo. Nas conversas com a Anthropic, o limite cai de 8192 para 4096.
- **Aviso de erro opcional no canal:** o texto de falha já é configurável; uma opção nova define se ele é enviado ao contato. O padrão é enviar, como hoje.

## Capabilities

### New Capabilities

Nenhuma.

### Modified Capabilities

- `agent-engine`: interrupção da chamada ao modelo, texto interrompido fora do contexto e resposta cortada pelo limite
- `llm-providers`: limite de tokens por resposta e novas tentativas no streaming
- `sync-api`: rota para parar a resposta da thread, resposta interrompida no `/chat` e no histórico, e gravação na desconexão
- `v1-runs`: cancelamento que interrompe a geração e run `incomplete` pelo limite de tokens
- `v1-threads-messages`: mensagem com `status` `incomplete`
- `telegram-channel`: opção de enviar o texto de falha e entrega da resposta cortada
- `web-frontend`: **Stop** no chat e em Channels, marca de resposta interrompida ou cortada e opção do aviso no canal

## Impact

- **Backend:** `LlmGateway`, `CancelSignal`, provedores, `AgentRunner`, `MessageMapper`, `StoredMessage`, `RunStore`, `RunWorker`, `RunService`, `PlaygroundRuns`, `ChatService`, `SseResponse`, `ThreadController`, `Channel` e `ChannelProcessor`.
- **Front:** `App`, `ChatContainer`, `MessageItem`, `ChannelMessages`, `PlaygroundMessages` e `ChannelEditor`.
- **API:** `POST /threads/{id}/stop`; campo `incomplete_reason` na resposta do `/chat` e no histórico; `send_failure_text` nos canais. Os campos são novos, e os clientes atuais continuam funcionando.
- **Configuração:** `AGENT_LLM_MAX_TOKENS`.
- **Banco:** sem migração; os dados novos ficam no JSON já gravado.
- **Fora do escopo:** streaming no `/v1`, limite por assistant e estimativa do custo de uma resposta interrompida.
