# 05. Chave do provedor pela tela

- **Mudança:** [`provider-keys-in-ui`](../../openspec/changes/provider-keys-in-ui/proposal.md)
- **Origem:** [08-revision-adjusts-version-01.md](08-revision-adjusts-version-01.md)
- **Ordem sugerida:** 5ª
- **Depende de:** [zero-config-secrets](04-zero-config-secrets.md)

## Andamento

- [x] Proposta
- [ ] Specs, design e tasks (`/opsx:propose provider-keys-in-ui`)
- [ ] Implementação (`/opsx:apply provider-keys-in-ui`)
- [ ] Conferência dos itens abaixo
- [ ] Arquivamento (`/opsx:archive provider-keys-in-ui`)

## Itens do PRD

- [ ] uma forma de definir a key da OpenAI pelo front

## Decisões em aberto

- [ ] Sem autenticação no playground, aceitar a chave com aviso ou recusar fora do uso local?

## Como conferir

- [ ] O servidor inicia sem nenhuma chave de provedor
- [ ] Uma chave salva pela tela vale na hora para chat, lista de modelos, áudio e imagens
- [ ] A chave não aparece inteira na API, nos logs nem na auditoria
- [ ] A chave continua valendo depois de reiniciar, em arquivos e em PostgreSQL
- [ ] Uma chave definida por variável de ambiente prevalece e aparece como somente leitura
