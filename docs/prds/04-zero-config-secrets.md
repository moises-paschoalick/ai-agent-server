# 04. Chaves geradas pelo servidor

- **Mudança:** [`zero-config-secrets`](../../openspec/changes/archive/2026-12-10-zero-config-secrets/proposal.md)
- **Origem:** [08-revision-adjusts-version-01.md](08-revision-adjusts-version-01.md)
- **Ordem sugerida:** 3ª
- **Depende de:** nenhuma

## Andamento

- [x] Proposta
- [x] Specs, design e tasks (`/opsx:propose zero-config-secrets`)
- [x] Implementação (`/opsx:apply zero-config-secrets`)
- [x] Conferência dos itens abaixo
- [x] Arquivamento (`/opsx:archive zero-config-secrets`)

## Itens do PRD

- [x] gerar automaticamente a chave do `openssl rand -hex 24` e simplificar o uso local
- [x] Telegram sem precisar definir `AGENT_SECRETS_KEY`
- [x] diminuir a quantidade de envs
- [x] tirar a repetição entre `AGENT_API_KEYS` e `AGENT_API_KEY`

## Decisões

- [x] Chave do playground em um volume próprio, só para leitura no front; a dos segredos fica nos dados do backend

## Como conferir

- [x] `docker compose up --build` funciona só com a chave do provedor no `.env`
- [x] Sem Docker, o playground também funciona sem definir chaves do servidor
- [x] Um canal do Telegram é criado sem `AGENT_SECRETS_KEY` e continua funcionando depois de reiniciar
- [x] Um `.env` antigo, com as três variáveis, funciona sem mudanças
- [x] Segredos cifrados sem a chave original geram um aviso claro, e não uma chave nova
