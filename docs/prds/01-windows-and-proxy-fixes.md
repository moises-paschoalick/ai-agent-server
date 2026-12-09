# 01. Build no Windows e erro 502

- **Mudança:** [`windows-and-proxy-fixes`](../../openspec/changes/archive/2026-12-08-windows-and-proxy-fixes/proposal.md)
- **Origem:** [08-revision-adjusts-version-01.md](08-revision-adjusts-version-01.md)
- **Ordem sugerida:** 1ª
- **Depende de:** nenhuma

## Andamento

- [x] Proposta
- [x] Specs, design e tasks (`/opsx:propose windows-and-proxy-fixes`)
- [x] Implementação (`/opsx:apply windows-and-proxy-fixes`)
- [ ] Conferência dos itens abaixo
- [x] Arquivamento (`/opsx:archive windows-and-proxy-fixes`)

## Itens do PRD

- [x] arrumar o build windows
- [x] arrumar erro 502

## Decisões

- [x] Reproduzir o 502: o nginx guarda o IP antigo quando o backend é recriado

## Como conferir

- [x] Com os `.sh` e `.template` em CRLF, as imagens do front e a única são construídas e iniciam
- [x] Depois de recriar só o backend, o playground volta a responder sem reiniciar o front
- [x] Streaming, query string e envio de imagens continuam funcionando pelo proxy
- [x] O front alcança o backend no Compose e em uma rede local só com DNS IPv6, que simula a da Railway
- [ ] O front alcança o backend na Railway, inclusive depois de um novo deploy só do backend
- [ ] As imagens são construídas em uma máquina Windows (até aqui, só um clone com CRLF no Linux)
