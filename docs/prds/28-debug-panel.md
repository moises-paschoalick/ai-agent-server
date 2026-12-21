# 28. Painel de debug no chat

- **Mudança:** a definir (sugestão: `debug-panel`)
- **Origem:** teste da `stop-run` em 19/12/2026: para relatar um teste, foi preciso copiar cada mensagem à mão, e o JSON na tela não dizia o que a run fez
- **Depende de:** [`run-log`](13-run-log.md), de onde vem a linha do tempo

## História

Como programador que testa um assistant, quero ver o que foi enviado ao modelo, o que aconteceu e como reproduzir, para entender uma resposta estranha sem ler o log do servidor.

## Andamento

- [x] Ideia registrada
- [ ] Proposta, specs, design e tasks (`/opsx:propose debug-panel`)
- [ ] Implementação
- [ ] Conferência dos itens abaixo
- [ ] Arquivamento

## Itens do PRD

### 1. Painel deslizante

- [ ] O botão de debug abre um painel que desliza pela lateral, sem cobrir a conversa numa tela larga
- [ ] Clicar em uma resposta mostra os dados dela; sem escolha, mostra a última
- [ ] Abas **Timeline**, **Request**, **Response** e **cURL**
- [ ] O JSON sai do meio das mensagens e passa para a aba **Response**
- [ ] Esc fecha o painel sem parar a resposta em andamento

### 2. Primeira etapa: o que o servidor já tem

- [ ] **Timeline:** chamadas ao modelo e tools em ordem, com duração, argumentos, resultado, erro e os nós dos fluxos
- [ ] Tempo até o primeiro texto, tempo total, tokens de entrada e saída e custo de cada chamada
- [ ] IDs da thread, da run e do assistant, com botão de copiar e link para a run em **Channels**
- [ ] **Copy thread** copia o JSON da conversa; **Copy question and answer** copia a pergunta, as tools do meio e a resposta
- [ ] **Copy as cURL** copia o pedido da mensagem, pronto para o terminal

### 3. cURL

- [ ] A chave nunca aparece: o comando usa a variável `$AGENT_API_KEY`
- [ ] O endereço é o da API, e não o do proxy do playground
- [ ] Texto com aspas, acentos e quebras de linha funciona ao colar no terminal
- [ ] Opção entre repetir na mesma thread e começar uma thread nova
- [ ] Imagens e arquivos em base64 são trocados por um marcador, com aviso
- [ ] Depois: o mesmo pedido em Python e JavaScript

### 4. Segunda etapa: o pedido enviado ao modelo

- [ ] **Request:** instruções finais, histórico, tools oferecidas e parâmetros de cada chamada ao modelo
- [ ] O que ficou de fora e o motivo: `temperature` que o modelo não aceita, resposta interrompida, tools não suportadas
- [ ] Código, status HTTP e mensagem do erro do provedor, sem chaves
- [ ] Tokens de raciocínio e de cache, quando o provedor informa

### 5. Depois

- [ ] Executar de novo com outro modelo e comparar as respostas

## Já existe

- O log da run em **Channels** (`RunLog.tsx`) e a rota `GET /v1/threads/{thread_id}/runs/{run_id}/steps`.
- O botão **Debug JSON**, que copia uma mensagem e só aparece com o mouse em cima.

## Decisões em aberto

- [ ] Gravar o pedido ao modelo só com o debug ligado, e por quanto tempo? A auditoria não guarda textos, de propósito, porque podem ter dados pessoais
- [ ] O cURL usa `/chat`, como o playground, ou também a rota `/v1`, compatível com a OpenAI?

## Como conferir

- [ ] Uma mensagem que chama um fluxo mostra na **Timeline** o modelo, a tool e os nós
- [ ] O cURL de uma mensagem com aspas e acentos, colado no terminal, responde 200
- [ ] Nenhum texto copiado contém a chave da API
- [ ] **Copy thread** numa conversa com três perguntas e uma tool gera um JSON válido com todas as mensagens
