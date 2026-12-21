# 22. Parar uma resposta em andamento

- **Mudança:** [`stop-run`](../../openspec/changes/archive/2026-12-19-stop-run/proposal.md), arquivada em 2026-12-19
- **Origem:** teste com temperature 2 em 19/12/2026: o modelo gerou texto sem parar, e a única saída foi ir em Channels e abrir a thread
- **Depende de:** [`playground-runs`](15-playground-runs.md) e [`run-log`](13-run-log.md)

## História

Como quem conversa no playground ou acompanha um canal, quero parar uma resposta que saiu do controle, para não esperar o fim nem pagar por texto que não vou usar.

## Andamento

- [x] Ideia registrada
- [x] Proposta, specs, design e tasks (`/opsx:propose stop-run`)
- [x] Implementação
- [x] Conferência dos itens abaixo
- [x] Arquivamento

## Itens do PRD

### 1. Playground

- [x] Enquanto a resposta é gerada, o botão de enviar vira **Stop**; a tecla Esc faz o mesmo
- [x] O texto que já chegou continua na tela, marcado como interrompido, e a caixa de mensagem volta a aceitar texto
- [x] Funciona também com o streaming desligado, quando hoje não há como parar

### 2. Channels

- [x] Botão **Stop** visível na mensagem com run ativa
- [ ] **Stop** também no topo do log da run (ficou fora da `stop-run`)
- [x] **Stop** também nas runs do item **Playground** de Channels
- [x] Parar interrompe a geração no provedor, e não só descarta a resposta no fim
- [x] Enquanto para, o botão mostra **Stopping…** e não aceita outro clique

### 3. Limite de segurança

- [x] Um limite de tokens por resposta para todos os provedores, configurável, para uma resposta sem fim parar sozinha
- [x] Resposta cortada pelo limite aparece como cortada, com o motivo

## Como era antes

- **Playground com streaming:** o navegador já sabe interromper, e o servidor para de gerar (`stopStream` em `App.tsx`). Só acontece ao sair da thread; falta o botão.
- **Canais:** há um **Cancel** na linha da mensagem (`POST /channels/{id}/messages/{messageId}/cancel`) e `POST /v1/threads/{id}/runs/{run_id}/cancel`.
- **O que falta nos canais e no `/v1`:** a chamada ao modelo não usa streaming, então o cancelamento só vale quando ela termina. O texto é descartado, mas os tokens são gastos.
- **Limite de tokens:** hoje só a Anthropic tem um por padrão (8192).

## Decisões

- [x] A resposta parcial fica guardada só para mostrar: aparece no histórico, mas não volta para o modelo
- [x] Cada canal escolhe se envia o texto de falha (ligado por padrão), também quando a resposta é parada
- [x] 4096 tokens para todos os provedores (`AGENT_LLM_MAX_TOKENS`); não muda por assistant

## Como conferir

- [x] Com um pedido de texto longo, **Stop** no playground para em até 2 segundos, com e sem streaming
- [x] A mensagem seguinte na mesma thread funciona
- [x] Num canal, **Stop** durante a geração termina a run em `cancelled` antes do tempo que a resposta completa levaria
- [x] Um modelo que raciocina aceita o limite de tokens e responde (`gpt-6-luna` e `gpt-5-mini` pela OpenRouter)
- [ ] Um texto sem fim para no limite de tokens (conferido só com um modelo falso)
