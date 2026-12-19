# 22. Parar uma resposta em andamento

- **Mudança:** a definir (sugestão: `stop-run`)
- **Origem:** teste com temperature 2 em 19/12/2026: o modelo gerou texto sem parar, e a única saída foi ir em Channels e abrir a thread
- **Depende de:** [`playground-runs`](15-playground-runs.md) e [`run-log`](13-run-log.md)

## História

Como quem conversa no playground ou acompanha um canal, quero parar uma resposta que saiu do controle, para não esperar o fim nem pagar por texto que não vou usar.

## Andamento

- [x] Ideia registrada
- [ ] Proposta, specs, design e tasks (`/opsx:propose stop-run`)
- [ ] Implementação
- [ ] Conferência dos itens abaixo
- [ ] Arquivamento

## Itens do PRD

### 1. Playground

- [ ] Enquanto a resposta é gerada, o botão de enviar vira **Stop**; a tecla Esc faz o mesmo
- [ ] O texto que já chegou continua na tela, marcado como interrompido, e a caixa de mensagem volta a aceitar texto
- [ ] Funciona também com o streaming desligado, quando hoje não há como parar

### 2. Channels

- [ ] Botão **Stop** visível na mensagem com run ativa e no topo do log da run
- [ ] **Stop** também nas runs do item **Playground** de Channels
- [ ] Parar interrompe a geração no provedor, e não só descarta a resposta no fim
- [ ] Enquanto para, a linha mostra `cancelling` e o botão não aceita outro clique

### 3. Limite de segurança

- [ ] Um limite de tokens por resposta para todos os provedores, configurável, para uma resposta sem fim parar sozinha
- [ ] Resposta cortada pelo limite aparece como cortada, com o motivo

## Já existe

- **Playground com streaming:** o navegador já sabe interromper, e o servidor para de gerar (`stopStream` em `App.tsx`). Só acontece ao sair da thread; falta o botão.
- **Canais:** há um **Cancel** na linha da mensagem (`POST /channels/{id}/messages/{messageId}/cancel`) e `POST /v1/threads/{id}/runs/{run_id}/cancel`.
- **O que falta nos canais e no `/v1`:** a chamada ao modelo não usa streaming, então o cancelamento só vale quando ela termina. O texto é descartado, mas os tokens são gastos.
- **Limite de tokens:** hoje só a Anthropic tem um por padrão (8192).

## Decisões em aberto

- [ ] Guardar a resposta parcial na thread? Hoje a spec diz que nada parcial é gravado, então ela some ao recarregar a página
- [ ] No Telegram, o contato deve receber o texto de falha quando quem opera parou a resposta de propósito, ou nada?
- [ ] Valor padrão do limite de tokens, e se ele pode ser mudado por assistant

## Como conferir

- [ ] Com um pedido de texto longo, **Stop** no playground para em até 2 segundos, com e sem streaming
- [ ] A mensagem seguinte na mesma thread funciona
- [ ] Num canal, **Stop** durante a geração termina a run em `cancelled` antes do tempo que a resposta completa levaria
- [ ] Um texto sem fim para no limite de tokens
