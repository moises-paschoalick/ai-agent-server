# 04. Chaves geradas pelo servidor

- **Mudança:** [`zero-config-secrets`](../../openspec/changes/zero-config-secrets/proposal.md)
- **Origem:** [08-revision-adjusts-version-01.md](08-revision-adjusts-version-01.md)
- **Ordem sugerida:** 3ª
- **Depende de:** nenhuma

## Andamento

- [x] Proposta
- [x] Specs, design e tasks (`/opsx:propose zero-config-secrets`)
- [ ] Implementação (`/opsx:apply zero-config-secrets`)
- [ ] Conferência dos itens abaixo
- [ ] Arquivamento (`/opsx:archive zero-config-secrets`)

## Itens do PRD

- [ ] gerar automaticamente a chave do `openssl rand -hex 24` e simplificar o uso local
- [ ] Telegram sem precisar definir `AGENT_SECRETS_KEY`
- [ ] diminuir a quantidade de envs
- [ ] tirar a repetição entre `AGENT_API_KEYS` e `AGENT_API_KEY`

## Decisões

- [x] Chave do playground em um volume próprio, só para leitura no front; a dos segredos fica nos dados do backend

## Como conferir

- [ ] `docker compose up --build` funciona só com a chave do provedor no `.env`
- [ ] Sem Docker, o playground também funciona sem definir chaves do servidor
- [ ] Um canal do Telegram é criado sem `AGENT_SECRETS_KEY` e continua funcionando depois de reiniciar
- [ ] Um `.env` antigo, com as três variáveis, funciona sem mudanças
- [ ] Segredos cifrados sem a chave original geram um aviso claro, e não uma chave nova
