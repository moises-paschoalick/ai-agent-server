# 09. Nomes de variáveis mais claros e `.env.example` enxuto

- **Mudança:** [`clearer-env`](../../openspec/changes/clearer-env/proposal.md)
- **Origem:** [08-revision-adjusts-version-01.md](08-revision-adjusts-version-01.md)
- **Ordem sugerida:** depois da 04 arquivada
- **Depende de:** [04](04-zero-config-secrets.md), que precisa estar arquivada

## Andamento

- [x] Proposta
- [x] Specs, design e tasks (`/opsx:propose clearer-env`)
- [ ] Implementação (`/opsx:apply clearer-env`)
- [ ] Conferência dos itens abaixo
- [ ] Arquivamento (`/opsx:archive clearer-env`)

## Itens do PRD

- [ ] `AGENT_API_KEYS` e `AGENT_API_KEY` diferem por um S e confundem: o backend deixa de ler a chave do playground de variável, e o front passa a usar `AGENT_PLAYGROUND_KEY`
- [ ] Backend em produção aceita só as chaves definidas: `AGENT_PLAYGROUND_KEY_GENERATE` desligada por padrão nas imagens
- [ ] Exemplos de cliente sem usar o nome de uma variável do servidor (`API_KEY`)
- [ ] `.env.example` só com o que muda entre local e produção
- [ ] Seção "Keys" no guia, com `AGENT_SECRETS_KEY` descrita como chave de todos os segredos guardados (não só do Telegram)

## Decisões

- [x] Troca sem compatibilidade com o nome antigo, com aviso no log: só um deploy separado existe hoje
- [x] `AGENT_API_KEYS` continua com o mesmo nome
- [x] `AGENT_SECRETS_KEY` continua com o mesmo nome: vai cifrar também WhatsApp e chaves de provedor
- [x] Geração da chave do playground ligada local e no compose, desligada nas imagens (opção C)
- [x] Front e backend continuam podendo rodar separados: a imagem única não vira a recomendação

## Como conferir

- [ ] Um `.env` só com a chave do provedor sobe o playground, com Compose e sem Docker
- [ ] Um `.env` antigo com `AGENT_API_KEY` continua funcionando local e no Compose, e o log avisa da troca de nome
- [ ] O backend sozinho, só com `AGENT_API_KEYS`, não cria `playground.key` e aceita só a lista
- [ ] O deploy na Railway volta a funcionar com a chave do playground em `AGENT_API_KEYS` e em `AGENT_PLAYGROUND_KEY` no front
- [ ] Toda variável que saiu do `.env.example` está no guia de configuração
