# 19. Exportar e migrar a instalação

- **Mudança:** a definir (sugestão: `export-and-migration`)
- **Origem:** troca de `AGENT_STORE=memory` para `postgres` na Railway, em 19/12/2026
- **Depende de:** nada

## Problema

Na troca para o PostgreSQL, os assistants vieram de `/data`, mas os canais e os tokens dos bots do Telegram não. Também não há uma forma de levar tudo de uma instalação para outra, ao mudar de versão ou de plataforma.

## História

Como quem mantém o Agent Server, quero exportar toda a configuração e importá-la em outra instalação, para mudar de versão, de armazenamento ou de plataforma sem refazer nada à mão.

## Andamento

- [x] Ideia registrada
- [ ] Proposta, specs, design e tasks (`/opsx:propose export-and-migration`)
- [ ] Implementação
- [ ] Conferência dos itens abaixo
- [ ] Arquivamento

## Itens do PRD

### 1. Canais na troca para o PostgreSQL

- [ ] Na primeira subida com a tabela de canais vazia, importar `channels.json` com os mesmos ids, para que os tokens cifrados continuem válidos com a mesma chave (`secrets.key` ou `AGENT_SECRETS_KEY`)
- [ ] Sem a chave, importar o canal mesmo assim e pedir só o token

### 2. Exportar e importar tudo

- [ ] Exportar em um arquivo: assistants, tools, fluxos, conexões, canais e o prompt global
- [ ] Escolher entre exportar **sem segredos** (padrão) ou **com segredos**, cifrados com uma senha digitada na hora
- [ ] Importar em outra instalação, com uma prévia do que será criado, substituído ou ignorado
- [ ] Manter os ids, para que o `assistant_id` dos clientes continue valendo
- [ ] Exportar e importar também um único assistant, com as tools, os fluxos e as conexões que ele usa

## Já existe

- A importação de `/data` para o PostgreSQL cobre assistants, tools, fluxos e conexões (`FileImporter`).
- O fluxo já é exportado em `.flow.json`, sem segredos.

## Cuidados

- Tokens de bots e senhas nunca saem em texto puro, nem no arquivo, nem no log.
- O mesmo bot do Telegram não pode ficar ativo em duas instalações: os canais importados entram desativados.
- O arquivo tem um número de versão do formato, e o servidor recusa um formato mais novo que ele.

## Decisões em aberto

- [ ] Incluir conversas e auditoria, ou só a configuração? Sugestão: só a configuração; para as conversas, o backup do banco.
- [ ] Qualquer API key pode exportar com segredos, ou isso espera as chaves de administrador?

## Ordem sugerida

1. Canais na troca para o PostgreSQL (item 1), que é pequeno e resolve a perda de hoje.
2. Exportar e importar tudo (item 2).

## Como conferir

- [ ] Trocar de `memory` para `postgres` com um canal ativo: o bot volta a responder sem digitar o token
- [ ] Exportar de uma instalação e importar em outra vazia: assistants, fluxos e canais aparecem, com os mesmos ids
- [ ] O arquivo sem segredos não contém nenhum token nem senha
- [ ] Com a senha errada, a importação com segredos é recusada e nada muda
